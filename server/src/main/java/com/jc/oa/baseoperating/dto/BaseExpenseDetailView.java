package com.jc.oa.baseoperating.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * 单基地支出详情视图（含留痕、收付流水明细及复制原单重提所需的全部审批快照字段）。
 */
public record BaseExpenseDetailView(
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
        Boolean inTodo,
        Boolean frozen,
        List<BaseExpensePaymentView> payments,
        List<BaseExpenseLogView> logs) {
}
