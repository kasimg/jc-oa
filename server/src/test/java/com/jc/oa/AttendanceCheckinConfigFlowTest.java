package com.jc.oa;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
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
 * 打卡配置真 PG 闭环: 考勤组挂打卡点 (V298, 组绑定集内通过镜像 / 配空集 NO_CARD_POINT 拒 /
 * WiFi 随组点集同步过滤 / 窄更新保 member/bind 成员不洗) + 活体开关 (V299, 关=跳过活体段 / 开=mock 通道恒过)。
 * App 人脸走缺省 mock provider。拨钟接 AttendancePunchClockFlowTest WF 用例之后 (08-04 09:35+),
 * CROWD 窗无上限共库须全序错开。App 提交助手与 AttendancePunchClockFlowTest 同形状 (两份容忍,
 * 基类近 300 行线不便收编)。
 */
class AttendanceCheckinConfigFlowTest extends AttendanceTestSupport {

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

    /** signals + 带照可控 → multipart 提交 */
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

    /** 种子点坐标带照打卡 */
    private String appPunch(String session) throws IOException {
        Map<String, Object> signals = new HashMap<>(Map.of("punchType", 1, "lat", HQ_LAT, "lng", HQ_LNG,
                "accuracy", 15, "coordType", "gcj02", "locSource", "gps", "deviceId", "it-device", "mock", false));
        return punchExchange(session, signals, true);
    }

    /** 无定位仅携 WiFi BSSID 打卡 */
    private String appPunchWifi(String session, String bssid) throws IOException {
        Map<String, Object> signals = new HashMap<>(Map.of("punchType", 1, "accuracy", 15,
                "coordType", "gcj02", "locSource", "wifi", "deviceId", "it-device", "wifiBssid", bssid));
        return punchExchange(session, signals, false);
    }

    @Test
    @DisplayName("GP01/GP02 组绑定种子点内打卡通过镜像; 配无此点集过滤为空 NO_CARD_POINT 拒 (未配回落由 PU 系列守恒)")
    void groupCardPointsBinding() throws IOException {
        long pointId = idOf("select id from hros_att_card_point where name = '公司总部' and deleted = false");
        pin("2026-08-04 09:35:00");
        long boundGroup = fixedGroup();
        jdbc.update("update hros_att_group set card_point_ids = ?::jsonb where id = ?", "[\"" + pointId + "\"]", boundGroup);
        long boundEmp = employee(boundGroup);
        String hit = appPunch(account(boundEmp));
        assertOk(hit);
        assertThat(number(hit, "result")).as(hit).isEqualTo(1);
        assertThat(punchesOf(boundEmp, "2026-08-04"))
                .extracting(r -> ((Number) r.get("source")).intValue()).containsExactly(6);
        pin("2026-08-04 09:40:00");
        long emptyGroup = fixedGroup();
        jdbc.update("update hros_att_group set card_point_ids = '[\"99999\"]' where id = ?", emptyGroup);
        long emptyEmp = employee(emptyGroup);
        String miss = appPunch(account(emptyEmp));
        assertOk(miss);
        assertThat(number(miss, "result")).as(miss).isEqualTo(3);
        assertThat(miss).contains("NO_CARD_POINT");
        assertThat(punchesOf(emptyEmp, "2026-08-04")).isEmpty();
    }

    @Test
    @DisplayName("GP04 WiFi 随组点集同步过滤: 组绑种子点, WiFi 挂未绑定远点 → BSSID 不命中回落距离链拒")
    void groupWifiFilteredByBoundPoints() throws IOException {
        jdbc.update("update sys_config set config_value = 'false' where config_key = 'checkin.photo_required'");
        long seedId = idOf("select id from hros_att_card_point where name = '公司总部' and deleted = false");
        jdbc.update("insert into hros_att_card_point (name, address_name, card_range_m, longitude, latitude) values (?, ?, ?, ?, ?)",
                "GP远点", "GP远点", 200, 116.407396, 39.904200);
        long farId = idOf("select id from hros_att_card_point where name = 'GP远点' and deleted = false");
        jdbc.update("insert into hros_att_card_wifi (ssid, mac, card_point_id) values (?, ?, ?)", "GP远WiFi", "11:22:33:44:55:66", farId);
        try {
            pin("2026-08-04 09:45:00");
            long group = fixedGroup();
            jdbc.update("update hros_att_group set card_point_ids = ?::jsonb where id = ?", "[\"" + seedId + "\"]", group);
            long emp = employee(group);
            String resp = appPunchWifi(account(emp), "11:22:33:44:55:66");
            assertOk(resp);
            assertThat(number(resp, "result")).as(resp).isEqualTo(3);
            assertThat(resp).contains("LOCATION_INVALID").doesNotContain("WIFI_MATCHED");
            assertThat(punchesOf(emp, "2026-08-04")).isEmpty();
        } finally {
            jdbc.update("update sys_config set config_value = 'true' where config_key = 'checkin.photo_required'");
            jdbc.update("delete from hros_att_card_wifi where mac = '11:22:33:44:55:66'");
            jdbc.update("delete from hros_att_card_point where name = 'GP远点'");
        }
    }

