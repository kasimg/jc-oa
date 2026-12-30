package com.jc.oa;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 补卡时限与当月限制 (V304, 2026-12-15 补卡时限刀): 全局默认 7 天窗口 (组 NULL 跟全局,
 * 组值优先) + 仅限当月开关 (APR-1151, 闸序窗口后月限前)。配置经 jdbc 翻转, 每例后复位种子值。
 * 拨钟钉 2026-12-15/12-03 (晚于存量拨钟 ≤11-15; 本类只发审批单不落 checkin 记录, 无 CROWD 污染)。
 * 用例日期均工作日 (固定班周一至五): 12-07 一 / 12-08 二 / 12-10 四 / 12-11 五 / 12-03 四 / 11-30 一 / 12-01 二。
 */
class PatchCardTimeLimitFlowTest extends AttendanceTestSupport {

    private static final String DAYS_KEY = "attendance.patch_card_days";
    private static final String MONTH_KEY = "attendance.patch_card_current_month_only";

    private record Who(long emp, String session) {
    }

    private long approverUserId;
    private String seedAprSession;

    @BeforeEach
    void approver() {
        long approverEmp = employee(null);
        account(approverEmp);
        approverUserId = userIdOf(approverEmp);
        seedAprSession = loginSession("seed_apr01", "Approve2026");
    }

    @AfterEach
    void restoreConfig() {
        jdbc.update("update sys_config set config_value = '7' where config_key = ?", DAYS_KEY);
        jdbc.update("update sys_config set config_value = 'true' where config_key = ?", MONTH_KEY);
    }

    private Who applicant(Long groupId) {
        long emp = employee(groupId);
        return new Who(emp, account(emp));
    }

    /** 补卡单 (workDate=punchedAt 同日 18:00 下班卡, 服务端就近推导覆写 punchType) */
    private static Map<String, Object> patchCard(String date) {
        Map<String, Object> body = new HashMap<>();
        body.put("formType", 13);
        body.put("startDate", date);
        body.put("endDate", date);
        body.put("ext", "{\"workDate\":\"" + date + "\",\"stageNo\":1,\"punchedAt\":\"" + date + " 18:00:00\"}");
        return body;
    }

    private String rawApply(Who who, String date) {
        Map<String, Object> body = new HashMap<>(patchCard(date));
        body.put("reason", "补卡时限集成测试");
        body.put("approverUserIds", List.of(String.valueOf(approverUserId)));
        return postAs(who.session(), "/api/approval/form/apply", body);
    }

    /** 带可补天数的考勤组 (null = 不带该键 → 落 NULL 跟全局) */
    private long groupWithDays(Integer days) {
        Map<String, Object> body = new HashMap<>(Map.of("name", uniq("ATT-GROUP"),
                "shiftId", String.valueOf(stdShift()), "attendanceType", 1,
                "workdays", MON_TO_FRI, "enabled", true));
        if (days != null) {
            body.put("patchCardDays", days);
        }
        String resp = post("/api/attendance/group/save", body);
        assertOk(resp);
        return idIn(resp);
    }

    @Test
    @DisplayName("PT01 全局默认 7: 组 NULL 跟全局, today−8 拒 APR-1131 文案含 7, today−7 过 (窗口 [today−7, today])")
    void globalDefaultSevenDays() {
        pin("2026-12-15 12:00:00");
        Who a = applicant(fixedGroup());
        String rejected = rawApply(a, "2026-12-07");
        assertThat(code(rejected)).as(rejected).isEqualTo("APR-1131");
        assertThat(rejected).contains("最近 7 天");
        assertOk(rawApply(a, "2026-12-08"));
    }

    @Test
    @DisplayName("PT02 组值优先: 组配 4 天则 today−5 拒 APR-1131 文案含 4, today−4 过")
    void groupOverrideWins() {
        pin("2026-12-15 12:00:00");
        Who a = applicant(groupWithDays(4));
        String rejected = rawApply(a, "2026-12-10");
        assertThat(code(rejected)).as(rejected).isEqualTo("APR-1131");
        assertThat(rejected).contains("最近 4 天");
        assertOk(rawApply(a, "2026-12-11"));
    }

    @Test
    @DisplayName("PT03 仅限当月: 窗口内的上月卡拒 APR-1151, 当月过; 窗外兼跨月先拒窗口 1131 (闸序)")
    void crossMonthBlocked() {
        pin("2026-12-03 12:00:00");
        Who a = applicant(fixedGroup());
        // 11-30 = today−3 在 7 天窗口内, 但跨月 → 1151
        assertThat(code(rawApply(a, "2026-11-30"))).isEqualTo("APR-1151");
        assertOk(rawApply(a, "2026-12-01"));
        // 11-20 窗外兼跨月 → 窗口闸在前 (保 e2e B4 码位口径)
        assertThat(code(rawApply(a, "2026-11-20"))).isEqualTo("APR-1131");
    }

    @Test
    @DisplayName("PT04 开关关: 窗口内的上月卡放行 (月限计数语义不变)")
    void crossMonthOffAllows() {
        pin("2026-12-03 12:00:00");
        jdbc.update("update sys_config set config_value = 'false' where config_key = ?", MONTH_KEY);
        Who a = applicant(fixedGroup());
        assertOk(rawApply(a, "2026-11-30"));
    }

    @Test
    @DisplayName("PT05 保存端点: 负天数拒 SYS-0064, 合法值落库回显; 开关布尔落库 (每例后复位)")
    void saveEndpointsValidateAndPersist() {
        assertThat(code(post("/api/system/patchCardDaysSave", Map.of("days", -1)))).isEqualTo("SYS-0064");
        assertOk(post("/api/system/patchCardDaysSave", Map.of("days", 10)));
        assertThat(configValue(DAYS_KEY)).isEqualTo("10");
        assertOk(post("/api/system/patchCardDaysSave", Map.of("days", 0)));
        assertThat(configValue(DAYS_KEY)).isEqualTo("0");
        assertOk(post("/api/system/patchCardCurrentMonthSave", Map.of("required", false)));
        assertThat(configValue(MONTH_KEY)).isEqualTo("false");
        assertOk(post("/api/system/patchCardCurrentMonthSave", Map.of("required", true)));
        assertThat(configValue(MONTH_KEY)).isEqualTo("true");
    }

    private String configValue(String key) {
        return jdbc.queryForObject("select config_value from sys_config where config_key = ?",
                String.class, key);
    }
}