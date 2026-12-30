package com.jc.oa.baseoperating.mapping;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.dto.BaseExpenseRowView;
import com.jc.oa.baseoperating.dto.BaseOperatingAdjustmentView;
import com.jc.oa.baseoperating.dto.BaseOperatingLedgerRecordView;
import com.jc.oa.baseoperating.dto.BaseOperatingLedgerSummaryView;
import com.jc.oa.baseoperating.entity.BaseInternalSettlementEntity;
import com.jc.oa.baseoperating.entity.BaseOperatingAdjustmentEntity;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.payroll.dto.BasePayrollLedgerAggView.PayBatchSummary;
import com.jc.oa.hros.payroll.dto.BasePayrollLedgerAggView.SealedGroupSummary;
import java.math.BigDecimal;
import java.util.List;

/**
 * 基地经营微调与经营台账纯映射（无 DB 访问；严禁暴露任何逐人工资信息）。
 */
public final class BaseOperatingLedgerMapping {

    private static final String PREFIX_SETTLE = "IS-";
    private static final String PREFIX_SEAL = "PR-SEAL-";
    private static final String PREFIX_PAY = "PR-PAY-";
    private static final String PREFIX_EXP = "EXP-";
    private static final String PREFIX_ADJ = "ADJ-";
    private static final String PAY_BATCH_CODE_PREFIX = "PB-";

    private BaseOperatingLedgerMapping() {
    }

    public static BaseOperatingAdjustmentView adjustmentView(BaseOperatingAdjustmentEntity entity) {
        return new BaseOperatingAdjustmentView(
                entity.getId(), entity.getBaseId(), OaTexts.text(entity.getBaseName()),
                OaTexts.text(entity.getAttributionMonth()), entity.getCategoryId(),
                OaTexts.text(entity.getCategoryName()), OaMoneyUtils.moneyText(entity.getAmount()),
                OaTexts.text(entity.getReason()), entity.getOperatorId(), OaTexts.text(entity.getOperatorName()),
                entity.getCreatedAt() == null ? OaConstants.EMPTY : entity.getCreatedAt().format(OaTime.DATE_TIME));
    }

    public static BaseOperatingLedgerRecordView internalSettleRow(BaseInternalSettlementEntity entity) {
        int lineCount = entity.getActiveLineCount() == null ? 0 : entity.getActiveLineCount();
        BigDecimal total = OaMoneyUtils.cents(entity.getAmountTotal());
        String status = resolveInternalSettleStatus(lineCount, total);
        String occurred = entity.getUpdatedAt() == null ? OaConstants.EMPTY
                : entity.getUpdatedAt().format(OaTime.DATE_TIME);
        return new BaseOperatingLedgerRecordView(
                PREFIX_SETTLE + entity.getId(), BaseOperatingConstants.LEDGER_TYPE_INTERNAL_SETTLE,
                BaseOperatingConstants.LEDGER_TEXT_INTERNAL_SETTLE, entity.getId(), entity.getBaseId(),
                OaTexts.text(entity.getBaseName()), OaTexts.text(entity.getAttributionMonth()),
                null, OaConstants.EMPTY, OaTexts.text(entity.getProjectCode()), OaTexts.text(entity.getProjectName()),
                total, null, null, status, resolveInternalSettleStatusText(status), null, null, null,
                entity.getVersion(), OaConstants.EMPTY, OaTexts.text(entity.getProjectCode()),
                null, Boolean.FALSE, null, OaConstants.EMPTY, occurred, OaConstants.EMPTY);
    }

    public static BaseOperatingLedgerRecordView payrollSealedRow(SealedGroupSummary s, String baseName) {
        String key = PREFIX_SEAL + s.baseId() + "-" + s.groupId() + "-" + s.attributionMonth();
        return new BaseOperatingLedgerRecordView(
                key, BaseOperatingConstants.LEDGER_TYPE_PAYROLL_SEALED,
                BaseOperatingConstants.LEDGER_TEXT_PAYROLL_SEALED, s.groupId(), s.baseId(),
                OaTexts.text(baseName), s.attributionMonth(), null, OaConstants.EMPTY,
                "SEAL-V" + s.sealVersion(), OaTexts.text(s.groupName()), OaMoneyUtils.cents(s.netTotal()),
                null, null, BaseOperatingConstants.LEDGER_STATUS_SEALED,
                BaseOperatingConstants.LEDGER_STATUS_SEALED_TEXT, s.headcount(),
                OaMoneyUtils.cents(s.grossTotal()), OaMoneyUtils.cents(s.taxTotal()), s.sealVersion(),
                OaConstants.EMPTY, OaConstants.EMPTY, null, Boolean.FALSE, null,
                OaConstants.EMPTY, OaTexts.text(s.sealedAt()), OaConstants.EMPTY);
    }

