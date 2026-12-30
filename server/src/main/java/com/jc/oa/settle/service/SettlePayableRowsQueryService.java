package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;
import static com.jc.oa.common.base.OaTexts.trim;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.project.service.ProjectNoQuery;
import com.jc.oa.settle.SettlePayableConstants;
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
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
/**
 * 项目×月供应商应付/实付/未付清余额读服务 (GET /api/settlePayableRows, ticket 06):
 * 应付按申请周期月; 实付整单付清后归实际付清月; projectUnsettled 为截至月末未计入实付的已结算金额 (缺打款日标待核实);
 * 行 scope=mine 按 proj 项目并集裁行 (PM 只见负责项目, 供应商整键不发)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class SettlePayableRowsQueryService {

    private final SettlePayableSource source;
    private final ProjectNoQuery projectNoQuery;

    /** GET /api/settlePayableRows: 期间内每个有业务的项目×月一行 (含仅整单付清归月的月份) */
    public List<SettlePayableMonthView> payableRows(String from, String to, String month,
            String project, String supplier, String payer) {
        SettlePayableSupport.PeriodRange period = SettlePayableSupport.period(from, to, month);
        String projFilter = trim(project);
        Long supFilter = SettlePayableSupport.supplierFilter(supplier);
        String payerFilter = SettlePayableSupport.payerFilter(payer);
        SettlePayableSource.Snapshot snap = source.load();
        Map<RowKey, RowAcc> rows = new LinkedHashMap<>();
        for (SettleApplyEntity apply : snap.applies) {
            if (!SettlePayableSupport.settledApply(apply) && !SettlePayableSupport.pendingApply(apply)) {
                continue;
            }
            String proj = projectCode(snap, apply.getProjectId());
            if (proj.isEmpty() || !applyMatches(apply, proj, projFilter, supFilter, payerFilter)) {
                continue;
            }
            String periodMonth = OaTexts.text(apply.getPeriod());
            rows.computeIfAbsent(new RowKey(proj, periodMonth),
                    k -> new RowAcc(proj, snap.projectNameByCode.getOrDefault(proj, proj), periodMonth))
                    .applies.add(apply);
        }
        addPaidAttribution(snap, period, projFilter, supFilter, payerFilter, rows);
        Set<String> months = new LinkedHashSet<>(period.months());
        List<SettlePayableMonthView> out = new ArrayList<>();
        for (Map.Entry<RowKey, RowAcc> entry : rows.entrySet()) {
            RowKey key = entry.getKey();
            if (!months.contains(key.month())) {
                continue;
            }
            out.add(viewOf(snap, entry.getValue(), period, projFilter, supFilter, payerFilter, rows));
        }
        out.sort(Comparator.comparing(SettlePayableMonthView::month, Comparator.reverseOrder())
                .thenComparing(SettlePayableMonthView::proj));
        return out;
    }

    /** 整单付清归月: 仅支付成功且实际付清日可核实的单, 按挂单申请项目明细归入 paidOffMonth */
    private void addPaidAttribution(SettlePayableSource.Snapshot snap,
            SettlePayableSupport.PeriodRange period, String projFilter, Long supFilter,
            String payerFilter, Map<RowKey, RowAcc> rows) {
        Map<Long, List<SettlePayableMonthView.PaymentView>> paymentViews = new LinkedHashMap<>();
        for (SettleBillEntity bill : snap.bills) {
            List<SettleBillPaymentEntity> payments = snap.paymentsByBill.getOrDefault(bill.getId(), List.of());
            if (!SettlePayableSupport.activeBill(bill) || !billMatches(bill, supFilter, payerFilter)) {
                continue;
            }
            SettlePayableSupport.PaidOff paid = SettlePayableSupport.paidOffInPeriod(bill, payments, period);
            if (paid == null) {
                continue;
            }
            String paidMonth = SettlePayableSupport.monthOf(paid.date());
            List<SettlePayableMonthView.PaymentView> pays = paymentViews.computeIfAbsent(bill.getId(),
                    id -> paymentViewsOf(payments));
            addPaidLinks(snap, bill, paid, projFilter, rows, pays);
        }
    }

    private void addPaidLinks(SettlePayableSource.Snapshot snap, SettleBillEntity bill,
            SettlePayableSupport.PaidOff paid, String projFilter, Map<RowKey, RowAcc> rows,
            List<SettlePayableMonthView.PaymentView> pays) {
        String paidMonth = SettlePayableSupport.monthOf(paid.date());
        for (SettleBillApplyEntity link : snap.linksByBill.getOrDefault(bill.getId(), List.of())) {
            SettleApplyEntity apply = snap.applyById.get(link.getApplyId());
            if (apply == null || !SettlePayableSupport.settledApply(apply)) {
                continue;
            }
            String proj = projectCode(snap, apply.getProjectId());
            if (proj.isEmpty() || !projFilter.isEmpty() && !projFilter.equals(proj)) {
                continue;
            }
            BigDecimal amount = SettlePayableSupport.applyTotal(apply, linesOf(snap, apply.getId()));
            RowAcc acc = rows.computeIfAbsent(new RowKey(proj, paidMonth),
                    k -> new RowAcc(proj, snap.projectNameByCode.getOrDefault(proj, proj), paidMonth));
            acc.paid = acc.paid.add(amount);
            acc.paidDetails.add(new SettlePayableMonthView.PaidDetailView(bill.getCode(),
                    SettleMapping.billStateText(bill.getStatus()), supCode(bill.getSupplierId()),
                    supplierName(snap, bill.getSupplierId(), bill.getSupplierName()),
                    OaTexts.text(bill.getPayerName()), proj, apply.getCode(),
                    SettleMapping.moneyOut(amount), paid.date().toString(), paidMonth,
                    SettlePayableConstants.PAID_DATE_VERIFIED, pays));
        }
    }

    /** 行聚合: 应付/待结算 + 明细 + 截至月末未付清与组成 */
    private SettlePayableMonthView viewOf(SettlePayableSource.Snapshot snap, RowAcc acc,
            SettlePayableSupport.PeriodRange period, String projFilter, Long supFilter,
            String payerFilter, Map<RowKey, RowAcc> rows) {
        BigDecimal payable = BigDecimal.ZERO;
        BigDecimal pending = BigDecimal.ZERO;
        List<SettlePayableMonthView.ApplyView> applyViews = new ArrayList<>();
        for (SettleApplyEntity apply : acc.applies) {
            BigDecimal total = SettlePayableSupport.applyTotal(apply, linesOf(snap, apply.getId()));
            if (SettlePayableSupport.settledApply(apply)) {
                payable = payable.add(total);
            } else {
                pending = pending.add(total);
            }
            applyViews.add(applyView(snap, apply, total));
        }
        applyViews.sort(Comparator.comparing(SettlePayableMonthView.ApplyView::id));
        Unsettled unsettled = unsettledOf(snap, acc, projFilter, supFilter, payerFilter);
        acc.paidDetails.sort(Comparator.comparing(SettlePayableMonthView.PaidDetailView::bill)
                .thenComparing(SettlePayableMonthView.PaidDetailView::apply));
        return new SettlePayableMonthView(acc.proj, acc.name, acc.month,
                SettleMapping.moneyOut(payable), SettleMapping.moneyOut(pending),
                SettleMapping.moneyOut(acc.paid), SettleMapping.moneyOut(unsettled.amount()),
                applyViews, acc.paidDetails, unsettled.details());
    }

    private Unsettled unsettledOf(SettlePayableSource.Snapshot snap, RowAcc acc, String projFilter,
            Long supFilter, String payerFilter) {
        BigDecimal unsettled = BigDecimal.ZERO;
        List<SettlePayableMonthView.UnsettledDetailView> details = new ArrayList<>();
        var monthEnd = java.time.YearMonth.parse(acc.month).atEndOfMonth();
        for (SettleApplyEntity apply : unsettledPool(snap, acc.proj, acc.month, projFilter, supFilter,
                payerFilter)) {
            Long billId = snap.billIdOfApply.get(apply.getId());
            SettleBillEntity bill = billId == null ? null : snap.billById.get(billId);
            List<SettleBillPaymentEntity> pays = bill == null ? List.of()
                    : snap.paymentsByBill.getOrDefault(bill.getId(), List.of());
            boolean active = bill != null && SettlePayableSupport.activeBill(bill);
            if (active && SettlePayableSupport.verifiedPaidBy(bill, pays, monthEnd)) {
                continue;
            }
            BigDecimal amount = SettlePayableSupport.applyTotal(apply, linesOf(snap, apply.getId()));
            unsettled = unsettled.add(amount);
            boolean unverified = active && SettlePayableSupport.unverifiedPaid(bill, pays);
            details.add(new SettlePayableMonthView.UnsettledDetailView(apply.getCode(),
                    supCode(apply.getSupplierId()),
                    supplierName(snap, apply.getSupplierId(), apply.getSupplierName()),
                    OaTexts.text(apply.getPayerName()), OaTexts.text(apply.getPeriod()),
                    SettleMapping.moneyOut(amount), bill == null ? EMPTY : OaTexts.text(bill.getCode()),
                    bill == null ? EMPTY : SettleMapping.billStateText(bill.getStatus()),
                    unverified ? SettlePayableConstants.PAID_DATE_UNVERIFIED : EMPTY));
        }
        details.sort(Comparator.comparing(SettlePayableMonthView.UnsettledDetailView::apply));
        return new Unsettled(unsettled, details);
    }

    /** 截至月末未付清池: 同项目 period ≤ 该月的已结算申请 (含无单/挂单未付清/挂单待核实), 按筛选口径 */
    private List<SettleApplyEntity> unsettledPool(SettlePayableSource.Snapshot snap, String proj,
            String month, String projFilter, Long supFilter, String payerFilter) {
        if (!projFilter.isEmpty() && !projFilter.equals(proj)) {
            return List.of();
        }
        List<SettleApplyEntity> out = new ArrayList<>();
        for (SettleApplyEntity apply : snap.applies) {
            if (!SettlePayableSupport.settledApply(apply)) {
                continue;
            }
            if (!proj.equals(projectCode(snap, apply.getProjectId()))) {
                continue;
            }
            if (OaTexts.text(apply.getPeriod()).compareTo(month) > 0) {
                continue;
            }
            if (applyMatches(apply, proj, projFilter, supFilter, payerFilter)) {
                out.add(apply);
            }
        }
        return out;
    }

    private SettlePayableMonthView.ApplyView applyView(SettlePayableSource.Snapshot snap,
            SettleApplyEntity apply, BigDecimal total) {
        List<SettlePayableMonthView.LineView> lines = new ArrayList<>();
        for (SettleApplyLineEntity line : linesOf(snap, apply.getId())) {
            SettleLineView lv = SettleLineViewSupport.of(line, snap.stages, null);
            lines.add(new SettlePayableMonthView.LineView(lv.type(), lv.unit(), lv.stage(), lv.queue(),
                    lv.pricingRemark(), settleText(lv.qty()), settleText(lv.price()),
                    settleText(lv.amount()), lv.coef(), settleText(lv.bonus()), lv.finalAmount(),
                    lv.calc(), lv.priceEdited(), lv.amountEdited(), lv.note()));
        }
        return new SettlePayableMonthView.ApplyView(apply.getCode(),
                supCode(apply.getSupplierId()),
                supplierName(snap, apply.getSupplierId(), apply.getSupplierName()),
                OaTexts.text(apply.getPayerName()),
                OaTexts.text(apply.getPeriod()), SettleMapping.stateText(apply.getStatus()),
                SettleMapping.moneyOut(total), lines);
    }

    private List<SettlePayableMonthView.PaymentView> paymentViewsOf(List<SettleBillPaymentEntity> payments) {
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

    private static boolean applyMatches(SettleApplyEntity apply, String proj, String projFilter,
            Long supFilter, String payerFilter) {
        if (!projFilter.isEmpty() && !projFilter.equals(proj)) {
            return false;
        }
        if (supFilter != null && !Objects.equals(supFilter, apply.getSupplierId())) {
            return false;
        }
        return payerFilter.isEmpty() || payerFilter.equals(trim(apply.getPayerName()));
    }

    private static boolean billMatches(SettleBillEntity bill, Long supFilter, String payerFilter) {
        if (supFilter != null && !Objects.equals(supFilter, bill.getSupplierId())) {
            return false;
        }
        return payerFilter.isEmpty() || payerFilter.equals(trim(bill.getPayerName()));
    }

    private static String projectCode(SettlePayableSource.Snapshot snap, Long projectId) {
        return projectId == null ? EMPTY : snap.projectCodeById.getOrDefault(projectId, EMPTY);
    }

    private String supCode(Long supplierId) {
        return supplierId == null ? EMPTY : projectNoQuery.supNo(supplierId);
    }

    private static String supplierName(SettlePayableSource.Snapshot snap, Long supplierId, String fallback) {
        String name = supplierId == null ? EMPTY : snap.supplierNames.getOrDefault(supplierId, EMPTY);
        return name.isEmpty() ? com.jc.oa.common.base.OaTexts.text(fallback) : name;
    }

    private static List<SettleApplyLineEntity> linesOf(SettlePayableSource.Snapshot snap, Long applyId) {
        return snap.linesByApply.getOrDefault(applyId, List.of());
    }

    private static String settleText(Object value) {
        return value == null ? EMPTY : String.valueOf(value);
    }

    private record Unsettled(BigDecimal amount, List<SettlePayableMonthView.UnsettledDetailView> details) { }

    private record RowKey(String proj, String month) { }

    private static final class RowAcc {
        private final String proj;
        private final String name;
        private final String month;
        private final List<SettleApplyEntity> applies = new ArrayList<>();
        private final List<SettlePayableMonthView.PaidDetailView> paidDetails = new ArrayList<>();
        private BigDecimal paid = BigDecimal.ZERO;

        RowAcc(String proj, String name, String month) {
            this.proj = proj;
            this.name = name;
            this.month = month;
        }
    }
}
