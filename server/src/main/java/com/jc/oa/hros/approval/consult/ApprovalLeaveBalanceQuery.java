package com.jc.oa.hros.approval.consult;

import java.math.BigDecimal;

/**
 * 考勤余额端口 (数据域清欠期② K 型搬家 2026-11-07): 调休余额分钟 (最近一笔清零后 Σminutes)
 * 与天制额度余额 (授予 + 最近清零后 Σdays) 是考勤域余额账本口径 (与考勤域回写扣减/调整同源),
 * 单源在 attendance 域, 本域经端口消费 —— 消费域定义接口 + Spring 注入反转, 照
 * {@link ApprovalLeaveDurationQuery} 手法 (approval 不 import attendance 类, 域间无环)。
 */
public interface ApprovalLeaveBalanceQuery {

    /**
     * 调休余额分钟 (V201 分钟账: 最近一笔清零 (4/7) 之后的流水 Σminutes;
     * sys_user 经员工桥接)。与 attendance 域 AttendanceLeaveBalanceAdjustWriteService
     * .remainingMinutes 同口径 (那边 Java 派生)。
     */
    long compensatoryMinutesOf(Long sysUserId, int statYear);

    /**
     * 天制额度余额 (年假等: 授予 granted_days_new 优先兜 granted_days + 最近一笔清零后 Σdays;
     * 无额度行无流水 = 0)。与 attendance 域 balanceAfter 同口径。
     */
    BigDecimal balanceDaysOf(Long sysUserId, int leaveType, int statYear);
}
