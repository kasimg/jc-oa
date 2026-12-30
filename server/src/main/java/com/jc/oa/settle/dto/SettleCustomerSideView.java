package com.jc.oa.settle.dto;

/** 结算申请明细的客户侧快照 (仅商务视角下发给有权者; PM/供应商响应不下发)。 */
public record SettleCustomerSideView(String customerPricingId, String type, String unit,
        Object qty, Object price, Object amount) {
}
