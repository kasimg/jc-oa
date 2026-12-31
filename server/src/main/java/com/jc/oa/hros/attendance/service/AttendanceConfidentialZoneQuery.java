package com.jc.oa.hros.attendance.service;

import java.util.Collection;
import java.util.Set;

/**
 * 保密区员工判定端口 (迟到累计计次刀; attendance 定义端口, payroll 薄适配实现,
 * 照 AttendanceMemberZoneGuard 先例, 保 hros 子域单向无环)。
 * 用途: 月报聚合按员工所在薪酬区选择迟到计次规则 (保密区累计 / 其余区连续)。
 */
public interface AttendanceConfidentialZoneQuery {

    /** 名单中属于镇江保密区部门子树的员工 id 集 (空集/查无 = 空集) */
    Set<Long> confidentialEmployeeIds(Collection<Long> employeeIds);
}