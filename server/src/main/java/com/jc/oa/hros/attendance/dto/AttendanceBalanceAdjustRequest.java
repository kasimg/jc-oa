package com.jc.oa.hros.attendance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.math.BigDecimal;

/**
 * POST /api/attendance/leave-balance/adjust 请求体 (手动调整动作合一, V146; 配给刀②扩)。
 * action 1发放/2扣减/3设为指定值 (days=目标值, delta 折发放/扣减)/4清零; days 扣减为负
 * (闸 ATT-1070/1071); 调整后写流水 (BALANCE_GRANT/DEDUCT/CLEAR), granted_days_new 同步。
 * 配给刀②: 原因 (remark) 必填, attachments 佐证附件 (社保权益单等, [{id,name,path}]) 落流水留痕。
 */
public record AttendanceBalanceAdjustRequest(
        @NotBlank(message = "员工为必填") @Size(max = 20, message = "员工 id 过长")
        String employeeId,
        @NotNull(message = "假期类型为必填") Integer leaveType,
        @NotNull(message = "年度为必填") Integer statYear,
        @NotNull(message = "动作为必填") Integer action,
        BigDecimal days,
        @NotBlank(message = "调整原因为必填") @Size(max = 200, message = "备注过长")
        String remark,
        @Size(max = 10, message = "附件最多 10 个")
        List<BalanceAttachment> attachments) {

    /** 调整佐证附件引用 (id/path 落 FileStore 快照, name 展示用) */
    public record BalanceAttachment(
            String id,
            String name,
            String path) {
    }
}
