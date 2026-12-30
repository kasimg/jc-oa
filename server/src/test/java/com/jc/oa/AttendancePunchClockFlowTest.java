package com.jc.oa;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jc.oa.common.base.OaTime;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.HashMap;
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
 * 打卡入口回归 (排班打卡联动测试 PU 回归类), 拨钟钉住「现在」: 门户自助打卡已关停 (端点保留+撤点 →
 * 非 admin 直调 AUTH-403)、App 打卡通过镜像考勤流水 (来源 6) / 可疑不镜像、封账月 App 打卡照落流水
 * 但月报不动、管理补录来源 1、同刻重复拒 ATT-1020。
 * App 人脸走缺省 mock provider (首拍建底片, 恒通过)。
 */
class AttendancePunchClockFlowTest extends AttendanceTestSupport {

    private static final double HQ_LAT = 32.213621;
    private static final double HQ_LNG = 119.505296;

    private List<Map<String, Object>> punchesOf(long emp, String date) {
        return rows(get("/api/attendance/punches?size=50&employeeId=" + emp + "&from=" + date + "&to=" + date));
    }

    private static byte[] jpeg() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB), "jpg", out);
        return out.toByteArray();
    }

    private String appPunch(String session, boolean mockLocation) throws IOException {
        return appPunchAt(session, HQ_LAT, HQ_LNG, true, mockLocation);
    }

    /** 坐标/带照可控变体 (2026-11-25 外勤+拍照配置化刀钉桩用) */
    private String appPunchAt(String session, double lat, double lng, boolean withPhoto) throws IOException {
        return appPunchAt(session, lat, lng, withPhoto, false);
    }

    private String appPunchAt(String session, double lat, double lng, boolean withPhoto, boolean mockLocation) throws IOException {
        Map<String, Object> signals = new HashMap<>(Map.of("punchType", 1, "lat", lat, "lng", lng, "accuracy", 15,
                "coordType", "gcj02", "locSource", "gps", "deviceId", "it-device"));
        signals.put("mock", mockLocation);
        return punchExchange(session, signals, withPhoto);
    }

    /** WiFi 轨变体 (V297): 无 lat/lng = 无定位, 仅携 wifiBssid; 带照可控 */
    private String appPunchWifi(String session, String bssid, boolean withPhoto) throws IOException {
        Map<String, Object> signals = new HashMap<>(Map.of("punchType", 1, "accuracy", 15,
                "coordType", "gcj02", "locSource", "wifi", "deviceId", "it-device", "wifiBssid", bssid));
        return punchExchange(session, signals, withPhoto);
    }

    /** signals + 带照可控 → multipart 提交 (坐标轨/WiFi 轨共用) */
    private String punchExchange(String session, Map<String, Object> signals, boolean withPhoto) throws IOException {
        LinkedMultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("signals", new ObjectMapper().writeValueAsString(signals));
        if (withPhoto) {
            HttpHeaders photoHeaders = new HttpHeaders();
            photoHeaders.setContentType(MediaType.IMAGE_JPEG);
            ByteArrayResource photo = new ByteArrayResource(jpeg()) {
                @Override
                public String getFilename() {
                    return "face.jpg";
                }
            };
            form.add("photo", new HttpEntity<>(photo, photoHeaders));
        }
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.COOKIE, session);
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        return rest.exchange("/api/checkin/punch", HttpMethod.POST, new HttpEntity<>(form, headers), String.class).getBody();
    }

    @Test
    @DisplayName("F10 可打卡时段外提示: 时刻截到秒, 提示串不含纳秒")
    void outOfWindowMessageTruncatesNanos() {
        long narrow = shift(Map.of("workStart", "09:00", "workEnd", "18:00", "restStart", "12:00",
                "restEnd", "13:00", "graceMinutes", 0, "cardStart", "08:30", "cardEnd", "18:30"));
        long emp = employee(group(narrow, 1, MON_TO_FRI));
        // 服务端时钟带纳秒 (自助/模拟 punchedAt 空即取 OaTime.now)
        OaTime.pinForTest(LocalDateTime.of(2026, 7, 6, 20, 0, 0, 123_456_789));
        String resp = post("/api/attendance/simulate/punch",
                Map.of("employeeId", String.valueOf(emp), "punchType", 1));
        assertThat(code(resp)).isEqualTo("ATT-1050");
        // 截秒后 LocalTime.toString 省掉零秒位 → 「20:00」; 真值要点 = 提示串里没有纳秒尾巴
        assertThat(resp).as(resp).contains("20:00").doesNotContain("123456789");
    }

    @Test
    @DisplayName("PU07 门户自助打卡间隔闸 (F12): 5 分钟内第二次拒 ATT-1105, 满间隔放行; 管理补录不受该闸")
    void selfPunchIntervalGate() {
        long emp = employee(fixedGroup());
        long smokeId = idOf("select id from sys_user where username = '" + SMOKE_USER + "'");
        // 自助端点权限点 attendance.punch.self 已在 V263 撤销, 只有 admin 基线可达 → 桥 smoke 账号
        jdbc.update("update hros_employee set sys_user_id = null where sys_user_id = ?", smokeId);
        jdbc.update("update hros_employee set sys_user_id = ? where id = ?", smokeId, emp);
        try {
            pin("2026-07-06 08:58:00");
            assertOk(post("/api/attendance/self/punch", Map.of("punchType", 1)));
            pin("2026-07-06 09:01:00");
            assertThat(code(post("/api/attendance/self/punch", Map.of("punchType", 2))))
                    .as("F12: 门户与 App 同口径拦 5 分钟内重复").isEqualTo("ATT-1105");
            assertThat(punchesOf(emp, "2026-07-06")).as("被拒不落流水").hasSize(1);
            pin("2026-07-06 09:03:00");
            assertOk(post("/api/attendance/self/punch", Map.of("punchType", 2)));
            assertThat(punchesOf(emp, "2026-07-06")).as("隔满 5 分钟放行").hasSize(2);
            // 管理补录 (record) 不挂间隔闸: 同员工 1 分钟内的第三次卡照落
            assertOk(post("/api/attendance/punch/record", Map.of("employeeId", String.valueOf(emp),
                    "punchType", 1, "punchedAt", "2026-07-06 09:04:00")));
        } finally {
            jdbc.update("update hros_employee set sys_user_id = null where id = ?", emp);
        }
    }

    @Test
    @DisplayName("PU01 门户自助打卡已关停 (2026-11-14 拍板): 端点保留但授权已撤, 非 admin 直调拒 AUTH-403")
    void selfPunchRevokedAfterPortalShutdown() {
        long emp = employee(fixedGroup());
        String session = account(emp);
        pin("2026-07-06 08:58:00");
        assertThat(code(postAs(session, "/api/attendance/self/punch", Map.of("punchType", 1))))
                .as("撤点后无 authorization 载体支撑 → 写闸 AUTH-403").isEqualTo("AUTH-403");
        assertThat(punchesOf(emp, "2026-07-06")).as("被拒不留流水").isEmpty();
    }

    @Test
    @DisplayName("PU03 门户自助打卡关停后, 未桥接账号同样先撞权限闸 AUTH-403 (闸序: 权限先于身份)")
    void unbridgedAccountRejectedByPermissionGateFirst() {
        String session = account(null);
        assertThat(code(postAs(session, "/api/attendance/self/punch", Map.of("punchType", 1))))
                .isEqualTo("AUTH-403");
    }

    @Test
    @DisplayName("PU05/PU06 App 打卡: 通过即镜像考勤流水 (来源 6); 模拟定位判可疑不镜像")
    void appPunchMirrorsOnlyWhenPassed() throws IOException {
        pin("2026-07-06 09:00:00");
        long passed = employee(fixedGroup());
        String verdict = appPunch(account(passed), false);
        assertOk(verdict);
        assertThat(number(verdict, "result")).as(verdict).isEqualTo(1);
        assertThat(punchesOf(passed, "2026-07-06")).extracting(r -> ((Number) r.get("source")).intValue()).containsExactly(6);
        long suspicious = employee(fixedGroup());
        String mocked = appPunch(account(suspicious), true);
        assertOk(mocked);
        assertThat(number(mocked, "result")).as(mocked).isEqualTo(2);
        assertThat(punchesOf(suspicious, "2026-07-06")).isEmpty();
    }

    @Test
    @DisplayName("FW01/FW02 外勤打卡: 出圈带照 = 通过+镜像 source 6; 出圈无照 = FIELD_PHOTO_REQUIRED 拒不镜像")
    void fieldWorkMirrorsWithPhotoOnly() throws IOException {
        // 拨钟落在 MR-12 (08-04 09:00) 之后 ≥5min: CROWD 窗只有下限没有上限,
        // 共库下任何更晚拨钟的用例都会污染早拨钟用例的聚集计数
        // 开关自管: 免拍态下无照才走 FIELD_PHOTO_REQUIRED 留证拒 (开关开时无照 = CHK-1003 硬拒)
        jdbc.update("update sys_config set config_value = 'false' where config_key = 'checkin.photo_required'");
        try {
            pin("2026-08-04 09:05:00");
            long withPhotoEmp = employee(fixedGroup());
            String with = appPunchAt(account(withPhotoEmp), 32.100000, 119.400000, true);
            assertOk(with);
            assertThat(number(with, "result")).as(with).isEqualTo(1);
            assertThat(with).contains("FIELD_WORK");
            assertThat(punchesOf(withPhotoEmp, "2026-08-04"))
                    .extracting(r -> ((Number) r.get("source")).intValue()).containsExactly(6);
            pin("2026-08-04 09:10:00");
            long noPhotoEmp = employee(fixedGroup());
            String without = appPunchAt(account(noPhotoEmp), 32.100000, 119.400000, false);
            assertOk(without);
            assertThat(number(without, "result")).as(without).isEqualTo(3);
            assertThat(without).contains("FIELD_PHOTO_REQUIRED");
            assertThat(punchesOf(noPhotoEmp, "2026-08-04")).isEmpty();
        } finally {
            jdbc.update("update sys_config set config_value = 'true' where config_key = 'checkin.photo_required'");
        }
    }

    @Test
    @DisplayName("PH01/PH02 拍照开关关: 范围内无照 = 通过镜像; 外勤无照仍拒 (开关绕不过外勤必拍)")
    void photoConfigOffSkipsPhotoButNotFieldWork() throws IOException {
        jdbc.update("update sys_config set config_value = 'false' where config_key = 'checkin.photo_required'");
        try {
            // 拨钟接 FW 用例之后 (08-04 09:15/09:20): CROWD 窗无上限, 共库拨钟须全序错开
            pin("2026-08-04 09:15:00");
            long inRange = employee(fixedGroup());
            String noPhoto = appPunchAt(account(inRange), HQ_LAT, HQ_LNG, false);
            assertOk(noPhoto);
            assertThat(number(noPhoto, "result")).as(noPhoto).isEqualTo(1);
            assertThat(punchesOf(inRange, "2026-08-04"))
                    .extracting(r -> ((Number) r.get("source")).intValue()).containsExactly(6);
            pin("2026-08-04 09:20:00");
            long field = employee(fixedGroup());
            String fieldNoPhoto = appPunchAt(account(field), 32.100000, 119.400000, false);
            assertOk(fieldNoPhoto);
            assertThat(number(fieldNoPhoto, "result")).as(fieldNoPhoto).isEqualTo(3);
            assertThat(punchesOf(field, "2026-08-04")).isEmpty();
        } finally {
            jdbc.update("update sys_config set config_value = 'true' where config_key = 'checkin.photo_required'");
        }
    }

    @Test
    @DisplayName("WF01/WF02 WiFi 打卡 (V297): BSSID 命中无定位无照 = 通过+镜像 source 6; 未命中无定位 = 拒不镜像")
    void wifiPunchMirrorsWhenBssidMatched() throws IOException {
        // 拨钟接 PH 用例之后 (08-04 09:25/09:30): CROWD 窗无上限, 共库拨钟须全序错开
        jdbc.update("update sys_config set config_value = 'false' where config_key = 'checkin.photo_required'");
        long pointId = idOf("select id from hros_att_card_point where name = '公司总部' and deleted = false");
        jdbc.update("insert into hros_att_card_wifi (ssid, mac, card_point_id) values (?, ?, ?)",
                "公司WiFi", "aa:bb:cc:dd:ee:ff", pointId);
        try {
            pin("2026-08-04 09:25:00");
            long matched = employee(fixedGroup());
            String hit = appPunchWifi(account(matched), "aa:bb:cc:dd:ee:ff", false);
            assertOk(hit);
            assertThat(number(hit, "result")).as(hit).isEqualTo(1);
            assertThat(hit).contains("WIFI_MATCHED");
            assertThat(punchesOf(matched, "2026-08-04"))
                    .extracting(r -> ((Number) r.get("source")).intValue()).containsExactly(6);
            pin("2026-08-04 09:30:00");
            long missed = employee(fixedGroup());
            String miss = appPunchWifi(account(missed), "11:22:33:44:55:66", false);
            assertOk(miss);
            assertThat(number(miss, "result")).as(miss).isEqualTo(3);
            assertThat(miss).contains("LOCATION_INVALID");
            assertThat(punchesOf(missed, "2026-08-04")).isEmpty();
        } finally {
            jdbc.update("update sys_config set config_value = 'true' where config_key = 'checkin.photo_required'");
            jdbc.update("delete from hros_att_card_wifi where mac = 'aa:bb:cc:dd:ee:ff'");
        }
    }

    @Test
    @DisplayName("PU08/PU10 管理补录: 来源 1; 同刻重复拒 ATT-1020")
    void adminBackfillAndDuplicate() {
        long emp = employee(fixedGroup());
        Map<String, Object> body = Map.of("employeeId", String.valueOf(emp), "punchType", 1, "punchedAt", "2026-07-06 09:00:00");
        String first = post("/api/attendance/punch/record", body);
        assertOk(first);
        assertThat(number(first, "source")).isEqualTo(1);
        assertThat(code(post("/api/attendance/punch/record", body))).isEqualTo("ATT-1020");
    }

    @Test
    @DisplayName("PU11 管理补录无组闸 (F-D7): 未挂组员工拒 ATT-1090, 挂组后同请求放行")
    void adminBackfillRequiresGroup() {
        long emp = employee(null);
        Map<String, Object> body = Map.of("employeeId", String.valueOf(emp), "punchType", 1, "punchedAt", "2026-07-06 09:00:00");
        assertThat(code(post("/api/attendance/punch/record", body))).as("无组先拒").isEqualTo("ATT-1090");
        bind(fixedGroup(), emp);
        assertOk(post("/api/attendance/punch/record", body));
    }

    @Test
    @DisplayName("MR-12 封账月 App 打卡: 通过后流水照落 (source=6), 已封账月报数字不变")
    void appPunchIntoSealedMonthKeepsMonthlyNumbers() throws IOException {
        long groupId = fixedGroup();
        long emp = employee(groupId);
        pin("2026-08-03 09:00:00");
        day(emp, "2026-08-03", "09:00", "18:00");
        assertOk(recalc(emp, "2026-08-03", "2026-08-03"));
        assertOk(recalcMonth(emp, 2026, 8));
        pin("2026-09-01 09:00:00"); // V222 只封已结束月: 拨出 8 月再封
        // D28 起代确认前置兜底重算, 基线取封账瞬间数字 (之后任何写动作不得再动月报)
        assertOk(post("/api/attendance/monthly/confirm", ymOf(emp, 2026, 8)));
        assertOk(seal(groupId, 2026, 8));
        Map<String, Object> sealedSnapshot = monthly(emp, 2026, 8);
        // App 打卡 work_date 由服务端时钟判定 —— 时钟必须拨回 8 月内才落在已封账月
        pin("2026-08-04 09:00:00");
        String verdict = appPunch(account(emp), false);
        assertOk(verdict);
        assertThat(number(verdict, "result")).as(verdict).isEqualTo(1);
        assertThat(punchesOf(emp, "2026-08-04")).extracting(r -> ((Number) r.get("source")).intValue())
                .as("镜像流水照落 source=6").containsExactly(6);
        // 月报数字不变: 封账后新增流水不触发重算 (8/4 无日结行, 月报口径按封账时快照)
        Map<String, Object> after = monthly(emp, 2026, 8);
        assertThat(after.get("sealed")).as("仍为已封账").isEqualTo(true);
        assertThat(num(after, "lateCount")).isEqualTo(num(sealedSnapshot, "lateCount"));
        assertThat(num(after, "earlyCount")).isEqualTo(num(sealedSnapshot, "earlyCount"));
        assertThat(num(after, "absentDays")).isEqualTo(num(sealedSnapshot, "absentDays"));
        assertThat(after.get("overtimePayMinutes")).isEqualTo(sealedSnapshot.get("overtimePayMinutes"));
        // 已封账月仍旧拒重算 (ATT-1082) —— 流水照落不等于账可改
        assertThat(code(recalcMonth(emp, 2026, 8))).isEqualTo("ATT-1082");
    }
}
