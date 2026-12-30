package com.jc.oa.baseoperating.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

/**
 * 仅备案直录留痕修改请求（需付款审批单严禁走此接口，整单审批字段冻结）。
 */
public record BaseExpenseFilingUpdateRequest(
        @NotNull(message = "请选择支出记录") Long id,
        @NotNull(message = "请选择支出分类") Long categoryId,
        @NotNull(message = "请填写支出金额") BigDecimal amount,
        @NotBlank(message = "请填写发生日期") String occurredOn,
        String attributionMonth,
        @NotBlank(message = "请填写支出事由")
        @Size(max = 500, message = "事由至多 500 字")
        String reason,
        @Size(max = 255, message = "修改原因至多 255 字")
        String editReason,
        List<BaseExpenseAttachmentInput> attachments) {
}
