package com.jc.oa.supplier.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.supplier.dto.SupplierAgreementView;
import com.jc.oa.supplier.entity.SupFrameworkAgreementEntity;
import com.jc.oa.supplier.mapper.SupFrameworkAgreementMapper;
import com.jc.oa.supplier.mapper.SupplierAgreementRefMapper;
import com.jc.oa.supplier.mapping.SupplierMapping;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class SupplierAgreementQuery {

    private final SupFrameworkAgreementMapper mapper;
    private final SupplierAgreementRefMapper refs;

    /** 成单入口在持有供应商主档行锁的事务中调用本方法。 */
    public List<Choice> availableForSettlement(long supplierId) {
        return rows(supplierId).stream()
                .filter(row -> OaTexts.hasText(row.getAgreementNo()) && row.getSignedOn() != null)
                .map(row -> new Choice(row.getId(), row.getAgreementNo(), row.getSignedOn(),
                        Boolean.TRUE.equals(row.getIsDefault())))
                .toList();
    }

    public record Choice(Long id, String agreementNo, LocalDate signedOn, boolean def) {
    }

    List<SupFrameworkAgreementEntity> rows(long supplierId) {
        return mapper.selectList(Wrappers.<SupFrameworkAgreementEntity>lambdaQuery()
                .eq(SupFrameworkAgreementEntity::getSupplierId, supplierId)
                .orderByAsc(SupFrameworkAgreementEntity::getId));
    }

    Map<Long, List<String>> boundBills(long supplierId) {
        Map<Long, List<String>> out = new LinkedHashMap<>();
        for (SupplierAgreementRefMapper.OpenBillRef ref : refs.openBills(supplierId)) {
            out.computeIfAbsent(ref.agreementId(), key -> new ArrayList<>()).add(ref.code());
        }
        return out;
    }

    List<SupplierAgreementView> views(long supplierId) {
        List<SupFrameworkAgreementEntity> rows = rows(supplierId);
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<Long, List<String>> bound = boundBills(supplierId);
        return rows.stream().map(row -> new SupplierAgreementView(row.getId(),
                OaTexts.text(row.getAgreementNo()), SupplierMapping.date(row.getSignedOn()),
                OaTexts.text(row.getRemark()), Boolean.TRUE.equals(row.getIsDefault()),
                bound.getOrDefault(row.getId(), List.of()))).toList();
    }
}
