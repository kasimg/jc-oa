package com.jc.oa.baseoperating.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * 单基地支出台账行视图（含付款进度与 AP 待办状态投影）。
 */
public record BaseExpenseRowView(
        Long id,
        String code,
        Long baseId,
        String baseName,
        Long categoryId,
        String categoryName,
        Boolean needPayment,
        String modeText,
        BigDecimal amount,
        String occurredOn,
        String attributionMonth,
        String reason,
        List<BaseExpenseAttachmentInput> attachments,
        Long approvalFormId,
        String payerEntity,
        String payeeName,
        String payeeBank,
        String payeeAccount,
        String expectedPayDate,
        String applicantName,
        String approvedAt,
        String operatorName,
        String recordedAt,
        Boolean voided,
        String voidReason,
        String voidedByName,
        String voidedAt,
        Boolean followUpStopped,
        String followUpNote,
        String followUpAt,
        BigDecimal netPaid,
        BigDecimal diffAmount,
        Integer paymentCount,
        String paymentStatus,
        Boolean inTodo) {
}
