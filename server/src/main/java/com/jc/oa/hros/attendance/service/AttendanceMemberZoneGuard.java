package com.jc.oa.hros.attendance.service;

import java.util.Collection;

/**
 * 考勤组薪酬区混组闸端口 (V333; attendance 定义端口, payroll 薄适配实现, 保 hros 子域单向无环,
 * 照 AttendancePayrollDetachQuery 先例): 意图挂入/保留的成员集不能同时混有镇江保密区与普通部门人员。
 */
public interface AttendanceMemberZoneGuard {

    /** 成员集若混有镇江保密区与普通部门人员 → 抛 ATT-1117 拒 (传最终成员集, 空集放行) */
    void assertNotMixed(Collection<Long> employeeIds);
}