package com.jc.oa;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.file.FileStore;
import com.jc.oa.hros.attendance.service.AttendanceCheckinQuery.EmployeeIdentityRow;
import com.jc.oa.hros.checkin.service.CheckinCaptureService;
import com.jc.oa.hros.checkin.service.CheckinCaptureService.Capture;
import com.jc.oa.hros.checkin.service.CheckinGroupValidator;
import com.jc.oa.hros.checkin.service.CheckinQueryService;
import com.jc.oa.hros.checkin.service.CheckinRecordWriteService;
import com.jc.oa.hros.checkin.service.CheckinWriteService;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.LinkedMultiValueMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 工单 07: 打卡事务拆离外部 HTTP/落盘与回滚孤儿照片清理。
 * 真 PG 集成测试: 验证 punch() 外层不再持有 DB 事务、DB 落库失败回滚时清理本次落盘的原图与缩略图、
 * 且原始异常不被吞掉。
 */
@Tag("data-safety")
class CheckinTxSplitIntegrationTest extends AttendanceTestSupport {

    private static final double HQ_LAT = 32.213621;
    private static final double HQ_LNG = 119.505296;
    private static final String TRIGGER_NAME = "trg_test_fail_checkin_insert";
    private static final String FUNC_NAME = "fn_test_fail_checkin_insert";
    private static final String FAIL_DEVICE = "tx-split-fail-device";

    @Autowired
    private FileStore fileStore;

    @Autowired
    private CheckinWriteService checkinWriteService;

    @AfterEach
    void cleanupTrigger() {
        jdbc.execute("drop trigger if exists " + TRIGGER_NAME + " on hros_checkin_record");
        jdbc.execute("drop function if exists " + FUNC_NAME + "()");
    }

    private void installFailTrigger() {
        jdbc.execute("create or replace function " + FUNC_NAME + "() returns trigger as $$ "
                + "begin "
                + "  if new.device_id = '" + FAIL_DEVICE + "' then "
                + "    raise exception 'simulated checkin db failure'; "
                + "  end if; "
                + "  return new; "
                + "end; $$ language plpgsql");
        jdbc.execute("drop trigger if exists " + TRIGGER_NAME + " on hros_checkin_record");
        jdbc.execute("create trigger " + TRIGGER_NAME
                + " before insert on hros_checkin_record"
                + " for each row execute function " + FUNC_NAME + "()");
    }

    private Set<Path> snapshotCheckinFiles() throws IOException {
        Path monthDir = fileStore.uploadRoot().resolve("checkin").resolve(OaTime.today().format(OaTime.YYYYMM));
        if (!Files.exists(monthDir)) {
            return Set.of();
        }
        try (Stream<Path> s = Files.list(monthDir)) {
            return s.filter(Files::isRegularFile).collect(Collectors.toSet());
        }
    }

