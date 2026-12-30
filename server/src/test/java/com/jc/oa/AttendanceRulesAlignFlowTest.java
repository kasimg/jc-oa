package com.jc.oa;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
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
 * 打卡规则对齐 (打卡解禁线刀① G4/G5/G6): 凌晨卡归属、未分组拒打卡、时段外放行口径。
 * 刀② 起门户自助打卡关停, 时段外放行/未挂组口径由 App 打卡承接 (门户直调一律 AUTH-403)。
 * 用例编号与期望口径单源 server/tests/att-schedule-punch (PU11/MD05/MD06/PU02) +
 * docs/任务计划-考勤规则对齐-2026-11-14.md §3.1。
 */
class AttendanceRulesAlignFlowTest extends AttendanceTestSupport {

    private static final String DAY = "2026-07-06";

    private List<Map<String, Object>> punchesOf(long emp, String date) {
        return rows(get("/api/attendance/punches?size=50&employeeId=" + emp + "&from=" + date + "&to=" + date));
    }

    @Test
    @DisplayName("G4/PU11 次日 01:00 下班卡归前一天: 前一天判正常, 次日不受影响")
    void earlyMorningOffCardBelongsToPreviousDay() {
        long emp = employee(fixedGroup());
        day(emp, DAY, "09:00", null);
        punch(emp, 2, "2026-07-07 01:00:00");
        assertOk(recalc(emp, DAY, "2026-07-07"));
        List<Map<String, Object>> prev = punchesOf(emp, DAY);
        assertThat(prev).extracting(r -> r.get("punchedAt"))
                .contains(DAY + " 09:00:00", "2026-07-07 01:00:00");
        assertThat(prev).extracting(r -> r.get("workDate")).containsOnly(DAY);
        assertThat(punchesOf(emp, "2026-07-07")).as("次日卡池不含凌晨卡").isEmpty();
        // G4 第二症状: 归属日对了, 但早退分钟仍按「时刻」比 (次日 01:00 vs 18:00 = 1020 分钟)
        assertThat(daily(emp, DAY).get("earlyMinutes")).as("凌晨下班卡不算早退").isEqualTo(0);
        assertThat(statusOn(emp, DAY)).as("前一日不缺卡=正常").isEqualTo(1);
    }

    @Test
    @DisplayName("G4 04:00 及之后的次日下班卡仍归自然日")
    void offCardAfterBoundaryStaysOnNaturalDay() {
        long emp = employee(fixedGroup());
        punch(emp, 2, "2026-07-07 04:00:00");
        assertThat(punchesOf(emp, "2026-07-07")).hasSize(1);
        assertThat(punchesOf(emp, DAY)).isEmpty();
    }

    @Test
    @DisplayName("G5/MD05 门户自助打卡已关停 (2026-11-14 拍板): 撤点后一律 AUTH-403, 挂组也不放行")
    void selfPunchRevokedByPortalShutdown() {
        long emp = employee(null);
        String session = account(emp);
        pin("2026-07-06 08:58:00");
        assertThat(code(postAs(session, "/api/attendance/self/punch", Map.of("punchType", 1))))
                .as("撤点后撞权限闸").isEqualTo("AUTH-403");
        bind(fixedGroup(), emp);
        assertThat(code(postAs(session, "/api/attendance/self/punch", Map.of("punchType", 1))))
                .as("挂组后仍拒: 关停的是入口与授权, 不是组闸").isEqualTo("AUTH-403");
    }

    @Test
    @DisplayName("G6/PU02 时段外不拦的口径移由 App 打卡承接 (门户口已关停)")
    void appPunchOutsideCardWindowNotBlocked() throws IOException {
        long narrow = shift(Map.of("workStart", "09:00", "workEnd", "18:00", "restStart", "12:00",
                "restEnd", "13:00", "graceMinutes", 0, "cardStart", "08:30", "cardEnd", "18:30"));
        long emp = employee(group(narrow, 1, MON_TO_FRI));
        // CROWD 窗只有下限没有上限: 拨钟须晚于他类遗留打卡记录 (存量 ≤ 2026-12-01; 原 07-06 20:00 会吃 08-04 遗留)
        pin("2026-12-02 20:00:00");
        String verdict = appPunchRaw(account(emp), 2);
        assertOk(verdict);
        assertThat(number(verdict, "result")).as(verdict).isEqualTo(1);
        assertThat(punchesOf(emp, "2026-12-02")).hasSize(1);
    }

    @Test
    @DisplayName("G6 管理补录仍在卡窗外拒 ATT-1050 (补录口保留时段闸)")
    void adminBackfillStillEnforcesCardWindow() {
        long narrow = shift(Map.of("workStart", "09:00", "workEnd", "18:00", "restStart", "12:00",
                "restEnd", "13:00", "graceMinutes", 0, "cardStart", "08:30", "cardEnd", "18:30"));
        long emp = employee(group(narrow, 1, MON_TO_FRI));
        assertThat(code(post("/api/attendance/punch/record", Map.of("employeeId", String.valueOf(emp),
                "punchType", 2, "punchedAt", "2026-07-06 20:00:00"))))
                .as("卡窗外补录拒").isEqualTo("ATT-1050");
    }

    @Test
    @DisplayName("G5/MD06 未分组员工 App 打卡拒 CHK-1008 (checkin judge 前置)")
    void appPunchRequiresGroup() throws IOException {
        long emp = employee(null);
        assertThat(code(appPunchRaw(account(emp)))).as("未挂组拒").isEqualTo("CHK-1008");
    }

    @Test
    @DisplayName("G5/MD06 未分组员工 App 打卡页总览可加载 (shift=null, 原 anchor NPE 500)")
    void appSelfOverviewUngroupedReturnsShiftNull() {
        long emp = employee(null);
        String resp = getAs(account(emp), "/api/checkin/self");
        assertOk(resp);
        assertThat(dataValue(resp, "rows.shift")).as("未挂组 shift=null").isNull();
        assertThat(dataValue(resp, "rows.serverTime")).as("总览仍下发服务端时钟").isNotBlank();
    }

    /** App 打卡最小请求: 恒带 photo (2026-11-25 起 photo required=false, 免拍轨另钉于 PunchClockFlow PH 系列) */
    private String appPunchRaw(String session) throws IOException {
        return appPunchRaw(session, 1);
    }

    /** App 打卡最小请求 (指定卡型: 1上班/2下班) */
    private String appPunchRaw(String session, int punchType) throws IOException {
        HttpHeaders photoHeaders = new HttpHeaders();
        photoHeaders.setContentType(MediaType.IMAGE_JPEG);
        ByteArrayResource photo = new ByteArrayResource(jpeg()) {
            @Override
            public String getFilename() {
                return "face.jpg";
            }
        };
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.COOKIE, session);
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        LinkedMultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("signals", "{\"punchType\":" + punchType + ",\"lat\":32.213621,\"lng\":119.505296,"
                + "\"accuracy\":15,\"coordType\":\"gcj02\",\"locSource\":\"gps\",\"deviceId\":\"it-device\"}");
        form.add("photo", new HttpEntity<>(photo, photoHeaders));
        return rest.exchange("/api/checkin/punch", HttpMethod.POST,
                new HttpEntity<>(form, headers), String.class).getBody();
    }

    /** 最小合法 jpeg (64×64 全黑); 人脸底片首拍自动采集, 内容不参与判定 */
    private static byte[] jpeg() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB), "jpg", out);
        return out.toByteArray();
    }
}
