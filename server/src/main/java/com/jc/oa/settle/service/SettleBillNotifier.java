package com.jc.oa.settle.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.msg.notify.NotifyConstants;
import com.jc.oa.msg.service.NotifyWriteService;
import com.jc.oa.settle.entity.SettleBillEntity;
import com.jc.oa.settle.mapping.SettleMapping;
import com.jc.oa.settle.notify.SettleBillNotifyTemplateSource;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 结算单链通知入口: 每个状态动作给一个语义方法, 业务服务只管在正确时点调用。
 * 变量/受众/渠道全部下沉到通知基座, 本类只把结算单转成类型化变量集 + scope。
 */
@Component
@RequiredArgsConstructor
public class SettleBillNotifier {

    private final NotifyWriteService notifyWriteService;

    /** 成单 (待财务审批) → 财务审批权限人 */
    public void generated(SettleBillEntity bill) {
        notifyWriteService.send(SettleBillNotifyTemplateSource.GEN, billVars(bill), scopeOf(bill));
    }

    /** 财务审批通过 → 供应商 (待上传盖章件与发票) */
    public void approved(SettleBillEntity bill) {
        notifyWriteService.send(SettleBillNotifyTemplateSource.APPROVED, billVars(bill), scopeOf(bill));
    }

    /** 供应商上传 → 财务确认权限人 */
    public void pendingFinance(SettleBillEntity bill) {
        notifyWriteService.send(SettleBillNotifyTemplateSource.FIN_PENDING, billVars(bill), scopeOf(bill));
    }

    /** 财务确认通过 → 结算打款权限人 (待付款) */
    public void pendingPay(SettleBillEntity bill) {
        notifyWriteService.send(SettleBillNotifyTemplateSource.PAY_PENDING, billVars(bill), scopeOf(bill));
    }

    /** 支付成功 → 供应商 */
    public void paid(SettleBillEntity bill) {
        notifyWriteService.send(SettleBillNotifyTemplateSource.PAID, billVars(bill), scopeOf(bill));
    }

    /** 支付失败 → 供应商 */
    public void payFailed(SettleBillEntity bill) {
        notifyWriteService.send(SettleBillNotifyTemplateSource.PAY_FAILED, billVars(bill), scopeOf(bill));
    }

    /** 支付失败重付 (回待付款) → 结算打款权限人 */
    public void repayPending(SettleBillEntity bill) {
        notifyWriteService.send(SettleBillNotifyTemplateSource.REPAY_PENDING, billVars(bill), scopeOf(bill));
    }

    /** 财务审批退回 → 供应商 (reason = 退回意见) */
    public void returned(SettleBillEntity bill, String reason) {
        notifyWriteService.send(SettleBillNotifyTemplateSource.RETURNED, rejectVars(bill, reason), scopeOf(bill));
    }

    /** 财务确认驳回 → 供应商 (reason = 驳回意见) */
    public void rejected(SettleBillEntity bill, String reason) {
        notifyWriteService.send(SettleBillNotifyTemplateSource.REJECTED, rejectVars(bill, reason), scopeOf(bill));
    }

    private static SettleBillNotifyTemplateSource.BillVars billVars(SettleBillEntity bill) {
        return new SettleBillNotifyTemplateSource.BillVars(OaTexts.text(bill.getCode()),
                OaTexts.text(bill.getSupplierName()), OaTexts.text(bill.getPayMonth()),
                SettleMapping.money(bill.getAmount()));
    }

    private static SettleBillNotifyTemplateSource.BillRejectVars rejectVars(SettleBillEntity bill, String reason) {
        return new SettleBillNotifyTemplateSource.BillRejectVars(OaTexts.text(bill.getCode()),
                OaTexts.text(reason));
    }

    private static Map<String, Object> scopeOf(SettleBillEntity bill) {
        Map<String, Object> scope = new LinkedHashMap<>();
        scope.put(NotifyConstants.SCOPE_SUPPLIER_ID, bill.getSupplierId());
        return scope;
    }
}
