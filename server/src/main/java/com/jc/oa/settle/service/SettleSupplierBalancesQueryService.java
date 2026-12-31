package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;
import static com.jc.oa.common.base.OaTexts.nvl;
import static com.jc.oa.common.base.OaTexts.trim;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.ProjectRowsSource;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.project.service.ProjectNoQuery;
import com.jc.oa.settle.SettlePayableConstants;
import com.jc.oa.settle.dto.SettlePayableMonthView;
import com.jc.oa.settle.dto.SettleSupplierBalanceView;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.entity.SettleBillApplyEntity;
import com.jc.oa.settle.entity.SettleBillEntity;
import com.jc.oa.settle.entity.SettleBillPaymentEntity;
import com.jc.oa.settle.mapper.SettleReconcileRefMapper;
import com.jc.oa.settle.mapping.SettleMapping;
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
 * 供应商×打款主体实际未付余额读服务 (GET /api/settleSupplierBalances, ticket 06):
 * 三级余额中的「结算单未付余额」与「供应商实际未付余额」及组成 (未成单已结算申请全额 + 已成单未打款 + 部分付款单剩余);
 * 供应商实际未付余额只在供应商×打款主体维度汇总, 不向项目按比例分摊 (项目未付清结算金额在 settlePayableRows 侧)。
 * 供应商会话只下发本家行且付款备注/操作人脱敏; 历史缺实际打款日旧单标待核实, 不用计划付款月或操作日替代。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class SettleSupplierBalancesQueryService {

    private final SettlePayableSource source;
    private final RoleViewSource roleViews;
    private final ProjectNoQuery projectNoQuery;
    private final SettleReconcileRefMapper reconcileRefMapper;
    private final ProjectRowsSource projectRows;
    private final PointGate pointGate;

    /** 供应商余额行集 */
    public List<SettleSupplierBalanceView> supplierBalances(SettleSupplierBalanceQuery query) {
        SettlePayableSupport.PeriodRange period = SettlePayableSupport.period(
                query.from(), query.to(), query.month());
        Long supFilter = SettlePayableSupport.supplierFilter(query.supplier());
        String payerFilter = SettlePayableSupport.payerFilter(query.payer());
        RoleView me = roleViews.current();
        boolean supplierSelf = me != null && me.supplierSession();
        String selfSid = supplierSelf ? OaTexts.text(me.sid()) : EMPTY;
        if (supplierSelf && !OaTexts.hasText(selfSid)) {
            return List.of();
        }
        SettlePayableSource.Snapshot snap = source.load();
        Set<String> heldPoints = supplierSelf ? Set.of() : pointGate.heldPoints();
        SettleSupplierBalanceFilter filter = SettleSupplierBalanceFilter.of(me, supplierSelf,
                heldPoints, query.project(), query.customer(), query.allowedProjects(),
                reconcileRefMapper, projectRows);
        Map<Key, Acc> accs = accumulate(snap, period, supFilter, payerFilter, supplierSelf, selfSid, filter);
        Set<Long> activeLinked = activeLinkedApplies(snap, period);
        List<SettleSupplierBalanceView> out = new ArrayList<>();
        for (Acc acc : accs.values()) {
            out.add(viewOf(snap, acc, period, activeLinked, supplierSelf));
        }
        out.sort(Comparator.comparing(SettleSupplierBalanceView::sup)
                .thenComparing(SettleSupplierBalanceView::payer));
        return out;
    }

    private Map<Key, Acc> accumulate(SettlePayableSource.Snapshot snap, SettlePayableSupport.PeriodRange period,
            Long supFilter, String payerFilter, boolean supplierSelf, String selfSid, SettleSupplierBalanceFilter filter) {
        Map<Key, Acc> accs = new LinkedHashMap<>();
        for (SettleApplyEntity apply : snap.applies) {
            if (!SettlePayableSupport.settledApplyInPeriod(apply, period) || !match(apply.getSupplierId(),
                    apply.getPayerId(), apply.getPayerName(), supFilter, payerFilter, supplierSelf,
                    selfSid) || !filter.applyMatches(apply.getProjectId())) {
                continue;
            }
            Acc acc = acc(snap, accs, apply.getSupplierId(), apply.getPayerId(), apply.getPayerName(),
                    apply.getSupplierName());
            BigDecimal total = SettlePayableSupport.applyTotal(apply, linesOf(snap, apply.getId()));
            acc.settledTotal = acc.settledTotal.add(total);
            acc.settledApplies.add(apply);
        }
        for (SettleBillEntity bill : snap.bills) {
            if (!SettlePayableSupport.billListedInPeriod(bill, paymentsOf(snap, bill.getId()), period)
                    || !match(bill.getSupplierId(), bill.getPayerId(), bill.getPayerName(), supFilter,
                            payerFilter, supplierSelf, selfSid) || !filter.billMatches(snap, bill)) {
                continue;
            }
            acc(snap, accs, bill.getSupplierId(), bill.getPayerId(), bill.getPayerName(), bill.getSupplierName())
                    .bills.add(bill);
        }
        return accs;
    }

    private SettleSupplierBalanceView viewOf(SettlePayableSource.Snapshot snap, Acc acc,
            SettlePayableSupport.PeriodRange period, Set<Long> activeLinked, boolean supplierSelf) {
        Unbilled unbilled = unbilledOf(snap, acc.settledApplies, activeLinked);
        BigDecimal paidInPeriod = paidInPeriodOf(snap, acc.bills, period);
        BillsResult bills = billsOf(snap, acc.bills, period, supplierSelf);
        BigDecimal actualUnpaid = unbilled.total().add(bills.formed()).add(bills.partial());
        return new SettleSupplierBalanceView(acc.supCode, acc.supplierName, acc.payerName,
                period.from(), period.to(), SettleMapping.moneyOut(acc.settledTotal),
                SettleMapping.moneyOut(paidInPeriod), SettleMapping.moneyOut(bills.billUnpaid()),
                SettleMapping.moneyOut(unbilled.total()), SettleMapping.moneyOut(bills.formed()),
                SettleMapping.moneyOut(bills.partial()), SettleMapping.moneyOut(actualUnpaid),
                bills.views(), unbilled.views());
    }

    private Unbilled unbilledOf(SettlePayableSource.Snapshot snap, List<SettleApplyEntity> applies,
            Set<Long> activeLinked) {
        BigDecimal total = BigDecimal.ZERO;
        List<SettleSupplierBalanceView.UnbilledApplyView> views = new ArrayList<>();
        for (SettleApplyEntity apply : applies) {
            if (activeLinked.contains(apply.getId())) {
                continue;
            }
            BigDecimal amount = SettlePayableSupport.applyTotal(apply, linesOf(snap, apply.getId()));
            total = total.add(amount);
            views.add(new SettleSupplierBalanceView.UnbilledApplyView(apply.getCode(),
                    projectCode(snap, apply.getProjectId()), projectName(snap, apply.getProjectId()),
                    OaTexts.text(apply.getPeriod()), SettleMapping.moneyOut(amount),
                    SettleMapping.stateText(apply.getStatus())));
        }
        views.sort(Comparator.comparing(SettleSupplierBalanceView.UnbilledApplyView::id));
        return new Unbilled(total, views);
    }

    private static BigDecimal paidInPeriodOf(SettlePayableSource.Snapshot snap,
            List<SettleBillEntity> bills, SettlePayableSupport.PeriodRange period) {
        BigDecimal total = BigDecimal.ZERO;
        for (SettleBillEntity bill : bills) {
            for (SettleBillPaymentEntity payment : paymentsOf(snap, bill.getId())) {
                if (payment.getPayDate() != null && !payment.getPayDate().isBefore(period.fromStart())
                        && !payment.getPayDate().isAfter(period.toEnd())) {
                    total = total.add(nvl(payment.getAmount()));
                }
            }
        }
        return total;
    }

    private BillsResult billsOf(SettlePayableSource.Snapshot snap, List<SettleBillEntity> accBills,
            SettlePayableSupport.PeriodRange period, boolean supplierSelf) {
        BigDecimal billUnpaid = BigDecimal.ZERO;
        BigDecimal formed = BigDecimal.ZERO;
        BigDecimal partial = BigDecimal.ZERO;
        List<SettleSupplierBalanceView.BillView> views = new ArrayList<>();
        List<SettleBillEntity> bills = new ArrayList<>(accBills);
        bills.sort(Comparator.comparing(SettleBillEntity::getId));
        for (SettleBillEntity bill : bills) {
            List<SettleBillPaymentEntity> pays = paymentsOf(snap, bill.getId());
            boolean active = SettlePayableSupport.activeBillInPeriod(bill, pays, period);
            BigDecimal net = SettlePayableSupport.netPaidAsOf(bill, pays, period.toEnd());
            BigDecimal unpaid = SettlePayableSupport.unpaidAsOf(bill, pays, period.toEnd());
            if (active) {
                billUnpaid = billUnpaid.add(unpaid);
                if (unpaid.signum() > 0 && net.signum() <= 0) {
                    formed = formed.add(unpaid);
                } else if (unpaid.signum() > 0) {
                    partial = partial.add(unpaid);
                }
            }
            views.add(billView(snap, bill, pays, active, net, unpaid, supplierSelf));
        }
        return new BillsResult(billUnpaid, formed, partial, views);
    }

    private SettleSupplierBalanceView.BillView billView(SettlePayableSource.Snapshot snap,
            SettleBillEntity bill, List<SettleBillPaymentEntity> pays, boolean active,
            BigDecimal net, BigDecimal unpaid, boolean supplierSelf) {
        SettlePayableSupport.PaidOff paid = SettlePayableSupport.paidOff(bill, pays);
        boolean known = paid != null && paid.known();
        String paidDate = known ? paid.date().toString() : EMPTY;
        String paidMonth = known ? SettlePayableSupport.monthOf(paid.date()) : EMPTY;
        String paidStatus = paid == null ? EMPTY
                : known ? SettlePayableConstants.PAID_DATE_VERIFIED : SettlePayableConstants.PAID_DATE_UNVERIFIED;
        String state = supplierSelf ? SettleViewProjectSupport.portalBillState(bill.getStatus())
                : SettleMapping.billStateText(bill.getStatus());
        return new SettleSupplierBalanceView.BillView(bill.getCode(), active, state,
                SettleMapping.moneyOut(bill.getAmount()), SettleMapping.moneyOut(net),
                SettleMapping.moneyOut(unpaid), OaTexts.text(bill.getPayMonth()),
                OaTexts.text(bill.getPayerName()), OaJsonb.readStrList(bill.getPeriods()),
                paidDate, paidMonth, paidStatus, paymentViews(pays, supplierSelf));
    }

    private List<SettlePayableMonthView.PaymentView> paymentViews(List<SettleBillPaymentEntity> pays,
            boolean supplierSelf) {
        Set<Long> reversedIds = new LinkedHashSet<>();
        for (SettleBillPaymentEntity p : pays) {
            if (p.getReversedPaymentId() != null) {
                reversedIds.add(p.getReversedPaymentId());
            }
        }
        List<SettlePayableMonthView.PaymentView> out = new ArrayList<>();
        for (SettleBillPaymentEntity p : pays) {
            out.add(new SettlePayableMonthView.PaymentView(p.getId(), SettleMapping.date(p.getPayDate()),
                    SettleMapping.moneyOut(p.getAmount()), reversedIds.contains(p.getId()),
                    p.getReversedPaymentId(),
                    supplierSelf ? EMPTY : OaTexts.text(p.getNote()),
                    supplierSelf ? "我方" : OaTexts.text(p.getOperatorName())));
        }
        return out;
    }

    private static Set<Long> activeLinkedApplies(SettlePayableSource.Snapshot snap, SettlePayableSupport.PeriodRange period) {
        Set<Long> out = new LinkedHashSet<>();
        for (SettleBillEntity bill : snap.bills) {
            if (!SettlePayableSupport.activeBillInPeriod(bill, paymentsOf(snap, bill.getId()), period)) {
                continue;
            }
            for (SettleBillApplyEntity link : snap.linksByBill.getOrDefault(bill.getId(), List.of())) {
                out.add(link.getApplyId());
            }
        }
        return out;
    }

    private Acc acc(SettlePayableSource.Snapshot snap, Map<Key, Acc> accs, Long supId, Long payerId,
            String payerName, String supplierName) {
        String supCode = supId == null ? EMPTY : projectNoQuery.supNo(supId);
        Key key = new Key(supCode, payerKey(payerId, payerName));
        return accs.computeIfAbsent(key, k -> new Acc(supCode,
                supplierName(snap, supId, supplierName), OaTexts.text(payerName)));
    }

    private boolean match(Long supId, Long payerId, String payerName, Long supFilter,
            String payerFilter, boolean supplierSelf, String selfSid) {
        if (supFilter != null && !Objects.equals(supFilter, supId)) {
            return false;
        }
        if (supplierSelf && !selfSid.equals(supId == null ? EMPTY : projectNoQuery.supNo(supId))) {
            return false;
        }
        return payerFilter.isEmpty() || payerFilter.equals(trim(payerName));
    }

    private static String payerKey(Long payerId, String payerName) {
        return payerId != null ? "id:" + payerId : "name:" + trim(payerName);
    }

    private static String projectCode(SettlePayableSource.Snapshot snap, Long projectId) {
        return projectId == null ? EMPTY : snap.projectCodeById.getOrDefault(projectId, EMPTY);
    }

    private static String projectName(SettlePayableSource.Snapshot snap, Long projectId) {
        String code = projectCode(snap, projectId);
        return code.isEmpty() ? EMPTY : snap.projectNameByCode.getOrDefault(code, EMPTY);
    }

    private static String supplierName(SettlePayableSource.Snapshot snap, Long supId, String fallback) {
        String name = supId == null ? EMPTY : snap.supplierNames.getOrDefault(supId, EMPTY);
        return name.isEmpty() ? OaTexts.text(fallback) : name;
    }

    private static List<SettleBillPaymentEntity> paymentsOf(SettlePayableSource.Snapshot snap, Long billId) {
        return snap.paymentsByBill.getOrDefault(billId, List.of());
    }

    private static List<com.jc.oa.settle.entity.SettleApplyLineEntity> linesOf(
            SettlePayableSource.Snapshot snap, Long applyId) {
        return snap.linesByApply.getOrDefault(applyId, List.of());
    }

    private record Unbilled(BigDecimal total, List<SettleSupplierBalanceView.UnbilledApplyView> views) { }

    private record BillsResult(BigDecimal billUnpaid, BigDecimal formed, BigDecimal partial,
            List<SettleSupplierBalanceView.BillView> views) { }

    private record Key(String sup, String payerKey) {
    }

    private static final class Acc {
        private final String supCode;
        private final String supplierName;
        private final String payerName;
        private final List<SettleApplyEntity> settledApplies = new ArrayList<>();
        private final List<SettleBillEntity> bills = new ArrayList<>();
        private BigDecimal settledTotal = BigDecimal.ZERO;

        Acc(String supCode, String supplierName, String payerName) {
            this.supCode = supCode;
            this.supplierName = supplierName;
            this.payerName = payerName;
        }
    }
}
