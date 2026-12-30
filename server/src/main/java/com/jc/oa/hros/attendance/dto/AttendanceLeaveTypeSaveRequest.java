package com.jc.oa.hros.attendance.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * POST /api/attendance/leave-type/save 请求体 (假种字典 upsert, V146)。
 * 码位 1~14 固定 (对齐原站); 只调词面/带薪/余额/单位/排序/默认/启用/最小申请单位 (V200 minMinutes:
 * 0~1440 分钟, 空 = 保持默认 30; 下限兼步长, 发起请假按此校验); V208 ext 规则参数 JSON 串 (空 = 保持原值)。
 */
public record AttendanceLeaveTypeSaveRequest(
        @NotNull(message = "假种码为必填") Integer code,
        @NotBlank(message = "假种名为必填") @Size(max = 50, message = "假种名过长")
        String name,
        Boolean hasSalary,
        Boolean hasBalance,
        Integer unit,
        @Size(max = 20, message = "颜色值过长") String color,
        Integer sortOrder,
        Boolean isDefault,
        Boolean enabled,
        @Min(value = 0, message = "最小申请单位须为 0~1440 分钟")
        @Max(value = 1440, message = "最小申请单位须为 0~1440 分钟")
        Integer minMinutes,
        @Size(max = 2000, message = "规则参数过长") String ext) {
}
