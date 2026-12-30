package com.jc.oa.baseoperating.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

/**
 * 仅备案直录新增请求（权限 baseoperating.expense；归属月留空默认取发生月）。
 */
public record BaseExpenseFilingCreateRequest(
        @NotNull(message = "请选择基地") Long baseId,
        @NotNull(message = "请选择支出分类") Long categoryId,
        @NotNull(message = "请填写支出金额") BigDecimal amount,
        @NotBlank(message = "请填写发生日期") String occurredOn,
        String attributionMonth,
        @NotBlank(message = "请填写支出事由")
        @Size(max = 500, message = "事由至多 500 字")
        String reason,
        List<BaseExpenseAttachmentInput> attachments) {
}