    private static byte[] jpeg() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB), "jpg", out);
        return out.toByteArray();
    }

    private String punchHttp(String session, String deviceId) throws IOException {
        Map<String, Object> signals = new HashMap<>(Map.of("punchType", 1, "lat", HQ_LAT, "lng", HQ_LNG,
                "accuracy", 15, "coordType", "gcj02", "locSource", "gps", "deviceId", deviceId, "mock", false));
        LinkedMultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("signals", new ObjectMapper().writeValueAsString(signals));
        HttpHeaders photoHeaders = new HttpHeaders();
        photoHeaders.setContentType(MediaType.IMAGE_JPEG);
        ByteArrayResource photo = new ByteArrayResource(jpeg()) {
            @Override
            public String getFilename() {
                return "tx-split.jpg";
            }
        };
        form.add("photo", new HttpEntity<>(photo, photoHeaders));
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.COOKIE, session);
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        return rest.exchange("/api/checkin/punch", HttpMethod.POST, new HttpEntity<>(form, headers), String.class)
                .getBody();
    }

    @Test
    @DisplayName("TX01 CheckinWriteService.punch() 外层不持有 @Transactional")
    void punchMethodHasNoOuterTransactional() throws NoSuchMethodException {
        var method = CheckinWriteService.class.getMethod("punch", String.class,
                org.springframework.web.multipart.MultipartFile.class, String.class);
        assertThat(method.isAnnotationPresent(Transactional.class))
                .as("punch() 外层不得挂 @Transactional，避免落盘与外部 HTTP 长时间占用数据库连接")
                .isFalse();
        assertThat(CheckinWriteService.class.isAnnotationPresent(Transactional.class))
                .as("CheckinWriteService 类级不得挂 @Transactional")
                .isFalse();
    }

    @Test
    @DisplayName("TX02 DB 短事务落库失败回滚时，原图与缩略图孤儿文件被清理且无记录落库")
    void dbFailureRollbackCleansOrphanPhotos() throws IOException {
        pin("2026-12-03 09:00:00");
        long emp = employee(fixedGroup());
        String session = account(emp);
        installFailTrigger();
        Set<Path> before = snapshotCheckinFiles();

        String resp = punchHttp(session, FAIL_DEVICE);
        assertThat(code(resp)).as("触发器异常应导致打卡失败而非 OK: " + resp).isNotEqualTo("OK");

        Long count = jdbc.queryForObject(
                "select count(*) from hros_checkin_record where employee_id = ?", Long.class, emp);
        assertThat(count).as("DB 回滚后不应留下打卡记录").isZero();

        Set<Path> after = snapshotCheckinFiles();
        Set<Path> leaked = after.stream().filter(p -> !before.contains(p)).collect(Collectors.toSet());
        // 首拍 enroll() 独立提交的人脸底片 (_face.jpg) 已被 hros_checkin_face 引用, 非孤儿照片;
        // 本次前置落盘的原图与缩略图必须全部被清理
        Set<String> enrolledFiles = jdbc.queryForList(
                "select file_path from hros_checkin_face where employee_id = ?", String.class, emp)
                .stream()
                .map(rel -> fileStore.uploadRoot().resolve(rel).toAbsolutePath().normalize().toString())
                .collect(Collectors.toSet());
        Set<Path> orphanFiles = leaked.stream()
                .filter(p -> !enrolledFiles.contains(p.toAbsolutePath().normalize().toString()))
                .collect(Collectors.toSet());
        assertThat(orphanFiles).as("DB 回滚后不得残留本次落盘的原图或缩略图孤儿文件").isEmpty();
    }

    @Test
    @DisplayName("TX03 打卡异常路径保留原始 DB 异常语义")
    void punchRethrowsOriginalDbException() throws IOException {
        pin("2026-12-03 09:05:00");
        long emp = employee(fixedGroup());
        String session = account(emp);
        installFailTrigger();
        String resp = punchHttp(session, FAIL_DEVICE);
        assertThat(code(resp)).as("失败响应必须保留错误码: " + resp).isNotEqualTo("OK");
        assertThatThrownBy(() -> checkinWriteService.punch(null, null, "127.0.0.1"))
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    @DisplayName("TX04 capture 段无活跃事务，短事务失败时删文件报错不吞原始异常")
    void captureRunsOutsideTxAndDeleteFailureDoesNotMaskOriginalError() {
        var queryService = mock(CheckinQueryService.class);
        var groupValidator = mock(CheckinGroupValidator.class);
        var captureService = mock(CheckinCaptureService.class);
        var recordTxService = mock(CheckinRecordWriteService.class);
        var failingFileStore = mock(FileStore.class);
        when(queryService.selfEmployeeRow()).thenReturn(new EmployeeIdentityRow(1001L, 0, 2001L, "测试员"));
        when(queryService.photoRequired()).thenReturn(true);
        boolean[] txDuringCapture = {true};
        var cap = new Capture("checkin/202612/abcdef123456_a.jpg",
                "checkin/202612/abcdef123456_a_thumb.jpg", null, null, null, null, null, null);
        when(captureService.capture(eq(1001L), any())).thenAnswer(inv -> {
            txDuringCapture[0] = TransactionSynchronizationManager.isActualTransactionActive();
            return cap;
        });
        IllegalStateException dbBoom = new IllegalStateException("original-db-failure");
        when(recordTxService.persist(any(), any(), any(), any(), any())).thenThrow(dbBoom);
        doThrow(new RuntimeException("disk-delete-boom")).when(failingFileStore).delete(anyString());
        CheckinWriteService svc = new CheckinWriteService(
                queryService, captureService, groupValidator, recordTxService,
                mock(com.jc.oa.hros.attendance.service.AttendanceCheckinPunchWriteService.class),
                failingFileStore);
        MockMultipartFile photo = new MockMultipartFile("photo", "a.jpg", "image/jpeg", new byte[]{1, 2, 3});
        String signals = "{\"punchType\":1,\"lat\":32.2,\"lng\":119.5,\"accuracy\":15,"
                + "\"coordType\":\"gcj02\",\"locSource\":\"gps\",\"deviceId\":\"d1\"}";
        assertThatThrownBy(() -> svc.punch(signals, photo, "127.0.0.1")).isSameAs(dbBoom);
        assertThat(txDuringCapture[0]).as("capture 执行期间不应存在活跃数据库事务").isFalse();
        verify(failingFileStore).delete("checkin/202612/abcdef123456_a.jpg");
        verify(failingFileStore).delete("checkin/202612/abcdef123456_a_thumb.jpg");
    }
}
