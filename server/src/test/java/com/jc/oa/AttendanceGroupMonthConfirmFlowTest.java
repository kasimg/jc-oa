package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * V292 整组封账盲审修复补强 (D28/D15): 管理端代确认前置兜底重算 (确认人 = 操作人) +
 * 组批量重算已确认预检 (未带 acknowledgeConfirmed 拒 ATT-1115)。夹具同族 AttendanceTestSupport;
 * 独立成类因 AttendanceGroupMonthFlowTest 已抵 Checkstyle 300 行线。
 */
class AttendanceGroupMonthConfirmFlowTest extends AttendanceTestSupport {

    @Test
    @DisplayName("GB11 代确认 (D28): 改日结不重算即代确认 → 月报数字兜底刷新, confirmedBy=操作人")
    void managerConfirmRecalculatesFirst() {
        long groupId = fixedGroup();
        long empId = employeeNamed(groupId, "代确认甲");
        day(empId, "2026-08-03", "09:00", "18:00");
        assertOk(recalcGroup(groupId, 2026, 8));
        day(empId, "2026-08-04", "09:30", "18:00");
        assertOk(recalc(empId, "2026-08-04", "2026-08-04"));
        assertThat(num(monthly(empId, 2026, 8), "lateCount")).as("日结已变, 月报未重算").isZero();
        assertOk(post("/api/attendance/monthly/confirm", ymOf(empId, 2026, 8)));
        Map<String, Object> after = monthly(empId, 2026, 8);
        assertThat(num(after, "lateCount")).as("代确认前置兜底重算").isEqualTo(1);
        assertThat(num(after, "confirmStatus")).isEqualTo(1);
        long operator = jdbc.queryForObject("select id from sys_user where username = ?",
                Long.class, SMOKE_USER);
        assertThat(jdbc.queryForObject("select confirmed_by from hros_att_monthly where employee_id = ? "
                + "and stat_year = 2026 and stat_month = 8 and deleted = false", Long.class, empId))
                .as("代确认人 = 操作人").isEqualTo(operator);
    }

    @Test
    @DisplayName("GB12 组重算已确认预检 (D15): 默认拒 ATT-1115 点名; acknowledgeConfirmed=true 放行回未确认")
    void groupRecalcConfirmedNeedsAcknowledge() {
        long groupId = fixedGroup();
        long empId = employeeNamed(groupId, "批量确认甲");
        assertOk(recalcGroup(groupId, 2026, 8));
        assertOk(post("/api/attendance/monthly/confirm", ymOf(empId, 2026, 8)));
        String rejected = recalcGroup(groupId, 2026, 8);
        assertThat(code(rejected)).isEqualTo("ATT-1115");
        assertThat(JsonPath.<String>read(rejected, "$.message")).contains("批量确认甲")
                .contains("有已确认人员，重算将退回未确认，请确认");
        assertOk(post("/api/attendance/monthly/recalc-group", Map.of("groupId",
                String.valueOf(groupId), "year", "2026", "month", "8", "acknowledgeConfirmed", true)));
        assertThat(num(monthly(empId, 2026, 8), "confirmStatus")).isZero();
    }
}