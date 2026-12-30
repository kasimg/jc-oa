package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 公出 (10) / 出差 (11) 时间三段式: 字段能力表 (开始/结束时间 = 日期+时刻, 无地点; 外出时长折算展示) +
 * 发起时刻成对/可解析闸 APR-1137 (公出) 照旧 + 服务端算分钟落 ext.durationMinutes (无时刻不写, D38)。
 * 字段表单源 ApprovalComponentEnum.OUTING/TRIP, web 镜像钉 web/tests/approval-outing-duration.test.ts。
 */
class ApprovalOutingFormFlowTest extends AttendanceTestSupport {

    private static final String LIST_PATH = "/api/approval/customtype";
    private static final String APPLY_PATH = "/api/approval/form/apply";
    private static final String DURATION_MINUTES_SQL =
            "select ext ->> 'durationMinutes' from hros_approval_form where id = ?";

    /** 无定义无路由自选链兜底路径 (照 ApprovalFormFlowTest 公出夹具, 防兄弟类遗留定义改变链解析;
     *  出差 (11) 对照用例同需清) */
    @BeforeEach
    void clearOutingFlowDef() {
        jdbc.update("delete from hros_approval_flow_def where form_type in (10, 11)");
        jdbc.update("delete from hros_approval_route where form_type in (10, 11)");
    }

    @Test
    @DisplayName("外出字段能力表三栏: 开始/结束时间 (必填锁死) + 外出时长折算展示, 地点已移除")
    @SuppressWarnings("unchecked")
    void outingFieldsWithTimes() {
        Map<String, Object> outing = plainRows(get(LIST_PATH)).stream()
                .filter((r) -> "outing".equals(r.get("component"))).findFirst().orElseThrow();
        List<Map<String, Object>> fields = (List<Map<String, Object>>) outing.get("fields");
        assertThat(fields.stream().map((f) -> f.get("key")).toList())
                .as("三栏 = 组件字段恰三条 (时刻并入开始/结束输入, 非独立字段)")
                .containsExactly("startDate", "endDate", "duration");
        assertThat(fieldOf(fields, "startDate")).containsEntry("name", "开始时间")
                .containsEntry("requiredLocked", true);
        assertThat(fieldOf(fields, "endDate")).containsEntry("name", "结束时间")
                .containsEntry("requiredLocked", true);
        assertThat(fields).noneMatch((f) -> "place".equals(f.get("key")));
        assertThat(fieldOf(fields, "duration")).as("外出时长 = 两端时刻直差折算展示 (分钟数服务端算)")
                .containsEntry("name", "外出时长").containsEntry("renameable", false)
                .containsEntry("requiredLocked", false).containsEntry("input", false);
    }

    @Test
    @DisplayName("出差字段能力表三栏: 开始/结束时间 (必填锁死) + 外出时长 (input=false), 地点已移除")
    @SuppressWarnings("unchecked")
    void tripFieldsWithTimes() {
        Map<String, Object> trip = plainRows(get(LIST_PATH)).stream()
                .filter((r) -> "trip".equals(r.get("component"))).findFirst().orElseThrow();
        List<Map<String, Object>> fields = (List<Map<String, Object>>) trip.get("fields");
        assertThat(fields.stream().map((f) -> f.get("key")).toList())
                .containsExactly("startDate", "endDate", "duration");
        assertThat(fieldOf(fields, "startDate")).containsEntry("name", "开始时间")
                .containsEntry("requiredLocked", true);
        assertThat(fieldOf(fields, "endDate")).containsEntry("name", "结束时间")
                .containsEntry("requiredLocked", true);
        assertThat(fields).noneMatch((f) -> "place".equals(f.get("key")));
        assertThat(fieldOf(fields, "duration")).as("外出时长折算展示")
                .containsEntry("name", "外出时长").containsEntry("input", false);
    }

    @Test
    @DisplayName("公出分钟数落 ext: 14:00~17:00 → 180 (T1/T7), 14:00~14:25 → 25 (T2); duration_hours 口径不动")
    void outingDurationMinutesRecorded() {
        long approverEmp = employee(null);
        String session = account(approverEmp);
        long approverUserId = userIdOf(approverEmp);
        Map<String, Object> base = Map.of("formType", 10, "reason", "公出分钟数测试",
                "startDate", "2026-08-06", "approverUserIds", List.of(String.valueOf(approverUserId)));

        String three = postAs(session, APPLY_PATH,
                withExt(base, "{\"startTime\":\"14:00\",\"endTime\":\"17:00\"}"));
        assertOk(three);
        long threeId = Long.parseLong(dataValue(three, "form.id"));
        assertThat(jdbc.queryForObject(DURATION_MINUTES_SQL, String.class, threeId)).isEqualTo("180");
        // T7: duration_hours 列仍是「天数 × 日工时」估算 (无组默认 8h), 与本键互不干扰
        assertThat(jdbc.queryForObject("select duration_hours from hros_approval_form where id = ?",
                BigDecimal.class, threeId)).isEqualByComparingTo("8.0");

        String shortOne = postAs(session, APPLY_PATH,
                withExt(base, "{\"startTime\":\"14:00\",\"endTime\":\"14:25\"}"));
        assertOk(shortOne);
        assertThat(jdbc.queryForObject(DURATION_MINUTES_SQL, String.class,
                Long.parseLong(dataValue(shortOne, "form.id")))).isEqualTo("25");
    }

