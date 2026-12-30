package com.jc.oa.hros.attendance.service;

import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import java.time.YearMonth;
import java.util.Collection;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 考勤 ↔ 计薪边界守卫 (方案 v2 第一刀 D5/D7)。规则外置出写服务 (红线 I24):
 * 摘人待确认闸与删组工资单闸都经 AttendancePayrollDetachQuery 窄端口消费 payroll 口径。
 */
@Component
@RequiredArgsConstructor
public class AttendancePayrollGuardValidator {

    private final AttendancePayrollDetachQuery payrollDetachQuery;

    /** 摘人待确认闸: 当月或上月工资单缺失/未封账时点名拒, 显式确认后放行 */
    public void assertDetachSettled(Collection<Long> removals, boolean confirmed) {
        if (confirmed || removals.isEmpty()) {
            return;
        }
        List<String> names = payrollDetachQuery.unsettledEmployeeNames(removals,
                YearMonth.from(OaTime.today()));
        if (!names.isEmpty()) {
            throw AttendanceErrorCode.MEMBER_DETACH_UNSETTLED.of(
                    String.join(AttendanceConstants.NAME_SEPARATOR, names));
        }
    }

    /** 删组工资单闸: 出过工资单的考勤组只能停用 */
    public void assertNoSalaryOrders(Long attendanceGroupId) {
        if (payrollDetachQuery.hasSalaryOrders(attendanceGroupId)) {
            throw AttendanceErrorCode.GROUP_HAS_SALARY_ORDERS.of();
        }
    }
}