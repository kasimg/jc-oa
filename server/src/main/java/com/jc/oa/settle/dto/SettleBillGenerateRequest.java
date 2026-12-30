package com.jc.oa.settle.dto;

import java.util.List;

/**
 * 结算单生成 (/F78①, generateBillsFor):
 * - sup: 供应商编号 S-00xx
 * - acct: 兼容旧调用的默认共用账号字面
 * - groupAccounts: 按「付款月 × 打款公司」分组独立指定收款账户和框架协议
 */
public record SettleBillGenerateRequest(String sup, String acct, List<GroupAccount> groupAccounts) {

    /** 单个待生成结算单分组的收款账户和框架协议选择 */
    public record GroupAccount(String payMonth, String payer, Long accountId, String acct, Long agreementId) {
    }
}