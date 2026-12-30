package com.jc.oa.reconcile.service;

import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.reconcile.ReconcileExceptionConstants;
import com.jc.oa.reconcile.dto.ReconcileExceptionView;
import com.jc.oa.reconcile.mapper.ReconcileRefMapper.CustomerSettleRef;
import com.jc.oa.reconcile.mapper.ReconcileRefMapper.SettleApplyRef;
import com.jc.oa.reconcile.mapper.ReconcileRefMapper.SettleBillLinkRef;
import com.jc.oa.reconcile.mapper.ReconcileRefMapper.SettleBillRef;
import com.jc.oa.reconcile.mapping.ReconcileExceptionMapping;
import com.jc.oa.reconcile.mapping.ReconcileExceptionMapping.Builder;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * 执行侧异常/待办行构造 (ticket 10): 供应商已结算未成单、结算单未付清 (在用单未付余额 > 0)、
 * 同一项目累计供应商实付 vs 累计客户结算的累计超支异常 (仅累计实付严格大于累计结算才识别,
 * 不因单月只有支出误报; 多项目结算单保留 projectCodes 供项目范围裁行)。
 */
final class ReconcileExceptionSupplierSupport {

    private ReconcileExceptionSupplierSupport() {
    }

    static List<ReconcileExceptionView> unbilled(ReconcileExceptionSource.Snapshot snap) {
        Set<Long> activeLinked = snap.activeLinkedApplyIds();
        List<ReconcileExceptionView> out = new ArrayList<>();
        for (SettleApplyRef apply : snap.applies()) {
            if (!ReconcileExceptionSupport.settledApply(apply) || activeLinked.contains(apply.id())) {
                continue;
            }
            Builder b = ReconcileExceptionMapping.builder();
            b.category = ReconcileExceptionConstants.CAT_APPLY_UNBILLED;
            b.kind = ReconcileExceptionConstants.KIND_TODO;
            b.categoryText = ReconcileExceptionConstants.categoryText(b.category);
            b.kindText = ReconcileExceptionConstants.kindText(b.kind);
            b.key = ReconcileExceptionSupport.key(b.category, String.valueOf(apply.id()));
            b.refType = ReconcileExceptionConstants.REF_APPLY;
            b.refId = String.valueOf(apply.id());
            b.docNo = OaTexts.text(apply.code());
            b.month = OaTexts.text(apply.period());
            b.period = OaTexts.text(apply.period());
            b.applyAmount = ReconcileExceptionSupport.money(apply.amountTotal());
            b.supplierName = OaTexts.text(apply.supplierName());
            b.payerName = OaTexts.text(apply.payerName());
            b.proj = OaTexts.text(apply.projectCode());
            b.projectName = OaTexts.text(apply.projectName());
            b.projectCodes = b.proj.isEmpty() ? List.of() : List.of(b.proj);
            b.open = true;
            out.add(b.build());
        }
        return out;
    }

    static List<ReconcileExceptionView> billUnpaid(ReconcileExceptionSource.Snapshot snap) {
        Map<Long, SettleApplyRef> applyById = appliesById(snap);
        Map<Long, List<SettleBillLinkRef>> linksByBill = linksByBill(snap);
        List<ReconcileExceptionView> out = new ArrayList<>();
        for (SettleBillRef bill : snap.bills()) {
            if (!ReconcileExceptionSupport.activeBill(bill)) {
                continue;
            }
            BigDecimal amount = OaMoneyUtils.cents(bill.amount());
            BigDecimal paid = paidOf(bill, amount);
            BigDecimal unpaid = amount.subtract(paid).max(BigDecimal.ZERO);
            if (unpaid.signum() <= 0) {
                continue;
            }
            out.add(billRow(bill, paid, unpaid, linksByBill.getOrDefault(bill.id(), List.of()),
                    applyById));
        }
        return out;
    }

    private static BigDecimal paidOf(SettleBillRef bill, BigDecimal amount) {
        if (ReconcileExceptionSupport.paidBill(bill)) {
            return amount.max(BigDecimal.ZERO);
        }
        return OaTexts.nvl(bill.paidAmount()).max(BigDecimal.ZERO).min(amount.max(BigDecimal.ZERO));
    }

    private static ReconcileExceptionView billRow(SettleBillRef bill, BigDecimal paid,
            BigDecimal unpaid, List<SettleBillLinkRef> links, Map<Long, SettleApplyRef> applyById) {
        Set<String> codes = new TreeSet<>();
        Map<String, String> names = new LinkedHashMap<>();
        for (SettleBillLinkRef link : links) {
            SettleApplyRef apply = applyById.get(link.applyId());
            if (apply != null && !OaTexts.text(apply.projectCode()).isEmpty()) {
                String code = OaTexts.text(apply.projectCode());
                codes.add(code);
                names.putIfAbsent(code, OaTexts.text(apply.projectName()));
            }
        }
        List<String> projectCodes = new ArrayList<>(codes);
        Builder b = ReconcileExceptionMapping.builder();
        b.category = ReconcileExceptionConstants.CAT_BILL_UNPAID;
        b.kind = ReconcileExceptionConstants.KIND_TODO;
        b.categoryText = ReconcileExceptionConstants.categoryText(b.category);
        b.kindText = ReconcileExceptionConstants.kindText(b.kind);
        b.key = ReconcileExceptionSupport.key(b.category, String.valueOf(bill.id()));
        b.refType = ReconcileExceptionConstants.REF_BILL;
        b.refId = String.valueOf(bill.id());
        b.docNo = OaTexts.text(bill.code());
        b.month = OaTexts.text(bill.payMonth());
        b.billAmount = ReconcileExceptionSupport.money(bill.amount());
        b.paidAmount = ReconcileExceptionSupport.money(paid);
        b.unpaidAmount = ReconcileExceptionSupport.money(unpaid);
        b.supplierName = OaTexts.text(bill.supplierName());
        b.payerName = OaTexts.text(bill.payerName());
        b.projectCodes = projectCodes;
        b.proj = projectCodes.size() == 1 ? projectCodes.get(0) : "";
        b.projectName = projectCodes.size() == 1 ? names.getOrDefault(projectCodes.get(0), "") : "";
        b.open = true;
        return b.build();
    }

