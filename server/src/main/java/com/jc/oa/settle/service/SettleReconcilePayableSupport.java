package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;
import static com.jc.oa.common.base.OaTexts.trim;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.settle.SettleReconcileConstants;
import com.jc.oa.settle.dto.ReconcileLedgerDetailView;
import com.jc.oa.settle.dto.SettleLineView;
import com.jc.oa.settle.dto.SettlePayableMonthView;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.entity.SettleApplyLineEntity;
import com.jc.oa.settle.entity.SettleBillApplyEntity;
import com.jc.oa.settle.entity.SettleBillEntity;
import com.jc.oa.settle.entity.SettleBillPaymentEntity;
import com.jc.oa.settle.mapping.SettleMapping;
import com.jc.oa.settle.service.support.SettleLineViewSupport;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 项目月度对账台账供应商侧口径复用件 (ticket 08): 全部复用 ticket 06 SettlePayableSupport
 * (申请最终入账金额/整单付清归月/截至期末未付清池/净付款), 补视图装配与项目未付清余额计算。
 */
final class SettleReconcilePayableSupport {

    private SettleReconcilePayableSupport() {
    }

    record Unsettled(BigDecimal amount, List<SettlePayableMonthView.UnsettledDetailView> details) {
    }

    static boolean settled(SettleApplyEntity apply) {
        return SettlePayableSupport.settledApply(apply);
    }

    static boolean pending(SettleApplyEntity apply) {
        return SettlePayableSupport.pendingApply(apply);
    }

    static boolean activeBill(SettleBillEntity bill) {
        return SettlePayableSupport.activeBill(bill);
    }

    static BigDecimal applyTotal(SettleReconcileSource.Snapshot snap, SettleApplyEntity apply) {
        return SettlePayableSupport.applyTotal(apply, lines(snap, apply.getId()));
    }

    static List<SettleApplyLineEntity> lines(SettleReconcileSource.Snapshot snap, Long applyId) {
        return snap.payable.linesByApply.getOrDefault(applyId, List.of());
    }

    static List<SettleBillPaymentEntity> payments(SettleReconcileSource.Snapshot snap, Long billId) {
        return snap.payable.paymentsByBill.getOrDefault(billId, List.of());
    }

    static List<SettleBillApplyEntity> billLinks(SettleReconcileSource.Snapshot snap, Long billId) {
        return snap.payable.linksByBill.getOrDefault(billId, List.of());
    }

    static String supCode(SettleReconcileSource.Snapshot snap, Long supplierId) {
        return supplierId == null ? EMPTY : snap.supplierCodes.getOrDefault(supplierId, EMPTY);
    }

    static String supplierName(SettleReconcileSource.Snapshot snap, Long supplierId, String fallback) {
        String name = supplierId == null ? EMPTY : snap.payable.supplierNames.getOrDefault(supplierId, EMPTY);
        return name.isEmpty() ? OaTexts.text(fallback) : name;
    }

    static boolean payerMatches(String payerName, String payerFilter) {
        return payerFilter.isEmpty() || payerFilter.equals(trim(payerName));
    }

    /** 截至月末本项目未付清结算金额: 已结算且 period≤month、未随整单在月末前付清 (含历史缺打款日待核实旧单) */
    static Unsettled unsettled(SettleReconcileSource.Snapshot snap, Long projectId, String month,
            String payerFilter) {
        return unsettled(snap, projectId, month, payerFilter, null);
    }

    /** 同上, 另按供应商筛选 (null = 全部供应商) */
    static Unsettled unsettled(SettleReconcileSource.Snapshot snap, Long projectId, String month,
            String payerFilter, Long supplierFilter) {
        LocalDate monthEnd = YearMonth.parse(month).atEndOfMonth();
        BigDecimal total = BigDecimal.ZERO;
        List<SettlePayableMonthView.UnsettledDetailView> details = new ArrayList<>();
        for (SettleApplyEntity apply : snap.payable.applies) {
            if (!eligible(apply, projectId, month, payerFilter, supplierFilter)) {
                continue;
            }
            SettleBillEntity bill = billOf(snap, apply);
            List<SettleBillPaymentEntity> pays = bill == null ? List.of() : payments(snap, bill.getId());
            if (bill != null && activeBill(bill)
                    && SettlePayableSupport.verifiedPaidBy(bill, pays, monthEnd)) {
                continue;
            }
            BigDecimal amount = applyTotal(snap, apply);
            total = total.add(amount);
            details.add(unsettledDetail(snap, apply, bill, pays, amount));
        }
        details.sort(Comparator.comparing(SettlePayableMonthView.UnsettledDetailView::apply));
        return new Unsettled(total, details);
    }

    private static boolean eligible(SettleApplyEntity apply, Long projectId, String month,
            String payerFilter, Long supplierFilter) {
        return settled(apply) && projectId.equals(apply.getProjectId())
                && OaTexts.text(apply.getPeriod()).compareTo(month) <= 0
                && payerMatches(apply.getPayerName(), payerFilter)
                && (supplierFilter == null
                        || Objects.equals(supplierFilter, apply.getSupplierId()));
    }

    private static SettleBillEntity billOf(SettleReconcileSource.Snapshot snap, SettleApplyEntity apply) {
        Long billId = snap.payable.billIdOfApply.get(apply.getId());
        return billId == null ? null : snap.payable.billById.get(billId);
    }