    public static BaseOperatingLedgerRecordView payrollPayBatchRow(PayBatchSummary b, String baseName) {
        boolean paid = b.status() == 3;
        BigDecimal netTotal = OaMoneyUtils.cents(b.netTotal());
        return new BaseOperatingLedgerRecordView(
                PREFIX_PAY + b.batchId(), BaseOperatingConstants.LEDGER_TYPE_PAYROLL_PAY_BATCH,
                BaseOperatingConstants.LEDGER_TEXT_PAYROLL_PAY_BATCH, b.batchId(), b.baseId(),
                OaTexts.text(baseName), b.attributionMonth(), null, OaConstants.EMPTY,
                PAY_BATCH_CODE_PREFIX + b.batchId(), OaTexts.text(b.batchName()), netTotal,
                paid ? netTotal : OaMoneyUtils.cents(BigDecimal.ZERO), null, String.valueOf(b.status()),
                OaTexts.text(b.statusText()), b.headcount(), OaMoneyUtils.cents(b.grossTotal()),
                OaMoneyUtils.cents(b.taxTotal()), null, OaTexts.text(b.payDate()), OaConstants.EMPTY,
                null, Boolean.FALSE, null, OaConstants.EMPTY, OaTexts.text(b.payDate()), OaTexts.text(b.remark()));
    }

    public static BaseOperatingLedgerRecordView expenseRow(BaseExpenseRowView e) {
        boolean payable = Boolean.TRUE.equals(e.needPayment());
        boolean isVoided = Boolean.TRUE.equals(e.voided());
        String type = payable ? BaseOperatingConstants.LEDGER_TYPE_EXPENSE_PAYABLE
                : BaseOperatingConstants.LEDGER_TYPE_EXPENSE_FILING;
        String typeText = payable ? BaseOperatingConstants.LEDGER_TEXT_EXPENSE_PAYABLE
                : BaseOperatingConstants.LEDGER_TEXT_EXPENSE_FILING;
        String operator = payable ? OaTexts.text(e.applicantName()) : OaTexts.text(e.operatorName());
        String occurred = payable ? OaTexts.firstNonBlank(e.approvedAt(), e.occurredOn())
                : OaTexts.firstNonBlank(e.recordedAt(), e.occurredOn());
        return new BaseOperatingLedgerRecordView(
                PREFIX_EXP + e.id(), type, typeText, e.id(), e.baseId(), OaTexts.text(e.baseName()),
                OaTexts.text(e.attributionMonth()), e.categoryId(), OaTexts.text(e.categoryName()),
                OaTexts.text(e.code()), OaTexts.text(e.reason()), OaMoneyUtils.cents(e.amount()),
                payable ? OaMoneyUtils.cents(e.netPaid()) : null,
                payable ? OaMoneyUtils.cents(e.diffAmount()) : null,
                resolveExpenseStatus(payable, isVoided, e.paymentStatus()),
                resolveExpenseStatusText(payable, isVoided, e.paymentStatus()),
                null, null, null, null, OaConstants.EMPTY, OaConstants.EMPTY,
                e.needPayment(), e.voided(), e.followUpStopped(),
                OaTexts.text(operator), OaTexts.text(occurred), OaTexts.text(e.payeeName()));
    }

    public static BaseOperatingLedgerRecordView adjustmentRow(BaseOperatingAdjustmentEntity entity) {
        String createdAt = entity.getCreatedAt() == null ? OaConstants.EMPTY
                : entity.getCreatedAt().format(OaTime.DATE_TIME);
        return new BaseOperatingLedgerRecordView(
                PREFIX_ADJ + entity.getId(), BaseOperatingConstants.LEDGER_TYPE_ADJUSTMENT,
                BaseOperatingConstants.LEDGER_TEXT_ADJUSTMENT, entity.getId(), entity.getBaseId(),
                OaTexts.text(entity.getBaseName()), OaTexts.text(entity.getAttributionMonth()),
                entity.getCategoryId(), OaTexts.text(entity.getCategoryName()),
                PREFIX_ADJ + entity.getId(), OaTexts.text(entity.getReason()),
                OaMoneyUtils.cents(entity.getAmount()), null, null,
                BaseOperatingConstants.LEDGER_STATUS_ADJUSTED, BaseOperatingConstants.LEDGER_STATUS_ADJUSTED_TEXT,
                null, null, null, null, OaConstants.EMPTY, OaConstants.EMPTY,
                null, Boolean.FALSE, null, OaTexts.text(entity.getOperatorName()), createdAt, OaConstants.EMPTY);
    }

