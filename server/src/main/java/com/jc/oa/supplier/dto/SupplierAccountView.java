package com.jc.oa.supplier.dto;

/** 供应商银行账户出参 ({bank,bankNo,acct,holder,def}; acct 密文直出, 关系表首条+载体溢出合并)。 */
public record SupplierAccountView(String bank, String bankNo, String acct, String holder,
        boolean def) {
}
