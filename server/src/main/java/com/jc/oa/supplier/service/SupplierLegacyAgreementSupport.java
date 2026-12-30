package com.jc.oa.supplier.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.supplier.SupplierConstants;
import com.jc.oa.supplier.SupplierErrorCode;
import com.jc.oa.supplier.dto.SupplierProfileRequest;
import com.jc.oa.supplier.dto.SupplierProfileRequest.Agreement;
import com.jc.oa.supplier.entity.SupFrameworkAgreementEntity;
import com.jc.oa.supplier.entity.SupSupplierEntity;
import com.jc.oa.supplier.mapping.SupplierMapping;
import com.jc.oa.supplier.service.SupplierAgreementValidator.Row;
import java.util.ArrayList;
import java.util.List;

final class SupplierLegacyAgreementSupport {

    private SupplierLegacyAgreementSupport() {
    }

    static List<Agreement> requested(SupSupplierEntity supplier, SupplierProfileRequest payload,
            List<SupplierField> fields, List<SupFrameworkAgreementEntity> existing) {
        SupplierField changedNo = field(fields, SupplierConstants.AGREEMENT_NO);
        SupplierField changedDate = field(fields, SupplierConstants.AGREEMENT_SIGNED_ON);
        if (changedNo == null && changedDate == null) {
            return null;
        }
        SupFrameworkAgreementEntity migrated = existing.stream()
                .filter(row -> Boolean.TRUE.equals(row.getLegacyOrigin())).findFirst().orElse(null);
        Row original = checkBase(supplier, changedNo, changedDate, migrated);
        String nextNo = changedNo == null ? original.no() : OaTexts.trim(payload.agreementNo());
        String nextDate = changedDate == null ? SupplierMapping.date(original.date())
                : OaTexts.trim(payload.agreementSignedOn());
        List<Agreement> target = new ArrayList<>();
        for (SupFrameworkAgreementEntity entity : existing) {
            if (entity != migrated) {
                target.add(Row.from(entity).asRequest());
            }
        }
        if (!nextNo.isEmpty() || !nextDate.isEmpty()) {
            target.add(new Agreement(original.id(), nextNo, nextDate, original.remark(), original.def()));
        }
        return target;
    }

    private static Row checkBase(SupSupplierEntity supplier, SupplierField no, SupplierField date,
            SupFrameworkAgreementEntity migrated) {
        if (migrated == null && (OaTexts.hasText(supplier.getAgreementNo())
                || supplier.getAgreementSignedOn() != null)) {
            throw SupplierErrorCode.AGREEMENT_CONFLICT.of();
        }
        Row before = migrated == null ? new Row(null, "", null, "", false) : Row.from(migrated);
        if ((no != null && !SupplierAgreementDiffSupport.display(before.no()).equals(no.from()))
                || (date != null && !SupplierAgreementDiffSupport.display(SupplierMapping.date(before.date())).equals(date.from()))) {
            throw SupplierErrorCode.AGREEMENT_CONFLICT.of();
        }
        return before;
    }

    private static SupplierField field(List<SupplierField> fields, String key) {
        return fields.stream().filter(field -> key.equals(field.k())).findFirst().orElse(null);
    }
}
