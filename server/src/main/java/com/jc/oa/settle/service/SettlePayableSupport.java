package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;
import static com.jc.oa.common.base.OaTexts.nvl;

import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.entity.SettleApplyLineEntity;
import com.jc.oa.settle.entity.SettleBillEntity;
import com.jc.oa.settle.entity.SettleBillPaymentEntity;
import com.jc.oa.settle.mapping.SettleMapping;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

/**
 * 供应商应付/实付/余额口径纯规则 (ticket 06):
 * 应付按申请结算周期月累计 (已结算 5; 审批中 1..4 单列待结算; 草稿/已回退不计);
 * 整单付清按付款流水实际打款日确定付清日, 项目实付归入实际付清月; 历史旧单无实际打款日标待核实, 不拿计划月/操作日替代;
 * 余额截至期末: 在用结算单未付 = 总额 − 截至期末累计净付款 (红冲负数计入), 供应商实际未付 = 未挂单已结算申请全额
 * + 已成单未打款 + 部分付款单剩余。
 */
final class SettlePayableSupport {

    private SettlePayableSupport() {
    }

    /** 查询期间 (YYYY-MM 起止, 含端点) */
    record PeriodRange(String from, String to, LocalDate fromStart, LocalDate toEnd) {
        List<String> months() {
            List<String> out = new ArrayList<>();
            YearMonth end = YearMonth.from(toEnd);
            for (YearMonth cur = YearMonth.from(fromStart); !cur.isAfter(end); cur = cur.plusMonths(1)) {
                out.add(cur.toString());
            }
            return out;
        }
    }

    /** 付款日推算结果: unverified = 历史缺实际打款日 (待核实) */
    record PaidOff(LocalDate date, boolean unverified) {
        boolean known() {
            return date != null && !unverified;
        }
    }

    /** 期间入参归一: month 优先 → from/to 补齐 → 缺省取当月; 格式错/起止倒挂 STL-0005 */
    static PeriodRange period(String from, String to, String month) {
        String m = OaTexts.trim(month);
        String f = m.isEmpty() ? OaTexts.trim(from) : m;
        String t = m.isEmpty() ? OaTexts.trim(to) : m;
        if (f.isEmpty() && t.isEmpty()) {
            t = OaTime.today().format(OaTime.MONTH);
        }
        if (f.isEmpty()) {
            f = t;
        }
        if (t.isEmpty()) {
            t = f;
        }
        requirePeriod(f, t);
        return new PeriodRange(f, t, YearMonth.parse(f).atDay(1), YearMonth.parse(t).atEndOfMonth());
    }

    private static void requirePeriod(String from, String to) {
        if (!SettleMapping.monthOk(from) || !SettleMapping.monthOk(to) || from.compareTo(to) > 0) {
            throw SettleErrorCode.FORM_INVALID.of();
        }
    }

    /** 供应商筛选字面 → id (空 → null; 非法字面 STL-0005) */
    static Long supplierFilter(String supplier) {
        String raw = OaTexts.trim(supplier);
        if (raw.isEmpty()) {
            return null;
        }
        Long id = SettleMapping.supIdValue(raw);
        if (id == null) {
            throw SettleErrorCode.FORM_INVALID.of();
        }
        return id;
    }

    static String payerFilter(String payer) {
        return OaTexts.trim(payer);
    }

    /** 在用结算单: 非「已退回」(7); 已退回释放申请且不参与未付余额 */
    static boolean activeBill(SettleBillEntity bill) {
        return !Integer.valueOf(SettleConstants.BILL_STATUS_RETURNED).equals(bill.getStatus());
    }

    /** 截至查询期末: 月份为空或不得晚于期末月 (余额取期末值, 未来业务不入账) */
    static boolean withinPeriodEnd(String month, PeriodRange period) {
        String value = OaTexts.text(month);
        return value.isEmpty() || value.compareTo(period.to()) <= 0;
    }

    /** 期末仍有效的已结算申请 (申请结算周期不晚于期末月) */
    static boolean settledApplyInPeriod(SettleApplyEntity apply, PeriodRange period) {
        return settledApply(apply) && withinPeriodEnd(apply.getPeriod(), period);
    }

    /** 期末仍在用的结算单: 非已退回且实际成单日 (created_at 自然日) 不晚于期末, 或期末前已有实际打款 */
    static boolean activeBillInPeriod(SettleBillEntity bill, List<SettleBillPaymentEntity> payments,
            PeriodRange period) {
        if (!activeBill(bill)) {
            return false;
        }
        LocalDate cutoff = period.toEnd();
        if (bill.getCreatedAt() != null && !bill.getCreatedAt().toLocalDate().isAfter(cutoff)) {
            return true;
        }
        BigDecimal paidByCutoff = BigDecimal.ZERO;
        if (payments != null) {
            for (SettleBillPaymentEntity payment : payments) {
                if (payment.getPayDate() != null && !payment.getPayDate().isAfter(cutoff)) {
                    paidByCutoff = paidByCutoff.add(nvl(payment.getAmount()));
                }
            }
        }
        return paidByCutoff.signum() > 0;
    }

