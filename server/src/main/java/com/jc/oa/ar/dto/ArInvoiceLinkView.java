package com.jc.oa.ar.dto;

/**
 * 发票关联的客户结算期 (关联金额=关联时记录的全额含税金额; 当前金额=结算期最新含税合计)。
 */
public record ArInvoiceLinkView(String settleId, String attributionMonth, String startOn, String endOn,
        String linkAmount, String settleAmount) {
}
