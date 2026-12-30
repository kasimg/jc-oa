package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.settle.SettleReconcileConstants;
import com.jc.oa.settle.dto.ReconcileLedgerDetailView;
import com.jc.oa.settle.dto.SettlePayableMonthView;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.entity.SettleBillApplyEntity;
import com.jc.oa.settle.entity.SettleBillEntity;
import com.jc.oa.settle.mapper.SettleReconcileRefMapper.LedgerProjectRef;
import com.jc.oa.settle.mapping.SettleMapping;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 对账台账下钻-供应商执行侧装配 (ticket 08): 申请执行明细/系数奖惩/计算依据/结算单/打款主体/付款流水。
 * 客户金额不入本分节, 不向供应商或执行明细分摊客户金额。
 */
@Component
public class SettleReconcileSupplierAssembler {

    public ReconcileLedgerDetailView.SupplierView supplier(SettleReconcileSource.Snapshot snap,
            Long projectId, String month) {
        SettleReconcilePayableSupport.Unsettled unsettled =
                SettleReconcilePayableSupport.unsettled(snap, projectId, month, EMPTY);
        return new ReconcileLedgerDetailView.SupplierView(
                applies(snap, projectId, month), paidDetails(snap, projectId, month),
                unsettled.details(), bills(snap, projectId, month));
    }

    private List<SettlePayableMonthView.ApplyView> applies(SettleReconcileSource.Snapshot snap,
            Long projectId, String month) {
        List<SettlePayableMonthView.ApplyView> out = new ArrayList<>();
        for (SettleApplyEntity apply : snap.payable.applies) {
            if (!projectId.equals(apply.getProjectId()) || !month.equals(OaTexts.text(apply.getPeriod()))) {
                continue;
            }
            if (!SettleReconcilePayableSupport.settled(apply)
                    && !SettleReconcilePayableSupport.pending(apply)) {
                continue;
            }
            out.add(SettleReconcilePayableSupport.applyView(snap, apply));
        }
        out.sort(Comparator.comparing(SettlePayableMonthView.ApplyView::id));
        return out;
    }

    private List<SettlePayableMonthView.PaidDetailView> paidDetails(
            SettleReconcileSource.Snapshot snap, Long projectId, String month) {
        List<SettlePayableMonthView.PaidDetailView> out = new ArrayList<>();
        for (SettleBillEntity bill : snap.payable.bills) {
            if (!SettleReconcilePayableSupport.activeBill(bill)) {
                continue;
            }
            SettlePayableSupport.PaidOff paid = SettleReconcilePayableSupport.paidOff(snap, bill);
            if (paid == null || !paid.known() || !month.equals(SettlePayableSupport.monthOf(paid.date()))) {
                continue;
            }
            addPaidDetails(snap, bill, paid, month, projectId, out);
        }
        out.sort(Comparator.comparing(SettlePayableMonthView.PaidDetailView::bill)
                .thenComparing(SettlePayableMonthView.PaidDetailView::apply));
        return out;
    }

    private void addPaidDetails(SettleReconcileSource.Snapshot snap, SettleBillEntity bill,
            SettlePayableSupport.PaidOff paid, String month, Long projectId,
            List<SettlePayableMonthView.PaidDetailView> out) {
        List<SettleBillApplyEntity> links = SettleReconcilePayableSupport.billLinks(snap, bill.getId());
        for (SettleBillApplyEntity link : links) {
            SettleApplyEntity apply = snap.payable.applyById.get(link.getApplyId());
            if (apply == null || !SettleReconcilePayableSupport.settled(apply)
                    || !projectId.equals(apply.getProjectId())) {
                continue;
            }
            LedgerProjectRef project = snap.projectById.get(projectId);
            BigDecimal amount = SettleReconcilePayableSupport.applyTotal(snap, apply);
            out.add(new SettlePayableMonthView.PaidDetailView(bill.getCode(),
                    SettleMapping.billStateText(bill.getStatus()),
                    SettleReconcilePayableSupport.supCode(snap, bill.getSupplierId()),
                    SettleReconcilePayableSupport.supplierName(snap, bill.getSupplierId(),
                            bill.getSupplierName()),
                    OaTexts.text(bill.getPayerName()), project == null ? EMPTY : project.pcode(),
                    apply.getCode(), SettleMapping.moneyOut(amount), paid.date().toString(),
                    month, SettleReconcileConstants.VERIFIED,
                    SettleReconcilePayableSupport.paymentViews(
                            SettleReconcilePayableSupport.payments(snap, bill.getId()))));
        }
    }

    /** 相关结算单 (本项目截至月末已结算申请所挂单): 截至月末净付/未付余额 + 实际付清日核实状态 */
    private List<ReconcileLedgerDetailView.BillItem> bills(SettleReconcileSource.Snapshot snap,
            Long projectId, String month) {
        Map<Long, SettleBillEntity> byId = new LinkedHashMap<>();
        for (SettleApplyEntity apply : snap.payable.applies) {
            if (!projectId.equals(apply.getProjectId())
                    || !SettleReconcilePayableSupport.settled(apply)
                    || OaTexts.text(apply.getPeriod()).compareTo(month) > 0) {
                continue;
            }
            Long billId = snap.payable.billIdOfApply.get(apply.getId());
            SettleBillEntity bill = billId == null ? null : snap.payable.billById.get(billId);
            if (bill != null && SettleReconcilePayableSupport.activeBill(bill)) {
                byId.put(bill.getId(), bill);
            }
        }
        java.time.LocalDate monthEnd = YearMonth.parse(month).atEndOfMonth();
        List<ReconcileLedgerDetailView.BillItem> out = new ArrayList<>();
        for (SettleBillEntity bill : byId.values()) {
            out.add(SettleReconcilePayableSupport.billItem(snap, bill, monthEnd));
        }
        out.sort(Comparator.comparing(ReconcileLedgerDetailView.BillItem::id));
        return out;
    }
}
