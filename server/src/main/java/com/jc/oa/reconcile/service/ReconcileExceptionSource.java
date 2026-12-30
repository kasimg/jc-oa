package com.jc.oa.reconcile.service;

import com.jc.oa.reconcile.ReconcileExceptionConstants;
import com.jc.oa.reconcile.mapper.ReconcileRefMapper;
import com.jc.oa.reconcile.mapper.ReconcileRefMapper.CustomerSettleRef;
import com.jc.oa.reconcile.mapper.ReconcileRefMapper.LinkSettleRef;
import com.jc.oa.reconcile.mapper.ReconcileRefMapper.ReceivableRef;
import com.jc.oa.reconcile.mapper.ReconcileRefMapper.SettleApplyRef;
import com.jc.oa.reconcile.mapper.ReconcileRefMapper.SettleBillLinkRef;
import com.jc.oa.reconcile.mapper.ReconcileRefMapper.SettleBillPaymentRef;
import com.jc.oa.reconcile.mapper.ReconcileRefMapper.SettleBillRef;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 跨月对账异常与待办中心读模型装载件 (ticket 10): 一次装载销项发票/有效结算关联/
 * 客户结算期/应收单/结算申请/结算单/挂单关系 (全部单表投影禁 N+1); 口径计算全在内存按分类构造。
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
class ReconcileExceptionSource {

    private final ReconcileRefMapper refMapper;

    record Snapshot(List<ReconcileRefMapper.InvoiceRef> invoices, List<LinkSettleRef> links,
            List<CustomerSettleRef> periods, List<ReceivableRef> receivables,
            List<SettleApplyRef> applies, List<SettleBillRef> bills,
            List<SettleBillLinkRef> billLinks, List<SettleBillPaymentRef> payments) {

        /** 某结算单的付款流水 (无流水返回空表) */
        List<SettleBillPaymentRef> paymentsOf(Long billId) {
            return payments.stream().filter(p -> Objects.equals(p.billId(), billId)).toList();
        }

        /** 已被有效发票关联的客户结算期 id 集 */
        java.util.Set<Long> linkedSettleIds() {
            java.util.Set<Long> out = new java.util.LinkedHashSet<>();
            for (LinkSettleRef link : links) {
                if (link.settleId() != null) {
                    out.add(link.settleId());
                }
            }
            return out;
        }

        /** 挂在在用结算单上的申请 id 集 (已退回单释放申请, 视为未成单) */
        java.util.Set<Long> activeLinkedApplyIds() {
            java.util.Map<Long, Integer> statusByBill = new java.util.LinkedHashMap<>();
            for (SettleBillRef bill : bills) {
                statusByBill.put(bill.id(), bill.status());
            }
            java.util.Set<Long> out = new java.util.LinkedHashSet<>();
            for (SettleBillLinkRef link : billLinks) {
                Integer status = statusByBill.get(link.billId());
                if (status != null
                        && status != ReconcileExceptionConstants.BILL_RETURNED_STATUS) {
                    out.add(link.applyId());
                }
            }
            return out;
        }
    }

    Snapshot load() {
        return new Snapshot(refMapper.salesInvoices(), refMapper.allSalesLinks(),
                refMapper.customerSettlePeriods(), refMapper.receivables(),
                refMapper.settleApplies(), refMapper.settleBills(), refMapper.settleBillLinks(),
                refMapper.settleBillPayments());
    }
}
