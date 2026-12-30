package com.jc.oa.supplier.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.web.BizException;
import com.jc.oa.supplier.SupplierConstants;
import com.jc.oa.supplier.SupplierErrorCode;
import com.jc.oa.supplier.dto.SupplierProfileRequest;
import com.jc.oa.supplier.dto.SupplierProfileRequest.Agreement;
import com.jc.oa.supplier.entity.SupFrameworkAgreementEntity;
import com.jc.oa.supplier.entity.SupSupplierEntity;
import com.jc.oa.supplier.factory.SupplierFrameworkAgreementFactory;
import com.jc.oa.supplier.mapper.SupFrameworkAgreementMapper;
import com.jc.oa.supplier.service.SupplierAgreementValidator.Row;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 只有供应商变更工单确认时写入协议。所有入口持有相同的供应商主档行锁。 */
@Service
@Transactional
@RequiredArgsConstructor
class SupplierAgreementWriteService {

    private final SupplierAgreementQuery query;
    private final SupplierAgreementValidator validator;
    private final SupFrameworkAgreementMapper mapper;
    private final SupplierFrameworkAgreementFactory factory;

    static boolean hasAgreementInput(SupplierProfileRequest payload) {
        return payload.agreements() != null || payload.agreementNo() != null || payload.agreementSignedOn() != null;
    }

    List<SupplierField> proposed(long supplierId, List<Agreement> requested) {
        if (requested == null) {
            return List.of();
        }
        List<SupFrameworkAgreementEntity> existing = query.rows(supplierId);
        return SupplierAgreementDiffSupport.diff(existing, validator.validate(supplierId, requested, existing));
    }

    List<SupplierField> confirm(SupSupplierEntity supplier, SupplierProfileRequest payload,
            List<SupplierField> approvedFields) {
        List<SupplierField> expected = approvedFields.stream()
                .filter(SupplierAgreementDiffSupport::isAgreementField).toList();
        if (payload.agreements() != null && expected.isEmpty()) {
            return approvedFields;
        }
        long supplierId = supplier.getId();
        List<SupFrameworkAgreementEntity> existing = query.rows(supplierId);
        boolean legacy = payload.agreements() == null;
        List<Agreement> requested = legacy
                ? SupplierLegacyAgreementSupport.requested(supplier, payload, approvedFields, existing)
                : payload.agreements();
        if (requested == null) {
            return approvedFields;
        }
        List<Row> target = validateAtReview(supplierId, requested, existing);
        List<SupplierField> actual = SupplierAgreementDiffSupport.diff(existing, target);
        if (!legacy && !actual.equals(expected)) {
            throw SupplierErrorCode.AGREEMENT_CONFLICT.of();
        }
        SupplierUniqueGuard.guard(() -> save(supplierId, existing, target, legacy));
        return legacy ? legacyLogFields(approvedFields, actual) : approvedFields;
    }

    private List<Row> validateAtReview(long supplierId, List<Agreement> requested,
            List<SupFrameworkAgreementEntity> existing) {
        try {
            return validator.validate(supplierId, requested, existing);
        } catch (BizException e) {
            throw SupplierErrorCode.AGREEMENT_CONFLICT.of();
        }
    }

    private static List<SupplierField> legacyLogFields(List<SupplierField> approvedFields, List<SupplierField> actual) {
        List<SupplierField> fields = new ArrayList<>(approvedFields.stream()
                .filter(field -> !SupplierConstants.AGREEMENT_NO.equals(field.k())
                        && !SupplierConstants.AGREEMENT_SIGNED_ON.equals(field.k())).toList());
        fields.addAll(actual);
        return fields;
    }

    private void save(long supplierId, List<SupFrameworkAgreementEntity> existing, List<Row> target, boolean legacy) {
        Map<Long, Row> byId = new LinkedHashMap<>();
        target.forEach(row -> byId.put(row.id(), row));
        for (SupFrameworkAgreementEntity entity : existing) {
            releaseChangedSlots(entity, byId.get(entity.getId()));
        }
        Map<Long, Row> old = new LinkedHashMap<>();
        existing.forEach(entity -> old.put(entity.getId(), Row.from(entity)));
        for (Row row : target) {
            if (row.id() == null) {
                mapper.insert(factory.create(supplierId, row.no(), row.date(), row.remark(), row.def(), legacy));
            } else if (!row.equals(old.get(row.id()))) {
                patch(row);
            }
        }
    }

    private void releaseChangedSlots(SupFrameworkAgreementEntity entity, Row after) {
        Row before = Row.from(entity);
        if (after == null) {
            mapper.deleteById(entity.getId());
            return;
        }
        boolean rename = !before.no().isEmpty() && !before.sameNumber(after);
        boolean unsetDefault = before.def() && !after.def();
        if (rename || unsetDefault) {
            mapper.update(null, Wrappers.<SupFrameworkAgreementEntity>lambdaUpdate()
                    .eq(SupFrameworkAgreementEntity::getId, before.id())
                    .set(rename, SupFrameworkAgreementEntity::getAgreementNo, null)
                    .set(unsetDefault, SupFrameworkAgreementEntity::getIsDefault, false));
        }
    }

    private void patch(Row row) {
        mapper.update(null, Wrappers.<SupFrameworkAgreementEntity>lambdaUpdate()
                .eq(SupFrameworkAgreementEntity::getId, row.id())
                .set(SupFrameworkAgreementEntity::getAgreementNo, OaTexts.blankToNull(row.no()))
                .set(SupFrameworkAgreementEntity::getSignedOn, row.date())
                .set(SupFrameworkAgreementEntity::getRemark, OaTexts.blankToNull(row.remark()))
                .set(SupFrameworkAgreementEntity::getIsDefault, row.def()));
    }
}