    public static BaseOperatingLedgerSummaryView summarize(List<BaseOperatingLedgerRecordView> rows) {
        BigDecimal settle = sumType(rows, BaseOperatingConstants.LEDGER_TYPE_INTERNAL_SETTLE);
        BigDecimal payrollSealed = sumType(rows, BaseOperatingConstants.LEDGER_TYPE_PAYROLL_SEALED);
        BigDecimal payrollPaid = rows.stream()
                .filter(r -> BaseOperatingConstants.LEDGER_TYPE_PAYROLL_PAY_BATCH.equals(r.recordType())
                        && "3".equals(r.status()))
                .map(BaseOperatingLedgerRecordView::amount)
                .reduce(BigDecimal.ZERO, OaMoneyUtils::sum);
        BigDecimal payable = sumNonVoidedExpense(rows, BaseOperatingConstants.LEDGER_TYPE_EXPENSE_PAYABLE, false);
        BigDecimal netPaid = sumNonVoidedExpense(rows, BaseOperatingConstants.LEDGER_TYPE_EXPENSE_PAYABLE, true);
        BigDecimal filing = sumNonVoidedExpense(rows, BaseOperatingConstants.LEDGER_TYPE_EXPENSE_FILING, false);
        BigDecimal adjust = sumType(rows, BaseOperatingConstants.LEDGER_TYPE_ADJUSTMENT);
        return new BaseOperatingLedgerSummaryView(
                OaMoneyUtils.moneyText(settle), OaMoneyUtils.moneyText(payrollSealed),
                OaMoneyUtils.moneyText(payrollPaid), OaMoneyUtils.moneyText(payable),
                OaMoneyUtils.moneyText(netPaid), OaMoneyUtils.moneyText(filing),
                OaMoneyUtils.moneyText(adjust), rows.size());
    }

    private static BigDecimal sumType(List<BaseOperatingLedgerRecordView> rows, String recordType) {
        BigDecimal total = BigDecimal.ZERO;
        for (BaseOperatingLedgerRecordView r : rows) {
            if (recordType.equals(r.recordType())) {
                total = OaMoneyUtils.sum(total, r.amount());
            }
        }
        return total;
    }

    private static BigDecimal sumNonVoidedExpense(
            List<BaseOperatingLedgerRecordView> rows, String recordType, boolean paid) {
        BigDecimal total = BigDecimal.ZERO;
        for (BaseOperatingLedgerRecordView r : rows) {
            if (recordType.equals(r.recordType()) && !Boolean.TRUE.equals(r.voided())) {
                total = OaMoneyUtils.sum(total, paid ? r.netPaid() : r.amount());
            }
        }
        return total;
    }

    private static String resolveInternalSettleStatus(int lineCount, BigDecimal total) {
        if (lineCount <= 0) {
            return BaseOperatingConstants.INTERNAL_SETTLE_STATUS_UNSETTLED;
        }
        return total.compareTo(BigDecimal.ZERO) == 0
                ? BaseOperatingConstants.INTERNAL_SETTLE_STATUS_ZERO
                : BaseOperatingConstants.INTERNAL_SETTLE_STATUS_SETTLED;
    }

    private static String resolveInternalSettleStatusText(String status) {
        if (BaseOperatingConstants.INTERNAL_SETTLE_STATUS_UNSETTLED.equals(status)) {
            return BaseOperatingConstants.INTERNAL_SETTLE_TEXT_UNSETTLED;
        }
        return BaseOperatingConstants.INTERNAL_SETTLE_STATUS_ZERO.equals(status)
                ? BaseOperatingConstants.INTERNAL_SETTLE_TEXT_ZERO
                : BaseOperatingConstants.INTERNAL_SETTLE_TEXT_SETTLED;
    }

    private static String resolveExpenseStatus(boolean payable, boolean voided, String paymentStatus) {
        if (voided) {
            return BaseOperatingConstants.LEDGER_STATUS_VOIDED;
        }
        return payable ? OaTexts.text(paymentStatus) : BaseOperatingConstants.LEDGER_STATUS_FILING;
    }

    private static String resolveExpenseStatusText(boolean payable, boolean voided, String paymentStatus) {
        if (voided) {
            return BaseOperatingConstants.LEDGER_STATUS_VOIDED_TEXT;
        }
        return payable ? OaTexts.text(paymentStatus) : BaseOperatingConstants.LEDGER_STATUS_FILING_TEXT;
    }
}
