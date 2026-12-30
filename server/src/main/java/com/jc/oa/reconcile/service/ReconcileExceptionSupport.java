package com.jc.oa.reconcile.service;

import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.reconcile.ReconcileConstants;
import com.jc.oa.reconcile.ReconcileExceptionConstants;
import com.jc.oa.reconcile.dto.ReconInvoiceDiffView;
import com.jc.oa.reconcile.mapper.ReconcileRefMapper.SettleApplyRef;
import com.jc.oa.reconcile.mapper.ReconcileRefMapper.SettleBillPaymentRef;
import com.jc.oa.reconcile.mapper.ReconcileRefMapper.SettleBillRef;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 跨月对账异常与待办中心口径纯规则 (ticket 10): 约定回款日边界 (当天待办/次日逾期)、
 * 累计超支严格大于、差异关闭态与引用键; 金额统一两位小数字符串。
 */
final class ReconcileExceptionSupport {

    private ReconcileExceptionSupport() {
    }

    /** 约定回款日只取应收单显式登记的 due_on; 未约定返回 null (不按开票日或账期推算) */
    static LocalDate effectiveDue(LocalDate dueOn) {
        return dueOn;
    }

    /** 超过约定回款日次日仍未收款才列为逾期 (当天及之前仍为待办) */
    static boolean overdue(LocalDate due, LocalDate asOf) {
        return due != null && asOf.isAfter(due);
    }

    static int overdueDays(LocalDate due, LocalDate asOf) {
        if (!overdue(due, asOf)) {
            return 0;
        }
        return (int) ChronoUnit.DAYS.between(due, asOf);
    }

    static boolean paidReceivable(Integer status) {
        return Integer.valueOf(2).equals(status);
    }

    static boolean settledApply(SettleApplyRef apply) {
        return Integer.valueOf(ReconcileExceptionConstants.APPLY_SETTLED_STATUS)
                .equals(apply.status());
    }

    static boolean activeBill(SettleBillRef bill) {
        return !Integer.valueOf(ReconcileExceptionConstants.BILL_RETURNED_STATUS)
                .equals(bill.status());
    }

    static boolean paidBill(SettleBillRef bill) {
        return Integer.valueOf(ReconcileExceptionConstants.BILL_PAID_STATUS)
                .equals(bill.status());
    }

    /** 与台账同口径: 仅支付成功且付款流水累计达到整单金额并带实际打款日才算有据可查的实付 */
    static boolean verifiedPaidBill(SettleBillRef bill, List<SettleBillPaymentRef> payments) {
        if (!paidBill(bill) || payments == null || payments.isEmpty()) {
            return false;
        }
        BigDecimal amount = OaTexts.nvl(bill.amount());
        if (amount.signum() <= 0) {
            return false;
        }
        List<SettleBillPaymentRef> ordered = new ArrayList<>(payments);
        ordered.sort(Comparator.comparing(SettleBillPaymentRef::payDate,
                        Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(SettleBillPaymentRef::id,
                        Comparator.nullsLast(Comparator.naturalOrder())));
        BigDecimal cumulative = BigDecimal.ZERO;
        for (int i = 0; i < ordered.size(); i++) {
            SettleBillPaymentRef row = ordered.get(i);
            LocalDate date = row.payDate();
            if (date == null) {
                continue;
            }
            cumulative = cumulative.add(OaTexts.nvl(row.amount()));
            boolean lastOfDate = i == ordered.size() - 1
                    || !date.equals(ordered.get(i + 1).payDate());
            if (lastOfDate && cumulative.compareTo(amount) >= 0) {
                return true;
            }
        }
        return false;
    }

    /** 金额两位小数串 (null → "0.00") */
    static String money(BigDecimal value) {
        return OaMoneyUtils.moneyText(value);
    }

    /** 可选金额 (null → "") */
    static String moneyOrEmpty(BigDecimal value) {
        return value == null ? "" : OaMoneyUtils.moneyText(value);
    }

    static String date(LocalDate value) {
        return value == null ? "" : value.toString();
    }

    static String monthOf(LocalDate value) {
        return value == null ? "" : value.format(OaTime.MONTH);
    }

    static String monthOfDateText(String isoDate) {
        return isoDate != null && isoDate.length() >= 7 ? isoDate.substring(0, 7) : "";
    }

    static String key(String category, String ref) {
        return category + ":" + ref;
    }

    /** 逐票差异是否属于异常中心异常分类 (待确认/已确认 或 曾进入处理进度; 待关联结算单列待办) */
    static boolean diffException(ReconInvoiceDiffView row) {
        return ReconcileDiffCalcSupport.isDiffExceptionState(row.checkStatus(), row.progressStatus());
    }

    /** 差异异常是否仍开放 (已确认/已解决视为关闭; 历史仍可查) */
    static boolean diffOpen(ReconInvoiceDiffView row) {
        String progress = OaTexts.text(row.progressStatus());
        return !ReconcileConstants.PROGRESS_CONFIRMED.equals(progress)
                && !ReconcileConstants.PROGRESS_RESOLVED.equals(progress);
    }

    static boolean amountPositive(BigDecimal value) {
        return value != null && value.signum() > 0;
    }
}
