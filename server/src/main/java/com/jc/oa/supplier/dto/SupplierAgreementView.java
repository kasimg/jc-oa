package com.jc.oa.supplier.dto;

import java.util.List;

/** 生效的档案协议，含限制删改的未付清结算单号。 */
public record SupplierAgreementView(Long id, String agreementNo, String signedOn,
        String remark, boolean def, List<String> boundBills) {
}