    /** 余额列表纳入判定: 期末在用结算单, 或历史已退回结算单 (沿用计划付款月不晚于期末, 仅展示不计余额) */
    static boolean billListedInPeriod(SettleBillEntity bill, List<SettleBillPaymentEntity> payments,
            PeriodRange period) {
        return activeBillInPeriod(bill, payments, period)
                || (!activeBill(bill) && withinPeriodEnd(bill.getPayMonth(), period));
    }

    static boolean settledApply(SettleApplyEntity apply) {
        return Integer.valueOf(SettleConstants.APPLY_STATUS_SETTLED).equals(apply.getStatus());
    }

    static boolean pendingApply(SettleApplyEntity apply) {
        Integer status = apply.getStatus();
        return status != null && status >= SettleConstants.APPLY_STATUS_BIZ
                && status <= SettleConstants.APPLY_STATUS_FIN;
    }

    /** 申请入账金额: 明细最终入账金额之和 (历史/桩无明细回退申请头金额), 固定两位小数 */
    static BigDecimal applyTotal(SettleApplyEntity apply, List<SettleApplyLineEntity> lines) {
        if (lines == null || lines.isEmpty()) {
            return OaMoneyUtils.cents(nvl(apply.getAmountTotal()));
        }
        BigDecimal total = BigDecimal.ZERO;
        for (SettleApplyLineEntity line : lines) {
            total = total.add(SettleLineStore.finalOf(line));
        }
        return OaMoneyUtils.cents(total);
    }

    /** 整单付清日: 仅支付成功; 无有效正向流水或累计未达总额 → 待核实 (date=null) */
    static PaidOff paidOff(SettleBillEntity bill, List<SettleBillPaymentEntity> payments) {
        if (!Integer.valueOf(SettleConstants.BILL_STATUS_PAY_SUCCESS).equals(bill.getStatus())) {
            return null;
        }
        if (payments == null || payments.isEmpty()) {
            return new PaidOff(null, true);
        }
        LocalDate date = SettlePaidDateSupport.latestValidPayDate(payments, nvl(bill.getAmount()));
        return date == null ? new PaidOff(null, true) : new PaidOff(date, false);
    }

    /** 支付成功且实际付清日在查询期间内 → PaidOff, 否则 null */
    static PaidOff paidOffInPeriod(SettleBillEntity bill, List<SettleBillPaymentEntity> payments,
            PeriodRange period) {
        PaidOff paid = paidOff(bill, payments);
        if (paid == null || !paid.known()) {
            return null;
        }
        return period.months().contains(monthOf(paid.date())) ? paid : null;
    }

    /**
     * 截至 cutoff 的累计净付款额: 有流水按 pay_date ≤ cutoff 正负求和 (红冲负数计入);
     * 无流水旧单若已支付成功视为已付全额 (日期不可信但余额为 0), 其余按 0。
     */
    static BigDecimal netPaidAsOf(SettleBillEntity bill, List<SettleBillPaymentEntity> payments,
            LocalDate cutoff) {
        BigDecimal amount = nvl(bill.getAmount());
        List<SettleBillPaymentEntity> rows = payments == null ? List.of() : payments;
        if (rows.isEmpty()) {
            return Integer.valueOf(SettleConstants.BILL_STATUS_PAY_SUCCESS).equals(bill.getStatus())
                    ? amount.max(BigDecimal.ZERO) : BigDecimal.ZERO;
        }
        BigDecimal sum = BigDecimal.ZERO;
        for (SettleBillPaymentEntity row : rows) {
            if (row.getPayDate() == null) {
                continue;
            }
            if (cutoff == null || !row.getPayDate().isAfter(cutoff)) {
                sum = sum.add(nvl(row.getAmount()));
            }
        }
        return sum.max(BigDecimal.ZERO).min(amount.max(BigDecimal.ZERO));
    }

    /** 在用结算单截至 cutoff 的未付余额 (已退回单不在用, 记 0) */
    static BigDecimal unpaidAsOf(SettleBillEntity bill, List<SettleBillPaymentEntity> payments,
            LocalDate cutoff) {
        if (!activeBill(bill)) {
            return BigDecimal.ZERO;
        }
        if (Integer.valueOf(SettleConstants.BILL_STATUS_PAY_SUCCESS).equals(bill.getStatus())
                && (payments == null || payments.isEmpty())) {
            return BigDecimal.ZERO;
        }
        return nvl(bill.getAmount()).max(BigDecimal.ZERO)
                .subtract(netPaidAsOf(bill, payments, cutoff)).max(BigDecimal.ZERO);
    }

    /** 截至 cutoff 是否已「整单付清且有据可查」 (用于项目实付归月与未付清判定) */
    static boolean verifiedPaidBy(SettleBillEntity bill, List<SettleBillPaymentEntity> payments,
            LocalDate cutoff) {
        PaidOff paid = paidOff(bill, payments);
        return paid != null && paid.known() && !paid.date().isAfter(cutoff);
    }

    /** 已支付成功但缺可核实实际打款日 (历史旧单) */
    static boolean unverifiedPaid(SettleBillEntity bill, List<SettleBillPaymentEntity> payments) {
        PaidOff paid = paidOff(bill, payments);
        return paid != null && paid.unverified();
    }

    static String monthOf(LocalDate date) {
        return date == null ? EMPTY : date.format(OaTime.MONTH);
    }

}
