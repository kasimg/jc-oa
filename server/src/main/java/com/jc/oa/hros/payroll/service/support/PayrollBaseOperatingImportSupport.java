package com.jc.oa.hros.payroll.service.support;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.sheet.SheetTextUtils;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.payroll.mapper.PayrollEmployeeRefMapper.BaseEmpRow;
import com.jc.oa.hros.payroll.service.PayrollBaseOperatingValidator;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 基地薪酬导入纯函数辅助件 (V463 ticket 07): 员工索引匹配与金额网格解析。
 */
public final class PayrollBaseOperatingImportSupport {

    private PayrollBaseOperatingImportSupport() {
    }

    /** 解析后的单列金额 (具名 record 替代 Map 出参) */
    public record MoneyCell<K>(K key, BigDecimal amount) {}

    /** 批量解析行内各金额列 (空单元格跳过; 非法金额记错行返回 null) */
    public static <K> List<MoneyCell<K>> readMoneyCells(List<String> row, Map<Integer, K> cols,
            Map<Integer, String> colLabels, int lineNo, List<String> errors,
            PayrollBaseOperatingValidator validator) {
        List<MoneyCell<K>> values = new ArrayList<>();
        boolean valid = true;
        for (Map.Entry<Integer, K> entry : cols.entrySet()) {
            String raw = SheetTextUtils.value(row, entry.getKey());
            if (!OaTexts.hasText(raw)) {
                continue;
            }
            BigDecimal amount = validator.parseMoneyOrNull(raw);
            if (amount == null) {
                String label = colLabels.getOrDefault(entry.getKey(), "");
                errors.add(validator.lineError(lineNo, label + "金额「" + raw + "」不合法"));
                valid = false;
                continue;
            }
            values.add(new MoneyCell<>(entry.getValue(), amount));
        }
        return valid ? values : null;
    }

    /** 按员工ID / 工号 / 唯一姓名匹配基地员工 */
    public static final class EmpIndex {
        private final Map<Long, BaseEmpRow> byId = new LinkedHashMap<>();
        private final Map<String, BaseEmpRow> byEmpNo = new LinkedHashMap<>();
        private final Map<String, List<BaseEmpRow>> byName = new LinkedHashMap<>();

        public static EmpIndex of(List<BaseEmpRow> rows) {
            EmpIndex idx = new EmpIndex();
            for (BaseEmpRow r : rows) {
                idx.byId.put(r.employeeId(), r);
                if (OaTexts.hasText(r.empNo())) {
                    idx.byEmpNo.putIfAbsent(OaTexts.trim(r.empNo()), r);
                }
                if (OaTexts.hasText(r.empName())) {
                    idx.byName.computeIfAbsent(OaTexts.trim(r.empName()), k -> new ArrayList<>()).add(r);
                }
            }
            return idx;
        }

        public BaseEmpRow byId(long id) {
            return byId.get(id);
        }

        public BaseEmpRow resolve(String rawId, String rawNo, String rawName) {
            BaseEmpRow byNumericId = resolveById(rawId);
            if (byNumericId != null) {
                return byNumericId;
            }
            if (OaTexts.hasText(rawNo)) {
                BaseEmpRow hit = byEmpNo.get(OaTexts.trim(rawNo));
                if (hit != null) {
                    return hit;
                }
            }
            if (OaTexts.hasText(rawName)) {
                List<BaseEmpRow> hits = byName.getOrDefault(OaTexts.trim(rawName), List.of());
                return hits.size() == 1 ? hits.get(0) : null;
            }
            return null;
        }

        private BaseEmpRow resolveById(String rawId) {
            Long parsed = OrgIdUtils.parseOrNull(rawId);
            return parsed == null ? null : byId.get(parsed);
        }
    }
}
