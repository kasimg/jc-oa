package com.jc.oa.supplier.factory;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.supplier.entity.SupFrameworkAgreementEntity;
import java.time.LocalDate;
import org.springframework.stereotype.Component;

@Component
public class SupplierFrameworkAgreementFactory {

    public SupFrameworkAgreementEntity create(long supplierId, String no, LocalDate date,
            String remark, boolean def, boolean legacy) {
        SupFrameworkAgreementEntity row = new SupFrameworkAgreementEntity();
        row.setSupplierId(supplierId);
        row.setAgreementNo(OaTexts.blankToNull(no));
        row.setSignedOn(date);
        row.setRemark(OaTexts.blankToNull(remark));
        row.setIsDefault(def);
        row.setLegacyOrigin(legacy);
        return row;
    }
}
