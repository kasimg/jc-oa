package com.jc.oa.settle.dto;

import com.jc.oa.common.permission.RowProjView;
import com.jc.oa.common.trail.dto.TimelineRowView;
import java.util.List;

/**
 * 项目月度对账台账下钻明细 (GET /api/reconcileLedgerDetail, reconcile ticket 08):
 * 从行上每个数字可达来源单据/计算依据/统一业务时间线。
 * 与台账列表共用读键 reconcileLedger 与同一套权限/数据范围/字段脱敏;
 * 非金额角色 (项目经理等) customerVisible=false, 客户结算/发票/应收回款分节不出 (时间线同步裁客户敏感侧)。
 */
public record ReconcileLedgerDetailView(String month, String proj, String projectName,
        ReconcileLedgerRowView row, boolean customerVisible, SettlementView settlement,
        InvoicesView invoices, ReceivablesView receivables, SupplierView supplier,
        List<InternalBaseItem> internalBaseSettlements,
        List<TimelineRowView> timeline) implements RowProjView {

    @Override
    public Object rowProj() {
        return proj;
    }

    /** 客户结算期 + 客户计价依据 + 业务发生时归属快照 */
    public record SettlementView(boolean settled, String state, boolean needsVerify,
            List<String> pendingVerify, String total, List<SettleCustomerPeriodView> periods) {
    }

    /** 销项发票与开票主体 (含原件/OCR 留痕来源、关联结算期、应收单与到账) */
    public record InvoicesView(int count, String total, String invoicingEntityCount,
            List<InvoiceItem> items) {
    }

    /** 单张销项发票明细 */
    public record InvoiceItem(String id, String no, String invoiceType, String issuedOn,
            String amountIncl, String amountExcl, String taxAmount, String taxRate, String payState,
            String sellerName, String sellerTaxId, String buyerName, String buyerTaxId,
            String linkStatus, String linkedAmount, int version, List<LinkItem> links,
            String receivableId, String receivableCode, String receivableState,
            String receivableAmount, String receivedOn, TimelineRowView.SourceView source) {
    }

    /** 发票关联的客户结算期 (追溯 linkAmount 与当前结算金额) */
    public record LinkItem(String settleId, String attributionMonth, String startOn, String endOn,
            String linkAmount, String settleAmount) {
    }

    /** 应收单与到账记录 (含存量已回款无 receipt 行的补入与待核实标记) */
    public record ReceivablesView(List<ReceivableItem> items, List<ReceiptItem> receipts,
            List<ReceiptItem> unattributedReceipts) {
    }

    /** 应收单行 */
    public record ReceivableItem(String id, String code, String customer, String customerShort,
            String invoiceNo, String amount, String state, String dueOn, String receivedOn,
            String remark) {
    }

    /** 到账记录行 (source=SINGLE/BATCH/LEGACY; legacy 无 receipt 行按存量已回款事实补入并标待核实) */
    public record ReceiptItem(String id, String receivableId, String receivableCode, String amount,
            String receivedOn, String receivedMonth, String batchId, String source,
            String operatorName, String operatedAt, boolean legacy, String verifyStatus) {
    }

    /** 供应商结算申请/执行明细/结算单/打款主体/付款流水 (客户金额不拆入执行侧) */
    public record SupplierView(List<SettlePayableMonthView.ApplyView> applies,
            List<SettlePayableMonthView.PaidDetailView> paidDetails,
            List<SettlePayableMonthView.UnsettledDetailView> unsettledDetails,
            List<BillItem> bills) {
    }

    /** 结算单与付款流水 (截至月末净付/未付余额 + 实际付清日核实状态) */
    public record BillItem(String id, String state, String amount, String paidAsOf,
            String unpaidBalance, String payMonth, String payer, List<String> periods,
            String paidDate, String paidMonth, String paidDateStatus,
            List<SettlePayableMonthView.PaymentView> payments) {
    }

    /** 基地内部结算月单来源 (同源零容差, 无客户金额或外部打款信息) */
    public record InternalBaseItem(String id, String baseId, String baseName, String month,
            int activeLineCount, String amount) {
    }
}
