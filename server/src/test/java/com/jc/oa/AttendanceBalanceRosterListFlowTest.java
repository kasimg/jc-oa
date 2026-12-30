package com.jc.oa;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 余额全员出列刀 (2026-11-05): 余额读口行集 = 在职员工 × 额度假种名册骨架 (无账本行全 0)
 * ∪ 账本/流水记录行, 离职员工不出行; 骨架行可直接分配建账 (Q4 口径「分配额度」)。
 */
class AttendanceBalanceRosterListFlowTest extends AttendanceTestSupport {

    @Autowired
    private JdbcTemplate jdbc;

    /** BigDecimal 字段经 Jackson 序列化为字符串, 行内取数走字符串折 BigDecimal */
    private static BigDecimal dec(Map<String, Object> row, String key) {
        return new BigDecimal(String.valueOf(row.get(key)));
    }

    @Test
    @DisplayName("在职员工无账本 → 名册骨架出行 (年假/调休全 0, 无 id); 骨架行分配后账本行覆盖")
    void rosterSkeletonListsEveryOnDutyEmployee() {
        long emp = employee(null);
        List<Map<String, Object>> rows = rows(get(
                "/api/attendance/leave-balances?year=2026&employeeId=" + emp));
        assertThat(rows).hasSize(2);
        assertThat(rows.stream().map(r -> ((Number) r.get("leaveType")).intValue()))
                .containsExactly(5, 6);
        rows.forEach(r -> {
            assertThat(r.get("id")).isNull();
            assertThat(dec(r, "grantedDays")).isEqualByComparingTo(BigDecimal.ZERO);
            assertThat(dec(r, "usedDays")).isEqualByComparingTo(BigDecimal.ZERO);
            assertThat(dec(r, "remainingDays")).isEqualByComparingTo(BigDecimal.ZERO);
        });
        // 骨架行直接分配 (无账本行的「分配」按钮路径) → 账本行落地覆盖 (id 非空, 剩余=2)
        assertOk(post("/api/attendance/leave-balance/adjust", Map.of("employeeId",
                String.valueOf(emp), "leaveType", 5, "statYear", "2026", "action", 1,
                "days", 2, "remark", "名册骨架分配")));
        List<Map<String, Object>> after = rows(get(
                "/api/attendance/leave-balances?year=2026&employeeId=" + emp));
        Map<String, Object> annual = after.stream()
                .filter(r -> ((Number) r.get("leaveType")).intValue() == 5).findFirst().orElseThrow();
        assertThat(annual.get("id")).isNotNull();
        assertThat(dec(annual, "remainingDays")).isEqualByComparingTo(BigDecimal.valueOf(2));
    }

    @Test
    @DisplayName("非年假额度种仅被方案分配员工出行: 未选择员工不铺零骨架; 编辑额度覆盖方案发放流水")
    void nonAnnualQuotaTypeOnlyShowsAssignedEmployees() {
        boolean original = Boolean.TRUE.equals(jdbc.queryForObject(
                "select has_balance from hros_leave_type where code = 3 and deleted = false", Boolean.class));
        jdbc.update("update hros_leave_type set has_balance = true where code = 3 and deleted = false");
        try {
            long e1 = employee(null);
            long e2 = employee(null);
            String id = saveRosterScheme(e1);
            Map<String, Object> hit = balanceRow(e1, 3);
            assertThat(dec(hit, "remainingDays")).isEqualByComparingTo("2");
            assertThat(hit.get("id")).isNotNull();
            assertOk(post("/api/attendance/leave-balance/save", Map.of("id", String.valueOf(hit.get("id")),
                    "employeeId", String.valueOf(e1), "leaveType", 3, "year", "2026", "grantedDays", 1)));
            Map<String, Object> changed = balanceRow(e1, 3);
            assertThat(dec(changed, "grantedDays")).isEqualByComparingTo("1");
            assertThat(dec(changed, "usedDays")).isEqualByComparingTo("0");
            assertThat(dec(changed, "remainingDays")).isEqualByComparingTo("1");
            assertThat(rows(get("/api/attendance/leave-balances?year=2026&employeeId=" + e2))
                    .stream().map(row -> num(row, "leaveType")).toList()).doesNotContain(3);
            assertOk(post("/api/attendance/leave-schema/delete", Map.of("id", id)));
        } finally {
            jdbc.update("update hros_leave_type set has_balance = ? where code = 3 and deleted = false",
                    original);
        }
    }

    private String saveRosterScheme(long employeeId) {
        String resp = post("/api/attendance/leave-schema/save", Map.ofEntries(
                Map.entry("leaveType", 3),
                Map.entry("name", uniq("ATT-ROSTER-SCHEMA")),
                Map.entry("expiryMode", 3),
                Map.entry("autoGrant", false),
                Map.entry("seniorityTiers", "[]"),
                Map.entry("employeeIds", List.of(String.valueOf(employeeId))),
                Map.entry("startDate", "2026-01-01"),
                Map.entry("endDate", "2099-12-31"),
                Map.entry("yearDays", "[{\"year\":2026,\"days\":2}]"),
                Map.entry("priority", 100),
                Map.entry("enabled", true)));
        assertOk(resp);
        return dataValue(resp, "id");
    }

    private Map<String, Object> balanceRow(long employeeId, int leaveType) {
        return rows(get("/api/attendance/leave-balances?year=2026&employeeId=" + employeeId)).stream()
                .filter(row -> num(row, "leaveType") == leaveType).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("离职员工不出行 (work_status=4 连骨架行也不出)")
    void departedEmployeeHasNoRows() {
        long emp = employee(null);
        jdbc.update("update hros_employee set work_status = 4 where id = ?", emp);
        List<Map<String, Object>> rows = rows(get(
                "/api/attendance/leave-balances?year=2026&employeeId=" + emp));
        assertThat(rows).isEmpty();
    }

    @Test
    @DisplayName("employeeIds 逗号多值 (2026-11-07 人员入口统一刀): 多人同行集出列, 非法段跳过, 单值并入同圈")
    void multiEmployeeIdsFilter() {
        long e1 = employee(null);
        long e2 = employee(null);
        List<Map<String, Object>> multi = rows(get(
                "/api/attendance/leave-balances?year=2026&employeeIds=" + e1 + "," + e2 + ",abc"));
        assertThat(multi.stream().map(r -> String.valueOf(r.get("employeeId"))).distinct())
                .containsExactlyInAnyOrder(String.valueOf(e1), String.valueOf(e2));
        // 单值 employeeId 与多值 employeeIds 并入同一圈定 (都传 = 并集)
        List<Map<String, Object>> mixed = rows(get(
                "/api/attendance/leave-balances?year=2026&employeeId=" + e1 + "&employeeIds=" + e2));
        assertThat(mixed.stream().map(r -> String.valueOf(r.get("employeeId"))).distinct())
                .containsExactlyInAnyOrder(String.valueOf(e1), String.valueOf(e2));
    }
}
