package com.jc.oa.baseoperating.mapping;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.dto.BaseExpensePaymentView;
import com.jc.oa.baseoperating.entity.BaseExpensePaymentEntity;
import com.jc.oa.baseoperating.entity.BaseOperatingExpenseEntity;
import com.jc.oa.baseoperating.mapper.BaseExpensePaymentMapper.PaymentAggRow;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 基地支出收付流水与付款进度计算映射单源（纯函数，金额统一走 OaMoneyUtils）。
 */
public final class BaseOperatingExpensePaymentMapping {

    private BaseOperatingExpensePaymentMapping() {
    }

    /** 单笔支出付款进度指标快照 */
    public record PaymentMetrics(
            int paymentCount,
            BigDecimal netPaid,
            BigDecimal diffAmount,
            String paymentStatus,
            boolean inTodo) {
    }

    public static PaymentMetrics metricsOf(BaseOperatingExpenseEntity e, PaymentAggRow agg) {
        boolean needPay = Boolean.TRUE.equals(e.getNeedPayment());
        boolean voided = Boolean.TRUE.equals(e.getVoided());
        BigDecimal approved = OaMoneyUtils.cents(e.getAmount());
        long payCount = needPay && agg != null ? agg.paymentCount() : 0L;
        BigDecimal netPaid = needPay && agg != null ? OaMoneyUtils.cents(agg.netPaid()) : OaMoneyUtils.cents(null);
        BigDecimal diff = needPay ? OaMoneyUtils.diffCents(netPaid, approved) : OaMoneyUtils.cents(null);
        String status = paymentStatus(needPay, voided, payCount, diff);
        boolean activeTodo = isInTodo(needPay, voided, Boolean.TRUE.equals(e.getFollowUpStopped()), payCount, diff);
        return new PaymentMetrics((int) payCount, netPaid, diff, status, activeTodo);
    }

    public static BigDecimal sumPayments(List<BaseExpensePaymentEntity> payments) {
        BigDecimal netPaid = OaMoneyUtils.cents(null);
        for (BaseExpensePaymentEntity p : payments) {
            netPaid = OaMoneyUtils.cents(OaMoneyUtils.sum(netPaid, p.getAmount()));
        }
        return netPaid;
    }

    public static String paymentStatus(boolean needPayment, boolean voided, long paymentCount, BigDecimal diff) {
        if (!needPayment || voided) {
            return EMPTY;
        }
        if (paymentCount <= 0) {
            return BaseOperatingConstants.PAYMENT_STATUS_UNPAID;
        }
        int cmp = OaMoneyUtils.cents(diff).compareTo(BigDecimal.ZERO);
        if (cmp < 0) {
            return BaseOperatingConstants.PAYMENT_STATUS_UNDERPAID;
        }
        if (cmp > 0) {
            return BaseOperatingConstants.PAYMENT_STATUS_OVERPAID;
        }
        return BaseOperatingConstants.PAYMENT_STATUS_SETTLED;
    }

    public static boolean isInTodo(
            boolean needPayment,
            boolean voided,
            boolean followUpStopped,
            long paymentCount,
            BigDecimal diff) {
        if (!needPayment || voided || followUpStopped) {
            return false;
        }
        return paymentCount <= 0 || OaMoneyUtils.cents(diff).compareTo(BigDecimal.ZERO) != 0;
    }

    public static BaseExpensePaymentView toPaymentView(BaseExpensePaymentEntity p) {
        return new BaseExpensePaymentView(
                p.getId(),
                p.getExpenseId(),
                p.getBaseId(),
                BaseOperatingExpenseMapping.dateStr(p.getPaidOn()),
                OaMoneyUtils.cents(p.getAmount()),
                OaTexts.text(p.getPayAccount()),
                BaseOperatingExpenseMapping.parseAttachments(p.getAttachments()),
                OaTexts.text(p.getRemark()),
                OaTexts.text(p.getSerialNo()),
                OaTexts.text(p.getCreatedByName()),
                BaseOperatingExpenseMapping.dateTimeStr(p.getCreatedAt()));
    }

    public static String paymentLogSnapshotJson(
            BaseExpensePaymentEntity payment,
            BigDecimal netPaid,
            BigDecimal diffAmount) {
        Map<String, Object> snap = new LinkedHashMap<>();
        snap.put("paymentId", payment.getId());
        snap.put("serialNo", OaTexts.text(payment.getSerialNo()));
        snap.put("paidOn", BaseOperatingExpenseMapping.dateStr(payment.getPaidOn()));
        snap.put("amount", OaMoneyUtils.moneyText(payment.getAmount()));
        snap.put("payAccount", OaTexts.text(payment.getPayAccount()));
        snap.put("netPaid", OaMoneyUtils.moneyText(netPaid));
        snap.put("diffAmount", OaMoneyUtils.moneyText(diffAmount));
        return OaJsonb.write(snap);
    }
}
