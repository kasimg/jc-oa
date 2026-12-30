package com.jc.oa.supplier.dto;

import java.util.List;

/** 供应商收款账户出参 (sup_bank_account 一对多; boundBills = 绑定该账户的未付清在用结算单号, 供门户锁核心四项)。 */
public record SupplierAccountView(Long id, String bank, String bankNo, String acct, String holder,
        boolean def, String remark, List<String> boundBills) {
}
