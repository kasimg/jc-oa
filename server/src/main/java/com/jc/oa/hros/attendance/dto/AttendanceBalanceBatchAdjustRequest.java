package com.jc.oa.hros.attendance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

/**
 * POST /api/attendance/leave-balance/adjust-batch 请求体 (2026-12-25 多选员工批量手动调整)。
 * 同假种/年度/动作/天数/备注/附件一次应用于多名员工; 语义同单笔 adjust:
 * action 1发放/2扣减/3设为指定值/4清零; 任一员工失败 (如扣减超余 ATT-1071) 整批回滚 (同一事务)。
 */
public record AttendanceBalanceBatchAdjustRequest(
        @NotEmpty(message = "员工列表为必填") @Size(max = 500, message = "员工列表至多 500 人")
        List<String> employeeIds,
        @NotNull(message = "假期类型为必填") Integer leaveType,
        @NotNull(message = "年度为必填") Integer statYear,
        @NotNull(message = "动作为必填") Integer action,
        BigDecimal days,
        @NotBlank(message = "调整原因为必填") @Size(max = 200, message = "备注过长")
        String remark,
        @Size(max = 10, message = "附件最多 10 个")
        List<AttendanceBalanceAdjustRequest.BalanceAttachment> attachments) {
}