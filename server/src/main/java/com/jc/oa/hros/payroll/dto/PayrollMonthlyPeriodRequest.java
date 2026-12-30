package com.jc.oa.hros.payroll.dto;

import com.jc.oa.hros.payroll.PayrollConstants;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 组×年月批操作请求体 (calculate / confirm 两写端点共用, 第二刀; cancel-confirm 另有
 * {@link PayrollMonthlyCancelRequest} 带理由/勾选契约)。
 * 批语义 = 该组该月全部未删计薪单整批流转 (对齐原站 month/calculate_all 整表口径〔bundle
 * creating 页〕); 计算路径空批不拒 (D19), confirm 无单 SAL-1049, 锁定态拒 SAL-1043, 非法迁移 SAL-1051。
 */
public record PayrollMonthlyPeriodRequest(
        @NotBlank(message = "薪资组 id 为必填") @Size(max = 20, message = "薪资组 id 过长") String groupId,
        @NotNull(message = "计薪年为必填") @Min(value = PayrollConstants.STAT_YEAR_MIN, message = "计薪年不合法")
        @Max(value = PayrollConstants.STAT_YEAR_MAX, message = "计薪年不合法") Integer year,
        @NotNull(message = "计薪月为必填") @Min(value = 1, message = "计薪月不合法")
        @Max(value = 12, message = "计薪月不合法") Integer month) {
}
