package com.jc.oa;

import com.jc.oa.hros.attendance.service.AttendanceLeaveAutoGrantRunner;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import java.util.ArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 配给刀⑤ 验收 · 年假自动配给 + 手动设值 (任务计划-假期配额补给-2026-11-03 §3①②);
 * V349 起取消跨年 FIFO, 年假扣减只落请假所属年度桶 (上年剩余由到期清零任务清零):
 * 档次/首配 5-3 特例/年中不配/病假折天÷30 超档/任何来源有流水即跳 (幂等);
 * 手动调整 action 3 设为指定值 (目标−现余额折发放/扣减, 零差拒 ATT-1070) 与原因必填。
 */
class AttendanceLeaveQuotaSupplyFlowTest extends AttendanceTestSupport {

    @Autowired
    private AttendanceLeaveAutoGrantRunner runner;

    private long leaderEmp;
    private String leaderSession;
    private long deptId;

    @BeforeEach
    void leaderAndDept() {
        leaderEmp = employee(null);
        leaderSession = account(leaderEmp);
        deptId = deptLedBy(leaderEmp);
    }

    private record Who(long emp, String session) {
    }

    private Who applicant(LocalDate hireDate) {
        long emp = employeeHired(fixedGroup(), hireDate);
        moveTo(emp, deptId);
        return new Who(emp, account(emp));
    }

    /** 年假流水天数合计 (按年度桶) */
    private BigDecimal annualLogDays(long empId, int statYear) {
        return jdbc.queryForObject(
                "select coalesce(sum(days), 0) from hros_leave_balance_log "
                        + "where deleted = false and employee_id = ? and leave_type = 5 and stat_year = ?",
                BigDecimal.class, empId, statYear);
    }

    /** 年假扣减流水文本 (stripTrailingZeros, 免 BigDecimal 尺度比较坑) */
    private List<String> deductTexts(long empId, int statYear) {
        return annualDeducts(empId, statYear).stream()
                .map(d -> d.stripTrailingZeros().toPlainString()).toList();
    }

    /** 年假扣减流水 (负数天数) 按年度桶 */
    private List<BigDecimal> annualDeducts(long empId, int statYear) {
        return jdbc.queryForList(
                "select days from hros_leave_balance_log where deleted = false and employee_id = ? "
                        + "and leave_type = 5 and stat_year = ? and change_type = 2 order by id",
                BigDecimal.class, empId, statYear);
    }

    private void grant(String who, int leaveType, String from, String to) {
        Map<String, Object> body = new HashMap<>();
        body.put("formType", 9);
        body.put("reason", "配给集成测试");
        body.put("leaveType", leaveType);
        body.put("startDate", from);
        body.put("endDate", to);
        body.put("approverUserIds", List.of());
        assertOk(postAs(who, "/api/approval/form/apply", body));
    }

    @Test
    @DisplayName("自动配给: 司龄档 5 天 / 上年报到首配 7-1 前 5 后 3 / 年中入职不配 / 重跑幂等")
    void autoGrantTiersAndIdempotent() {
        Who tier = applicant(LocalDate.of(2023, 6, 15));
        Who early = applicant(LocalDate.of(2025, 3, 1));
        Who late = applicant(LocalDate.of(2025, 8, 1));
        Who midYear = applicant(LocalDate.of(2026, 2, 1));
        runner.grantYear(2026);
        assertThat(annualLogDays(tier.emp(), 2026)).isEqualByComparingTo("5");
        assertThat(annualLogDays(early.emp(), 2026)).isEqualByComparingTo("5");
        assertThat(annualLogDays(late.emp(), 2026)).isEqualByComparingTo("3");
        assertThat(annualLogDays(midYear.emp(), 2026)).isEqualByComparingTo("0");
        int rowsBefore = countAnnualLogs(tier.emp());
        runner.grantYear(2026);
        assertThat(countAnnualLogs(tier.emp())).isEqualTo(rowsBefore);
    }

    @Test
    @DisplayName("自动配给: 上年病假折天 ÷30 超档 → 0 天; 贴线不超 → 正常配")
    void autoGrantSickBar() {
        Who over = applicant(LocalDate.of(2022, 1, 10));
        Who under = applicant(LocalDate.of(2022, 2, 10));
        jdbc.update("insert into hros_att_monthly (employee_id, stat_year, stat_month, sick_leave_days) "
                + "values (?, 2025, 1, 32.5), (?, 2025, 2, 32.5)", over.emp(), over.emp());
        jdbc.update("insert into hros_att_monthly (employee_id, stat_year, stat_month, sick_leave_days) "
                + "values (?, 2025, 1, 30), (?, 2025, 2, 30)", under.emp(), under.emp());
        runner.grantYear(2026);
        assertThat(annualLogDays(over.emp(), 2026)).isEqualByComparingTo("0");
        assertThat(annualLogDays(under.emp(), 2026)).isEqualByComparingTo("5");
    }

    @Test
    @DisplayName("年假不跨年补休: 扣减只落请假所属年度桶 (V349 取消跨年 FIFO)")
    void annualDeductsOwnYearBucketOnly() {
        Who who = applicant(LocalDate.of(2024, 3, 1));
        runner.grantYear(2025);
        runner.grantYear(2026);
        grant(who.session(), 5, "2025-12-24", "2025-12-25");
        approve(leaderSession, latestFormId(who.emp()));
        grant(who.session(), 5, "2026-01-06", "2026-01-09");
        approve(leaderSession, latestFormId(who.emp()));
        for (String officer : topOfficerSessions()) {
            approve(officer, latestFormId(who.emp()));
        }
        assertThat(deductTexts(who.emp(), 2025)).containsExactly("-2");
        assertThat(deductTexts(who.emp(), 2026)).containsExactly("-4");
        assertThat(annualLogDays(who.emp(), 2025)).isEqualByComparingTo("3");
        assertThat(annualLogDays(who.emp(), 2026)).isEqualByComparingTo("1");
    }

