package com.jc.oa;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 可疑打卡通知 (V302): 可疑卡落库同事务通知配置的接收人 (sys_config
 * checkin.suspicious_notify_users), 空/全失效回落人事 hr 角色; 通过/拒绝/preview 不发;
 * 保存端点二次校验 (≤20 + 逐个启用内部账号)。
 * 拨钉 2026-12-01 (晚于全存量拨钟 ≤2026-11-15): 本类记录不进他例 CROWD 下限;
 * 每例后回收本人打卡记录/消息/hr 绑定并复位配置, 先跑也不污染早拨钟用例。
 */
class CheckinSuspiciousNotifyTest extends AttendanceTestSupport {

    private static final double HQ_LAT = 32.213621;
    private static final double HQ_LNG = 119.505296;
    private static final String CONFIG_KEY = "checkin.suspicious_notify_users";

    private final List<Long> myEmps = new ArrayList<>();

    @AfterEach
    void cleanNotifyStubs() {
        for (long emp : myEmps) {
            jdbc.update("delete from hros_checkin_record where employee_id = ?", emp);
            Long uid = jdbc.queryForObject("select sys_user_id from hros_employee where id = ?", Long.class, emp);
            if (uid != null) {
                jdbc.update("delete from sys_message where receiver_id = ? and msg_type = 'checkin_suspicious'", uid);
                jdbc.update("delete from sys_user_role where user_id = ? and role_id = "
                        + "(select id from sys_role where role_key = 'hr')", uid);
            }
        }
        myEmps.clear();
        jdbc.update("update sys_config set config_value = '[]' where config_key = ?", CONFIG_KEY);
    }

    private long newEmp(Long groupId) {
        long emp = employee(groupId);
        myEmps.add(emp);
        return emp;
    }

    /** 接收人账号 (建档桥接, 不打卡): 回 sys_user id */
    private long receiver() {
        long emp = newEmp(null);
        account(emp);
        return userIdOf(emp);
    }

    private void bindHr(long userId) {
        jdbc.update("insert into sys_user_role (user_id, role_id) select ?, id from sys_role "
                + "where role_key = 'hr' on conflict (user_id, role_id) do nothing", userId);
    }

    private void configure(long... userIds) {
        List<String> ids = Arrays.stream(userIds).mapToObj(String::valueOf).toList();
        assertOk(post("/api/system/checkinSuspiciousNotifySave", Map.of("userIds", ids)));
    }

    private List<Map<String, Object>> messagesFor(long userId) {
        return jdbc.queryForList("select msg_type, title, content from sys_message "
                + "where receiver_id = ? and msg_type = 'checkin_suspicious' order by id", userId);
    }

    private List<Map<String, Object>> punchesOf(long emp, String date) {
        return rows(get("/api/attendance/punches?size=50&employeeId=" + emp + "&from=" + date + "&to=" + date));
    }

