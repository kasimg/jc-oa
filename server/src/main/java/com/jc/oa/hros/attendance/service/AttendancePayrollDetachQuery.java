package com.jc.oa.hros.attendance.service;

import java.time.YearMonth;
import java.util.Collection;
import java.util.List;

/**
 * 考勤 → 计薪窄咨询端口 (方案 v2 第一刀 D5/D7; 反向形态照 AttendancePunchIntervalQuery:
 * attendance 定义端口, payroll 薄适配实现, 保 hros 子域单向无环)。
 * 用途: ① 摘人待确认闸「当月或上月工资单缺失/未封账」点名; ② 考勤组删除闸「出过工资单不可删」。
 */
public interface AttendancePayrollDetachQuery {

    /** 名单中「当月或上月工资单缺失或未封账」的员工姓名 (空 = 全部可摘) */
    List<String> unsettledEmployeeNames(Collection<Long> employeeIds, YearMonth month);

    /** 该考勤组是否出过工资单 (任一 hros_sal_monthly 行) */
    boolean hasSalaryOrders(Long attendanceGroupId);

    /** 考勤组当月计薪是否已封账 (批内计薪单全部已确认锁定且非空; 第二刀解封前置) */
    boolean payrollSealed(Long attendanceGroupId, int statYear, int statMonth);

    /** 考勤组删除后同事务软删其薪资配置行 (无配置/无工资单闸已先拦, 无历史丢失) */
    void releaseSalaryConfig(Long attendanceGroupId);
}