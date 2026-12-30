package com.jc.oa.supplier.service;

import com.jc.oa.supplier.entity.SupFrameworkAgreementEntity;
import com.jc.oa.supplier.mapping.SupplierMapping;
import com.jc.oa.supplier.service.SupplierAgreementValidator.Row;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

final class SupplierAgreementDiffSupport {

    private static final String PREFIX = "agreements.";
    static final String EMPTY_VALUE = "—";

    private SupplierAgreementDiffSupport() {
    }

    static boolean isAgreementField(SupplierField field) {
        return field.k() != null && field.k().startsWith(PREFIX);
    }

    static List<SupplierField> diff(List<SupFrameworkAgreementEntity> existing, List<Row> target) {
        Map<Long, Row> after = new LinkedHashMap<>();
        for (Row row : target) {
            if (row.id() != null) {
                after.put(row.id(), row);
            }
        }
        List<SupplierField> fields = new ArrayList<>();
        for (SupFrameworkAgreementEntity entity : existing) {
            Row before = Row.from(entity);
            Row row = after.get(before.id());
            if (row == null) {
                fields.add(new SupplierField(PREFIX + before.id() + ".removed",
                        "移除框架协议", summary(before), EMPTY_VALUE));
            } else {
                edited(fields, before, row);
            }
        }
        int added = 0;
        for (Row row : target) {
            if (row.id() == null) {
                fields.add(new SupplierField(PREFIX + "new." + ++added,
                        "新增框架协议", EMPTY_VALUE, summary(row)));
            }
        }
        return fields;
    }

    private static void edited(List<SupplierField> fields, Row before, Row after) {
        String key = PREFIX + before.id() + ".";
        String number = display(before.no());
        if (number.length() > 28) {
            number = number.substring(0, number.offsetByCodePoints(0, Math.min(28, number.codePointCount(0, number.length())))) + "…";
        }
        String label = "框架协议（" + number + "）";
        field(fields, key + "agreementNo", label + "编号", before.no(), after.no());
        field(fields, key + "signedOn", label + "签署日期",
                SupplierMapping.date(before.date()), SupplierMapping.date(after.date()));
        field(fields, key + "remark", label + "备注／用途", before.remark(), after.remark());
        field(fields, key + "def", label + "是否默认", yesNo(before.def()), yesNo(after.def()));
    }

    private static void field(List<SupplierField> fields, String key, String label, String before, String after) {
        if (!Objects.equals(before, after)) {
            fields.add(new SupplierField(key, label, display(before), display(after)));
        }
    }

    private static String summary(Row row) {
        return "编号 " + display(row.no()) + "，签署 " + display(SupplierMapping.date(row.date()))
                + "，备注／用途 " + display(row.remark()) + "，默认 " + yesNo(row.def());
    }

    static String display(String value) {
        return value == null || value.isEmpty() ? EMPTY_VALUE : value;
    }

    private static String yesNo(boolean value) {
        return value ? "是" : "否";
    }
}
