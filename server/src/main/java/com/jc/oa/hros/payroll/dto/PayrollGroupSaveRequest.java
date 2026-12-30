package com.jc.oa.hros.payroll.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * POST /api/payroll/group/save 请求体 (考勤组薪资配置新增/编辑, V291 合组刀 D1/D2)。
 * 按 attendanceGroupId upsert: 该考勤组还没有配置则新增, 已有则编辑 (无改绑);
 * 考勤组须未删存在 (SAL-1026); payDay/周期起止 1~31 (SAL-1023);
 * templateId 须为未删模板 (SAL-1022); 组名/启用位取绑定考勤组, 请求不再携带。
 */
public record PayrollGroupSaveRequest(
        @NotBlank(message = "考勤组 id 为必填") @Size(max = 20, message = "考勤组 id 过长") String attendanceGroupId,
        @NotNull(message = "发薪日为必填") Integer payDay,
        Integer periodStartDay,
        Integer periodEndDay,
        @NotBlank(message = "适用模板为必填") @Size(max = 20, message = "模板 id 过长") String templateId,
        String customDays,
        Integer formalAdjustMode) {
}