    private static SettlePayableMonthView.UnsettledDetailView unsettledDetail(
            SettleReconcileSource.Snapshot snap, SettleApplyEntity apply, SettleBillEntity bill,
            List<SettleBillPaymentEntity> pays, BigDecimal amount) {
        boolean unverified = bill != null && activeBill(bill)
                && SettlePayableSupport.unverifiedPaid(bill, pays);
        return new SettlePayableMonthView.UnsettledDetailView(apply.getCode(),
                supCode(snap, apply.getSupplierId()),
                supplierName(snap, apply.getSupplierId(), apply.getSupplierName()),
                OaTexts.text(apply.getPayerName()), OaTexts.text(apply.getPeriod()),
                SettleMapping.moneyOut(amount), billText(bill, true), billText(bill, false),
                unverified ? SettleReconcileConstants.PENDING_VERIFY : EMPTY);
    }

    private static String billText(SettleBillEntity bill, boolean code) {
        if (bill == null) {
            return EMPTY;
        }
        return code ? OaTexts.text(bill.getCode()) : SettleMapping.billStateText(bill.getStatus());
    }

    /** 整单实际付清日 (有据可查的支付成功单; 历史缺付款流水旧单返回 null 即不归月) */
    static SettlePayableSupport.PaidOff paidOff(SettleReconcileSource.Snapshot snap, SettleBillEntity bill) {
        return SettlePayableSupport.paidOff(bill, payments(snap, bill.getId()));
    }

    /** 明细行视图 (计算依据取落库 JSONB, 历史行合成 LEGACY) */
    static List<SettlePayableMonthView.LineView> lineViews(SettleReconcileSource.Snapshot snap,
            Long applyId) {
        List<SettlePayableMonthView.LineView> out = new ArrayList<>();
        for (SettleApplyLineEntity line : lines(snap, applyId)) {
            SettleLineView lv = SettleLineViewSupport.of(line, snap.payable.stages, null);
            out.add(new SettlePayableMonthView.LineView(lv.type(), lv.unit(), lv.stage(),
                    lv.queue(), lv.pricingRemark(), fmt(lv.qty()), fmt(lv.price()),
                    fmt(lv.amount()), lv.coef(), fmt(lv.bonus()), lv.finalAmount(), lv.calc(),
                    lv.priceEdited(), lv.amountEdited(), lv.note()));
        }
        return out;
    }

    static SettlePayableMonthView.ApplyView applyView(SettleReconcileSource.Snapshot snap,
            SettleApplyEntity apply) {
        BigDecimal total = applyTotal(snap, apply);
        return new SettlePayableMonthView.ApplyView(apply.getCode(),
                supCode(snap, apply.getSupplierId()),
                supplierName(snap, apply.getSupplierId(), apply.getSupplierName()),
                OaTexts.text(apply.getPayerName()), OaTexts.text(apply.getPeriod()),
                SettleMapping.stateText(apply.getStatus()), SettleMapping.moneyOut(total),
                lineViews(snap, apply.getId()));
    }

    static List<SettlePayableMonthView.PaymentView> paymentViews(
            List<SettleBillPaymentEntity> payments) {
        Set<Long> reversedIds = new LinkedHashSet<>();
        for (SettleBillPaymentEntity p : payments) {
            if (p.getReversedPaymentId() != null) {
                reversedIds.add(p.getReversedPaymentId());
            }
        }
        List<SettlePayableMonthView.PaymentView> out = new ArrayList<>();
        for (SettleBillPaymentEntity p : payments) {
            out.add(new SettlePayableMonthView.PaymentView(p.getId(), SettleMapping.date(p.getPayDate()),
                    SettleMapping.moneyOut(p.getAmount()), reversedIds.contains(p.getId()),
                    p.getReversedPaymentId(), OaTexts.text(p.getNote()),
                    OaTexts.text(p.getOperatorName())));
        }
        return out;
    }

    static ReconcileLedgerDetailView.BillItem billItem(SettleReconcileSource.Snapshot snap,
            SettleBillEntity bill, LocalDate monthEnd) {
        List<SettleBillPaymentEntity> pays = payments(snap, bill.getId());
        BigDecimal net = SettlePayableSupport.netPaidAsOf(bill, pays, monthEnd);
        BigDecimal unpaid = SettlePayableSupport.unpaidAsOf(bill, pays, monthEnd);
        SettlePayableSupport.PaidOff paid = paidOff(snap, bill);
        boolean known = paid != null && paid.known();
        String state = settled(snap, bill);
        return new ReconcileLedgerDetailView.BillItem(bill.getCode(), state,
                SettleMapping.moneyOut(bill.getAmount()), SettleMapping.moneyOut(net),
                SettleMapping.moneyOut(unpaid), OaTexts.text(bill.getPayMonth()),
                OaTexts.text(bill.getPayerName()),
                com.jc.oa.common.base.handler.OaJsonb.readStrList(bill.getPeriods()),
                known ? paid.date().toString() : EMPTY,
                known ? SettlePayableSupport.monthOf(paid.date()) : EMPTY,
                paidStatus(paid), paymentViews(pays));
    }

    private static String settled(SettleReconcileSource.Snapshot snap, SettleBillEntity bill) {
        return SettleMapping.billStateText(bill.getStatus());
    }

    private static String paidStatus(SettlePayableSupport.PaidOff paid) {
        if (paid == null) {
            return EMPTY;
        }
        return paid.known() ? SettleReconcileConstants.VERIFIED : SettleReconcileConstants.PENDING_VERIFY;
    }

    static String fmt(Object value) {
        return value == null ? EMPTY : String.valueOf(value);
    }
}