    private static byte[] jpeg() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB), "jpg", out);
        return out.toByteArray();
    }

    /** HQ 坐标带照提交 (mock 可控 → 通过/可疑) */
    private String punch(String session, boolean mock) throws IOException {
        Map<String, Object> signals = new HashMap<>(Map.of("punchType", 1, "lat", HQ_LAT, "lng", HQ_LNG,
                "accuracy", 15, "coordType", "gcj02", "locSource", "gps", "deviceId", "notify-device"));
        signals.put("mock", mock);
        return exchange(session, signals);
    }

    /** 无坐标无 WiFi 带照提交 → LOCATION_INVALID 拒绝 (落记录但不通知) */
    private String noLocationPunch(String session) throws IOException {
        Map<String, Object> signals = new HashMap<>(Map.of("punchType", 1, "accuracy", 15,
                "coordType", "gcj02", "locSource", "gps", "deviceId", "notify-device"));
        return exchange(session, signals);
    }

    private String exchange(String session, Map<String, Object> signals) throws IOException {
        LinkedMultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("signals", new ObjectMapper().writeValueAsString(signals));
        HttpHeaders photoHeaders = new HttpHeaders();
        photoHeaders.setContentType(MediaType.IMAGE_JPEG);
        ByteArrayResource photo = new ByteArrayResource(jpeg()) {
            @Override
            public String getFilename() {
                return "face.jpg";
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
    @DisplayName("SN01 可疑卡 → 配置接收人各一条 (标题/原因/未计考勤词面), 不镜像考勤; preview 与本人不发")
    void suspiciousPunchNotifiesConfiguredReceivers() throws IOException {
        pin("2026-12-01 09:00:00");
        long u1 = receiver();
        long u2 = receiver();
        configure(u1, u2);
        long emp = newEmp(fixedGroup());
        String session = account(emp);
        assertOk(postAs(session, "/api/checkin/preview", Map.of("punchType", 1, "lat", HQ_LAT, "lng", HQ_LNG,
                "accuracy", 15, "coordType", "gcj02", "mock", true)));
        assertThat(messagesFor(u1)).as("preview 只判不落表不发").isEmpty();
        String verdict = punch(session, true);
        assertOk(verdict);
        assertThat(number(verdict, "result")).as(verdict).isEqualTo(2);
        assertThat(punchesOf(emp, "2026-12-01")).as("可疑不镜像考勤").isEmpty();
        for (long u : List.of(u1, u2)) {
            List<Map<String, Object>> msgs = messagesFor(u);
            assertThat(msgs).hasSize(1);
            assertThat((String) msgs.get(0).get("title")).contains("考勤测试员");
            assertThat((String) msgs.get(0).get("content"))
                    .contains("上班").contains("检测到模拟定位标记").contains("未计入考勤");
        }
        assertThat(messagesFor(userIdOf(emp))).as("打卡本人不在名单不发").isEmpty();
    }

    @Test
    @DisplayName("SN02 通过卡与拒绝卡都不发通知")
    void passedAndRejectedPunchesSendNothing() throws IOException {
        pin("2026-12-01 09:10:00");
        long u = receiver();
        configure(u);
        long passed = newEmp(fixedGroup());
        String ok = punch(account(passed), false);
        assertOk(ok);
        assertThat(number(ok, "result")).as(ok).isEqualTo(1);
        pin("2026-12-01 09:15:00");
        long rejected = newEmp(fixedGroup());
        String rej = noLocationPunch(account(rejected));
        assertOk(rej);
        assertThat(number(rej, "result")).as(rej).isEqualTo(3);
        assertThat(messagesFor(u)).isEmpty();
    }

    @Test
    @DisplayName("SN03 配置为空 → 回落人事 hr 角色启用账号 (非 hr 账号不收)")
    void emptyConfigFallsBackToHrRole() throws IOException {
        pin("2026-12-01 09:20:00");
        long hr = receiver();
        bindHr(hr);
        long plain = receiver();
        long emp = newEmp(fixedGroup());
        assertOk(punch(account(emp), true));
        assertThat(messagesFor(hr)).hasSize(1);
        assertThat(messagesFor(plain)).isEmpty();
    }

    @Test
    @DisplayName("SN04 配置名单全失效 (停用) → 过滤后回落 hr 角色")
    void staleConfigFallsBackToHrRole() throws IOException {
        pin("2026-12-01 09:25:00");
        long stale = receiver();
        configure(stale);
        jdbc.update("update sys_user set status = 1 where id = ?", stale);
        long hr = receiver();
        bindHr(hr);
        long emp = newEmp(fixedGroup());
        assertOk(punch(account(emp), true));
        assertThat(messagesFor(stale)).as("停用账号被过滤").isEmpty();
        assertThat(messagesFor(hr)).hasSize(1);
    }

    @Test
    @DisplayName("SN05 保存端点二次校验: 非账号/非数字 SYS-0063, 超 20 SYS-0062; 去重落库, 空表清空")
    void saveEndpointValidatesReceivers() {
        assertThat(code(post("/api/system/checkinSuspiciousNotifySave",
                Map.of("userIds", List.of("999999999"))))).isEqualTo("SYS-0063");
        assertThat(code(post("/api/system/checkinSuspiciousNotifySave",
                Map.of("userIds", List.of("abc"))))).isEqualTo("SYS-0063");
        List<String> tooMany = IntStream.rangeClosed(1, 21).mapToObj(String::valueOf).toList();
        assertThat(code(post("/api/system/checkinSuspiciousNotifySave",
                Map.of("userIds", tooMany)))).isEqualTo("SYS-0062");
        long u = receiver();
        assertOk(post("/api/system/checkinSuspiciousNotifySave",
                Map.of("userIds", List.of(String.valueOf(u), String.valueOf(u)))));
        assertThat(configValue()).isEqualTo("[\"" + u + "\"]");
        assertOk(post("/api/system/checkinSuspiciousNotifySave", Map.of("userIds", List.of())));
        assertThat(configValue()).isEqualTo("[]");
    }

    private String configValue() {
        return jdbc.queryForObject("select config_value from sys_config where config_key = ?",
                String.class, CONFIG_KEY);
    }
}