package com.jc.oa.hros.attendance.dto;

import com.jc.oa.hros.attendance.dto.AttendanceBalanceAdjustRequest.BalanceAttachment;
import java.math.BigDecimal;
import java.util.List;

/**
 * 余额变动流水行视图 (V146; days 带符号, changeType 1发放/2扣减/3调整/4清零/5加班转入/6销假回滚/7封账清零/8授予覆写)。
 * V201 minutes: 调休假分钟账 (带符号; 天制假种恒 0)。
 * F-D9 (2026-11-05): 回显 attachments 佐证 (手动调整附件留痕落库后此前只进不出)。
 */
public record AttendanceLeaveBalanceLogView(
        Long id,
        Long employeeId,
        String employeeName,
        Integer leaveType,
        String leaveTypeText,
        Integer statYear,
        Integer changeType,
        String changeTypeText,
        BigDecimal days,
        BigDecimal balanceAfter,
        Long sourceFormId,
        String remark,
        String createdAt,
        Integer minutes,
        List<BalanceAttachment> attachments) {
}