    static List<ReconcileExceptionView> overspend(ReconcileExceptionSource.Snapshot snap) {
        Map<String, Acc> accs = new LinkedHashMap<>();
        for (CustomerSettleRef period : snap.periods()) {
            String proj = OaTexts.text(period.projectCode());
            if (proj.isEmpty()) {
                continue;
            }
            Acc acc = acc(accs, proj);
            acc.settled = acc.settled.add(OaTexts.nvl(period.amountTotal()));
            acc.projectName = OaTexts.text(period.projectName());
            acc.customerName = OaTexts.text(period.customerName());
            acc.customerShort = OaTexts.text(period.customerShort());
        }
        addPaid(accs, snap);
        List<ReconcileExceptionView> out = new ArrayList<>();
        for (Map.Entry<String, Acc> entry : accs.entrySet()) {
            Acc acc = entry.getValue();
            if (acc.paid.compareTo(acc.settled) <= 0) {
                continue;
            }
            out.add(overspendRow(entry.getKey(), acc));
        }
        return out;
    }

    private static void addPaid(Map<String, Acc> accs, ReconcileExceptionSource.Snapshot snap) {
        Map<Long, SettleApplyRef> applyById = appliesById(snap);
        Map<Long, List<SettleBillLinkRef>> linksByBill = linksByBill(snap);
        for (SettleBillRef bill : snap.bills()) {
            if (!ReconcileExceptionSupport.verifiedPaidBill(bill, snap.paymentsOf(bill.id()))) {
                continue;
            }
            for (SettleBillLinkRef link : linksByBill.getOrDefault(bill.id(), List.of())) {
                SettleApplyRef apply = applyById.get(link.applyId());
                if (apply == null || !ReconcileExceptionSupport.settledApply(apply)) {
                    continue;
                }
                String proj = OaTexts.text(apply.projectCode());
                if (proj.isEmpty()) {
                    continue;
                }
                Acc acc = acc(accs, proj);
                acc.paid = acc.paid.add(OaTexts.nvl(apply.amountTotal()));
                if (acc.projectName.isEmpty()) {
                    acc.projectName = OaTexts.text(apply.projectName());
                }
            }
        }
    }

    private static ReconcileExceptionView overspendRow(String proj, Acc acc) {
        Builder b = ReconcileExceptionMapping.builder();
        b.category = ReconcileExceptionConstants.CAT_CUMULATIVE_OVERSPEND;
        b.kind = ReconcileExceptionConstants.KIND_EXCEPTION;
        b.categoryText = ReconcileExceptionConstants.categoryText(b.category);
        b.kindText = ReconcileExceptionConstants.kindText(b.kind);
        b.key = ReconcileExceptionSupport.key(b.category, proj);
        b.refType = ReconcileExceptionConstants.REF_PROJECT;
        b.refId = proj;
        b.docNo = proj;
        b.proj = proj;
        b.projectName = acc.projectName;
        b.projectCodes = List.of(proj);
        b.customerName = acc.customerName;
        b.customerShort = acc.customerShort;
        b.supplierPaidAmount = ReconcileExceptionSupport.money(acc.paid);
        b.customerSettledAmount = ReconcileExceptionSupport.money(acc.settled);
        b.overAmount = ReconcileExceptionSupport.money(acc.paid.subtract(acc.settled));
        b.open = true;
        return b.build();
    }

    private static Map<Long, SettleApplyRef> appliesById(ReconcileExceptionSource.Snapshot snap) {
        Map<Long, SettleApplyRef> out = new LinkedHashMap<>();
        for (SettleApplyRef apply : snap.applies()) {
            out.put(apply.id(), apply);
        }
        return out;
    }

    private static Map<Long, List<SettleBillLinkRef>> linksByBill(
            ReconcileExceptionSource.Snapshot snap) {
        Map<Long, List<SettleBillLinkRef>> out = new LinkedHashMap<>();
        for (SettleBillLinkRef link : snap.billLinks()) {
            out.computeIfAbsent(link.billId(), k -> new ArrayList<>()).add(link);
        }
        return out;
    }

    private static Acc acc(Map<String, Acc> accs, String proj) {
        return accs.computeIfAbsent(proj, k -> new Acc());
    }

    private static final class Acc {
        private BigDecimal settled = BigDecimal.ZERO;
        private BigDecimal paid = BigDecimal.ZERO;
        private String projectName = "";
        private String customerName = "";
        private String customerShort = "";
    }
}