    @Test
    @DisplayName("出差分钟数落 ext: 09:00 → 次日 12:00 = 1620 (跨天直差); 无时刻不写键 (D38/T6)")
    void tripDurationMinutesRecorded() {
        long approverEmp = employee(null);
        String session = account(approverEmp);
        long approverUserId = userIdOf(approverEmp);
        Map<String, Object> trip = Map.of("formType", 11, "reason", "出差分钟数测试",
                "startDate", "2026-11-20", "endDate", "2026-11-21",
                "approverUserIds", List.of(String.valueOf(approverUserId)));

        String timed = postAs(session, APPLY_PATH,
                withExt(trip, "{\"startTime\":\"09:00\",\"endTime\":\"12:00\"}"));
        assertOk(timed);
        assertThat(jdbc.queryForObject(DURATION_MINUTES_SQL, String.class,
                Long.parseLong(dataValue(timed, "form.id")))).isEqualTo("1620");

        long untimedId = Long.parseLong(dataValue(postAs(session, APPLY_PATH, trip), "form.id"));
        assertThat(jdbc.queryForObject(DURATION_MINUTES_SQL, String.class, untimedId)).isNull();
    }

    private static Map<String, Object> fieldOf(List<Map<String, Object>> fields, String key) {
        return fields.stream().filter((f) -> key.equals(f.get("key"))).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("公出时刻闸: 填则成对 HH:mm 且结束晚于开始 (APR-1137); 单边/倒挂/非法均拒")
    void outingTimePairGate() {
        long approverEmp = employee(null);
        String session = account(approverEmp);
        long approverUserId = userIdOf(approverEmp);
        Map<String, Object> base = Map.of("formType", 10, "reason", "公出时刻闸测试",
                "startDate", "2026-08-06",
                "approverUserIds", List.of(String.valueOf(approverUserId)));

        String ok = postAs(session, APPLY_PATH, withExt(base, "{\"startTime\":\"09:00\",\"endTime\":\"17:30\"}"));
        assertThat(code(ok)).as(ok).isEqualTo("OK");
        assertThat(dataValue(ok, "form.startTime")).isEqualTo("09:00");
        assertThat(dataValue(ok, "form.endTime")).isEqualTo("17:30");

        for (String bad : List.of(
                "{\"startTime\":\"17:30\",\"endTime\":\"09:00\"}",
                "{\"startTime\":\"09:00\"}",
                "{\"endTime\":\"17:30\"}",
                "{\"startTime\":\"9点\",\"endTime\":\"17:30\"}")) {
            assertThat(code(postAs(session, APPLY_PATH, withExt(base, bad))))
                    .as(bad).isEqualTo("APR-1137");
        }
    }

    private static Map<String, Object> withExt(Map<String, Object> base, String ext) {
        Map<String, Object> body = new HashMap<>(base);
        body.put("ext", ext);
        return body;
    }

    @Test
    @DisplayName("公出时刻闸按完整日期时间比较: 跨夜 22:00→次日 02:00 / 跨日 09:00→次日 12:00 通过; 无 ext 照旧")
    void outingTimeAcrossMidnight() {
        long approverEmp = employee(null);
        String session = account(approverEmp);
        long approverUserId = userIdOf(approverEmp);
        Map<String, Object> crossNight = new HashMap<>(Map.of("formType", 10, "reason", "公出跨夜测试",
                "startDate", "2026-11-20", "endDate", "2026-11-21",
                "approverUserIds", List.of(String.valueOf(approverUserId))));

        String ok = postAs(session, APPLY_PATH, withExt(crossNight, "{\"startTime\":\"22:00\",\"endTime\":\"02:00\"}"));
        assertThat(code(ok)).as(ok).isEqualTo("OK");
        assertThat(dataValue(ok, "form.startTime")).isEqualTo("22:00");
        assertThat(dataValue(ok, "form.endTime")).isEqualTo("02:00");
        assertThat(jdbc.queryForObject(DURATION_MINUTES_SQL, String.class,
                Long.parseLong(dataValue(ok, "form.id")))).as("跨夜 22:00→次日 02:00 = 240 分钟")
                .isEqualTo("240");

        String crossDay = postAs(session, APPLY_PATH, withExt(crossNight, "{\"startTime\":\"09:00\",\"endTime\":\"12:00\"}"));
        assertThat(code(crossDay)).as(crossDay).isEqualTo("OK");
        assertThat(jdbc.queryForObject(DURATION_MINUTES_SQL, String.class,
                Long.parseLong(dataValue(crossDay, "form.id")))).isEqualTo("1620");

        Map<String, Object> singleDay = new HashMap<>(crossNight);
        singleDay.remove("endDate");
        String untimed = postAs(session, APPLY_PATH, singleDay);
        assertThat(code(untimed)).as("无 ext 公出照旧").isEqualTo("OK");
        assertThat(jdbc.queryForObject(DURATION_MINUTES_SQL, String.class,
                Long.parseLong(dataValue(untimed, "form.id")))).as("无时刻不写分钟 (D38/T6)").isNull();
    }

    @Test
    @DisplayName("出差 (11) 对照: ext 时刻倒挂不走公出时刻闸 (check 只认 10), 照旧可提交")
    void outingTimeGateDoesNotTouchBusinessTrip() {
        long approverEmp = employee(null);
        String session = account(approverEmp);
        long approverUserId = userIdOf(approverEmp);
        Map<String, Object> trip = Map.of("formType", 11, "reason", "出差时刻对照测试",
                "startDate", "2026-11-20", "endDate", "2026-11-21",
                "approverUserIds", List.of(String.valueOf(approverUserId)));

        String ok = postAs(session, APPLY_PATH, withExt(trip, "{\"startTime\":\"17:30\",\"endTime\":\"09:00\"}"));
        assertThat(code(ok)).as(ok).isEqualTo("OK");
    }
}