    @Test
    @DisplayName("手动调整: 原因必填 / 设值折发放与扣减 / 零差拒 ATT-1070")
    void manualSetValueAndRemarkRequired() {
        Who who = applicant(LocalDate.of(2024, 5, 1));
        String noRemark = post("/api/attendance/leave-balance/adjust", Map.of("employeeId",
                String.valueOf(who.emp()), "leaveType", 5, "statYear", 2026, "action", 1,
                "days", 5, "remark", ""));
        assertThat(code(noRemark)).isNotEqualTo("OK");
        assertOk(adjust(who.emp(), 3, 5));
        assertThat(annualLogDays(who.emp(), 2026)).isEqualByComparingTo("5");
        assertThat(code(adjust(who.emp(), 3, 5))).isEqualTo("ATT-1070");
        assertOk(adjust(who.emp(), 3, 2));
        assertThat(deductTexts(who.emp(), 2026)).containsExactly("-3");
        assertThat(annualLogDays(who.emp(), 2026)).isEqualByComparingTo("2");
    }

    @Test
    @DisplayName("F-D8/F-D9: 授予 save/delete 落覆写留痕流水 (days 恒 0 不参与派生); 调整附件在读口回显")
    void saveDeleteMarkLogsAndAttachmentEcho() {
        Who who = applicant(LocalDate.of(2024, 5, 1));
        assertOk(post("/api/attendance/leave-balance/save", Map.of("employeeId",
                String.valueOf(who.emp()), "leaveType", 5, "year", "2026", "grantedDays", 5,
                "remark", "首配")));
        assertThat(markRemarks(who.emp())).hasSize(1);
        assertThat(annualLogDays(who.emp(), 2026)).isEqualByComparingTo("0");
        String balanceId = balanceRowId(who.emp());
        assertOk(post("/api/attendance/leave-balance/save", Map.of("id", balanceId, "employeeId",
                String.valueOf(who.emp()), "leaveType", 5, "year", "2026", "grantedDays", 8)));
        assertThat(markRemarks(who.emp())).hasSize(2);
        assertThat(markRemarks(who.emp()).get(1)).contains("5→8");
        assertOk(post("/api/attendance/leave-balance/delete", Map.of("id", balanceId)));
        assertThat(markRemarks(who.emp())).hasSize(3);
        assertThat(annualLogDays(who.emp(), 2026)).isEqualByComparingTo("0");
        assertOk(post("/api/attendance/leave-balance/adjust", Map.of("employeeId",
                String.valueOf(who.emp()), "leaveType", 5, "statYear", 2026, "action", 1,
                "days", 2, "remark", "附件回显例", "attachments",
                List.of(Map.of("id", "att-1", "name", "佐证.pdf", "path", "uploads/att-loop/a1.pdf")))));
        Map<String, Object> latest = latestLogOf(who.emp());
        assertThat(textOf(latest.get("remark"))).contains("附件回显例");
        assertThat(latest.get("attachments")).as("F-D9 附件回显").isNotNull();
        assertThat(((List<?>) latest.get("attachments")).isEmpty()).isFalse();
    }

    /** 覆写留痕流水 (change_type 8) 备注列表, id 升序 */
    private List<String> markRemarks(long empId) {
        return jdbc.queryForList("select remark from hros_leave_balance_log "
                + "where deleted = false and employee_id = ? and leave_type = 5 and stat_year = 2026 "
                + "and change_type = 8 order by id", String.class, empId);
    }

    private String balanceRowId(long empId) {
        return jdbc.queryForObject("select id from hros_leave_balance "
                + "where deleted = false and employee_id = ? and leave_type = 5 and stat_year = 2026",
                String.class, empId);
    }

    /** 读口最新一条流水 (id 倒序首行) */
    private Map<String, Object> latestLogOf(long empId) {
        List<Map<String, Object>> rs = rows(get("/api/attendance/leave-balance-logs?employeeId=" + empId));
        return rs.isEmpty() ? Map.of() : rs.get(0);
    }

    private static String textOf(Object v) {
        return v == null ? "" : String.valueOf(v);
    }

    /** 总经办复审会话组 (V210 种子 defaultNodes members = seed_apr01~03; sequence 物化依次批) */
    private List<String> topOfficerSessions() {
        List<String> sessions = new ArrayList<>();
        for (String name : List.of("seed_apr01", "seed_apr02", "seed_apr03")) {
            var login = rest.postForEntity("/api/auth/login",
                    Map.of("username", name, "password", "Approve2026"), String.class);
            assertThat(login.getBody()).contains("\"code\":\"OK\"");
            sessions.add(login.getHeaders().getFirst("Set-Cookie"));
        }
        return sessions;
    }

    private String adjust(long empId, int action, int days) {
        return post("/api/attendance/leave-balance/adjust", Map.of("employeeId", String.valueOf(empId),
                "leaveType", 5, "statYear", 2026, "action", action, "days", days, "remark", "配给测试调整"));
    }

    private int countAnnualLogs(long empId) {
        return jdbc.queryForObject("select count(*) from hros_leave_balance_log "
                + "where deleted = false and employee_id = ? and leave_type = 5 and stat_year = 2026",
                Integer.class, empId);
    }

    private long latestFormId(long empId) {
        Long sysUser = jdbc.queryForObject(
                "select sys_user_id from hros_employee where id = ?", Long.class, empId);
        return jdbc.queryForObject("select id from hros_approval_form where applicant_user_id = ? "
                + "and deleted = false order by id desc limit 1", Long.class, sysUser);
    }
}