    @Test
    @DisplayName("GP05 WiFi 取消挂接置 null (FieldStrategy.ALWAYS): save 不带 cardPointId → card_point_id 落 null")
    void wifiUnlinkSetsNull() {
        long pointId = idOf("select id from hros_att_card_point where name = '公司总部' and deleted = false");
        jdbc.update("insert into hros_att_card_wifi (ssid, mac, card_point_id) values (?, ?, ?)",
                "GP挂接WiFi", "22:33:44:55:66:77", pointId);
        long wifiId = idOf("select id from hros_att_card_wifi where mac = '22:33:44:55:66:77' and deleted = false");
        try {
            // 取消挂接: save 不带 cardPointId (前端置空 → undefined → null), 整单覆盖须写 null
            assertOk(post("/api/attendance/card-wifi/save",
                    Map.of("id", String.valueOf(wifiId), "ssid", "GP挂接WiFi", "mac", "22:33:44:55:66:77")));
            Long linked = jdbc.queryForObject("select card_point_id from hros_att_card_wifi where id = ?", Long.class, wifiId);
            assertThat(linked).as("取消挂接后 card_point_id 须落 null").isNull();
        } finally {
            jdbc.update("delete from hros_att_card_wifi where mac = '22:33:44:55:66:77'");
        }
    }

    @Test
    @DisplayName("GP06 组适用打卡点窄更新: member/bind 挂入成员不洗; 空集落 '[]' 跟随全局; 查无 ATT-1001")
    void groupCardPointsNarrowSaveKeepsMembers() {
        long pointId = idOf("select id from hros_att_card_point where name = '公司总部' and deleted = false");
        long group = fixedGroup();
        long emp = employee(group);   // member/bind 挂组, 不进组 scope 快照 (误摘成员根因场景)
        assertOk(post("/api/attendance/group/card-points",
                Map.of("id", String.valueOf(group), "cardPointIds", List.of(String.valueOf(pointId)))));
        assertThat(jdbc.queryForObject("select card_point_ids from hros_att_group where id = ?", String.class, group))
                .isEqualTo("[\"" + pointId + "\"]");
        assertThat(jdbc.queryForObject("select count(*) from hros_att_group_member "
                + "where group_id = ? and employee_id = ? and deleted = false", Long.class, group, emp))
                .as("窄更新不得摘除 member/bind 挂入的成员").isEqualTo(1L);
        assertOk(post("/api/attendance/group/card-points",
                Map.of("id", String.valueOf(group), "cardPointIds", List.of())));
        assertThat(jdbc.queryForObject("select card_point_ids from hros_att_group where id = ?", String.class, group))
                .isEqualTo("[]");
        assertThat(post("/api/attendance/group/card-points",
                Map.of("id", "999999999", "cardPointIds", List.of()))).contains("ATT-1001");
    }

    @Test
    @DisplayName("LV01/LV02 活体开关 (V299): 关 = 跳过活体段 (livenessPass 非 true); 开 = mock 通道恒过 true")
    void livenessConfigSwitch() throws IOException {
        jdbc.update("update sys_config set config_value = 'false' where config_key = 'checkin.liveness_required'");
        try {
            pin("2026-08-04 09:50:00");
            long offEmp = employee(fixedGroup());
            String off = appPunch(account(offEmp));
            assertOk(off);
            assertThat(number(off, "result")).as(off).isEqualTo(1);
            assertThat(off).as(off).doesNotContain("\"livenessPass\":true");
            jdbc.update("update sys_config set config_value = 'true' where config_key = 'checkin.liveness_required'");
            pin("2026-08-04 09:55:00");
            long onEmp = employee(fixedGroup());
            String on = appPunch(account(onEmp));
            assertOk(on);
            assertThat(number(on, "result")).as(on).isEqualTo(1);
            assertThat(on).as(on).contains("\"livenessPass\":true");
        } finally {
            jdbc.update("update sys_config set config_value = 'true' where config_key = 'checkin.liveness_required'");
        }
    }

    @Test
    @DisplayName("LP01-LP03 定位方式配置: 默认 amap → 保存 system 后 self 下发 system; 非法值拒 SYS-0067; 非 dict 点 AUTH-403")
    void locationProviderConfigSwitch() {
        long emp = employee(fixedGroup());
        String session = account(emp);
        String before = getAs(session, "/api/checkin/self");
        assertOk(before);
        assertThat(dataValue(before, "rows.locationProvider")).as("默认高德定位").isEqualTo("amap");
        try {
            String save = post("/api/system/checkinLocationProviderSave",
                    Map.of("provider", "system"));
            assertOk(save);
            assertThat(save).as(save).contains("\"data\":\"system\"");
            String after = getAs(session, "/api/checkin/self");
            assertOk(after);
            assertThat(dataValue(after, "rows.locationProvider")).as("切换后下发 system").isEqualTo("system");
            assertThat(code(post("/api/system/checkinLocationProviderSave",
                    Map.of("provider", "amap")))).isEqualTo("OK");
            assertThat(code(post("/api/system/checkinLocationProviderSave",
                    Map.of("provider", "bad")))).as("值域外拒").isEqualTo("SYS-0067");
            assertThat(code(postAs(session, "/api/system/checkinLocationProviderSave",
                    Map.of("provider", "system")))).as("非 dict 点无权").isEqualTo("AUTH-403");
        } finally {
            jdbc.update("update sys_config set config_value = 'amap' "
                    + "where config_key = 'checkin.location_provider'");
        }
    }

    @Test
    @DisplayName("CROWD 窗上界: 同点未来时刻他人员工记录不计入聚集数")
    void crowdWindowExcludesFutureRecords() throws IOException {
        pin("2026-12-02 10:00:30");
        for (int i = 0; i < 3; i++) {
            String future = appPunch(account(employee(fixedGroup())));
            assertOk(future);
            assertThat(number(future, "result")).as(future).isEqualTo(1);
        }
        pin("2026-12-02 10:00:00");
        String resp = appPunch(account(employee(fixedGroup())));
        assertOk(resp);
        assertThat(number(resp, "result")).as("未来记录不入 CROWD 窗: " + resp).isEqualTo(1);
    }
}