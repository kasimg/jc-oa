package com.jc.oa.supplier.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.supplier.SupplierErrorCode;
import com.jc.oa.supplier.dto.SupplierProfileRequest.Agreement;
import com.jc.oa.supplier.entity.SupFrameworkAgreementEntity;
import com.jc.oa.supplier.mapper.SupFrameworkAgreementMapper;
import com.jc.oa.supplier.mapping.SupplierMapping;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 协议清单提交和确认共用的写校验。调用方已锁定供应商主档。 */
@Component
@RequiredArgsConstructor
class SupplierAgreementValidator {

    private static final int MAX_AGREEMENTS = 20;
    private static final int MAX_NUMBER_LENGTH = 64;
    private static final int MAX_REMARK_LENGTH = 200;

    private final SupFrameworkAgreementMapper mapper;
    private final SupplierAgreementQuery query;

    List<Row> validate(long supplierId, List<Agreement> requested,
            List<SupFrameworkAgreementEntity> existing) {
        if (requested.size() > MAX_AGREEMENTS) {
            throw SupplierErrorCode.AGREEMENT_MAX_LIMIT.of(MAX_AGREEMENTS);
        }
        Map<Long, Row> old = new LinkedHashMap<>();
        existing.forEach(row -> old.put(row.getId(), Row.from(row)));
        Set<Long> ids = new HashSet<>();
        Set<String> numbers = new HashSet<>();
        List<Row> target = new ArrayList<>(requested.size());
        for (Agreement agreement : requested) {
            Row row = normalize(agreement, old, ids);
            if (!row.no().isEmpty() && !numbers.add(row.no())) {
                throw SupplierErrorCode.AGREEMENT_NO_EXISTS.of();
            }
            target.add(row);
        }
        if (!numbers.isEmpty() && mapper.exists(Wrappers.<SupFrameworkAgreementEntity>lambdaQuery()
                .ne(SupFrameworkAgreementEntity::getSupplierId, supplierId)
                .in(SupFrameworkAgreementEntity::getAgreementNo, numbers))) {
            throw SupplierErrorCode.AGREEMENT_NO_EXISTS.of();
        }
        checkBoundRows(old, target, query.boundBills(supplierId));
        return assignDefault(target);
    }

    private static Row normalize(Agreement agreement, Map<Long, Row> old, Set<Long> ids) {
        if (agreement == null) {
            throw SupplierErrorCode.AGREEMENT_FIELDS_INVALID.of();
        }
        Row before = old.get(agreement.id());
        if (agreement.id() != null && (before == null || !ids.add(agreement.id()))) {
            throw SupplierErrorCode.AGREEMENT_CONFLICT.of();
        }
        String no = OaTexts.trim(agreement.agreementNo());
        String remark = OaTexts.trim(agreement.remark());
        String rawDate = OaTexts.trim(agreement.signedOn());
        LocalDate date = SupplierMapping.parseDate(rawDate);
        Row row = new Row(agreement.id(), no, date, remark, Boolean.TRUE.equals(agreement.def()));
        if ((!rawDate.isEmpty() && date == null) || no.length() > MAX_NUMBER_LENGTH
                || remark.length() > MAX_REMARK_LENGTH) {
            throw SupplierErrorCode.AGREEMENT_FIELDS_INVALID.of();
        }
        if (!row.complete() && !row.equals(before)) {
            throw SupplierErrorCode.AGREEMENT_FIELDS_INVALID.of();
        }
        if (date != null && date.isAfter(OaTime.today()) && !row.equals(before)) {
            throw SupplierErrorCode.AGREEMENT_SIGNED_FUTURE.of();
        }
        return row;
    }

    private static void checkBoundRows(Map<Long, Row> old, List<Row> target, Map<Long, List<String>> bound) {
        Map<Long, Row> byId = new LinkedHashMap<>();
        target.forEach(row -> byId.put(row.id(), row));
        for (Map.Entry<Long, List<String>> ref : bound.entrySet()) {
            Row before = old.get(ref.getKey());
            Row after = byId.get(ref.getKey());
            // 历史同号旧单允许为档案补填一次缺失的日期，单据快照保持原样。
            if (before != null && (after == null || !before.no().equals(after.no())
                    || (before.date() != null && !before.date().equals(after.date())))) {
                throw SupplierErrorCode.AGREEMENT_BOUND.of(String.join("、", ref.getValue()));
            }
        }
    }

    private static List<Row> assignDefault(List<Row> rows) {
        List<Row> selected = rows.stream().filter(Row::def).toList();
        if (selected.size() > 1 || selected.stream().anyMatch(row -> !row.complete())) {
            throw SupplierErrorCode.AGREEMENT_DEFAULT_INVALID.of();
        }
        if (!selected.isEmpty()) {
            return rows;
        }
        // 原行 id 顺序优先，新行按本次提交顺序补位。
        Row first = rows.stream().filter(Row::complete)
                .min(Comparator.comparing(Row::id,
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .orElse(null);
        return rows.stream().map(row -> row == first ? row.asDefault() : row).toList();
    }

    record Row(Long id, String no, LocalDate date, String remark, boolean def) {

        static Row from(SupFrameworkAgreementEntity row) {
            return new Row(row.getId(), OaTexts.text(row.getAgreementNo()), row.getSignedOn(),
                    OaTexts.text(row.getRemark()), Boolean.TRUE.equals(row.getIsDefault()));
        }

        boolean complete() {
            return !no.isEmpty() && date != null;
        }

        Row asDefault() {
            return new Row(id, no, date, remark, true);
        }

        Agreement asRequest() {
            return new Agreement(id, no, SupplierMapping.date(date), remark, def);
        }

        boolean sameNumber(Row other) {
            return other != null && Objects.equals(no, other.no);
        }
    }
}
