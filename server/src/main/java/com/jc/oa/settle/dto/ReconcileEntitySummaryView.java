package com.jc.oa.settle.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.settle.SettleReconcileConstants;
import java.util.List;

/**
 * 开票主体 (销项发票 seller_name) 与打款主体 (结算单/申请 payer_name) 独立汇总
 * (GET /api/reconcileEntitySummary, ticket 06 残留补齐 + ticket 09 看板/导出共用读口):
 * 两维各自独立归集, 不把供应商实际未付余额混入项目口径, 金额均按统计期间发生额与期末余额口径。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = SettleReconcileConstants.KEY_ENTITY_SUMMARY)
public record ReconcileEntitySummaryView(String from, String to,
        List<InvoicingEntityView> byInvoicingEntity, List<PayerEntityView> byPayerEntity) {

    /** 开票主体维度: 销项发票价税合计/关联结算金额/应收单与到账 (按票面开票月与到账月归集) */
    public record InvoicingEntityView(String entity, String taxId, int invoiceCount,
            String invoiceAmount, String linkedAmount, String receivableAmount, String receivedAmount) {
    }

    /** 打款主体维度: 已结算申请/待结算金额/结算单金额/本期间实际付款/本期实付归集/期末结算单未付余额 */
    public record PayerEntityView(String payer, int settledApplyCount, String settledApplyAmount,
            String pendingApplyAmount, int billCount, String billAmount, String paidInPeriod,
            String paidOffAmount, String billUnpaidBalance) {
    }
}
