package com.jc.oa.project.service.support;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.project.ProjectConstants;
import com.jc.oa.project.ProjectErrorCode;
import com.jc.oa.project.dto.ProjectSaveRequest;
import com.jc.oa.project.entity.PrjPricingEntity;
import com.jc.oa.project.mapper.PrjDictRefMapper;
import com.jc.oa.project.mapping.PricingConfigMapping;
import com.jc.oa.project.mapping.ProjectMapping;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * 二级组合行装配小件: 因子值归一 / 组合唯一键 (因子 id:值 元组归一排序) / 模板因子集校验 /
 * 值域字典闸 (沿用 PRJ-0030 口径: 字典值集空放行)。
 */
public final class PricingComboSupport {

    /** 因子 code → 值域字典 code / 文案 (校验用轻量载体) */
    public record FactorMeta(String code, String label, String dictType) {
    }

    private PricingComboSupport() {
    }


    /** 组合行匹配: id 命中优先, 缺省按维度键 (因子元组 + 队列 + 备注); 无匹配 null */
    public static PrjPricingEntity matchExisting(ProjectSaveRequest.PricingCombo in,
            List<PrjPricingEntity> existing, String key) {
        Long id = parseId(in.id());
        for (PrjPricingEntity row : existing) {
            if (id != null && id.equals(row.getId())) {
                return row;
            }
        }
        for (PrjPricingEntity row : existing) {
            if (itemKey(row).equals(key)) {
                return row;
            }
        }
        return null;
    }

    /** 组合行因子元组是否与目标键不同 */
    public static boolean changedKey(PrjPricingEntity row, String key) {
        return !comboKey(PricingConfigMapping.parseVals(row.getFactorVals())).equals(key);
    }

    /** 组合行落因子值 + legacy 列回填 (data_type / unit 取自同值因子) */
    public static void applyVals(PrjPricingEntity row, Map<String, String> vals) {
        row.setFactorVals(ProjectMapping.toJson(vals));
        row.setDataType(legacyVal(vals, ProjectConstants.FACTOR_CODE_DATA_TYPE));
        row.setUnit(legacyVal(vals, ProjectConstants.FACTOR_CODE_UNIT));
    }

    /** 组合行已存在时的编辑面: est/ap/baseDone/doneManual/remark/ar/people/queue 缺失即保持原值 (null = 不改; '' = 清空) */
    public static void applyEdits(PrjPricingEntity row, ProjectSaveRequest.PricingCombo in) {
        if (in.est() != null) {
            row.setEstQty(numOrZero(in.est()));
        }
        if (in.ap() != null) {
            row.setApPrice(ProjectMapping.num(in.ap()));
        }
        if (in.baseDone() != null) {
            row.setBaseDone(numOrZero(in.baseDone()));
        }
        if (in.doneManual() != null) {
            row.setDoneManual(numOrZero(in.doneManual()));
        }
        if (in.remark() != null) {
            row.setRemark(OaTexts.blankToNull(in.remark()));
        }
        if (in.ar() != null) {
            row.setArPrice(ProjectMapping.num(in.ar()));
        }
        if (in.people() != null) {
            row.setSupplierHeadcount(in.people());
        }
        if (in.queue() != null) {
            row.setQueue(OaTexts.blankToNull(in.queue()));
        }
    }

    /** 组合行 done = base_done + done_manual (与日报解耦) */
    public static BigDecimal doneOf(PrjPricingEntity row) {
        BigDecimal base = row.getBaseDone() == null ? BigDecimal.ZERO : row.getBaseDone();
        BigDecimal manual = row.getDoneManual() == null ? BigDecimal.ZERO : row.getDoneManual();
        return base.add(manual);
    }

    /** 数值入参兜底 0 */
    public static BigDecimal numOrZero(Object value) {
        BigDecimal num = ProjectMapping.num(value);
        return num == null ? BigDecimal.ZERO : num;
    }

    /** id 串 → Long; 空/非法 → null */
    public static Long parseId(String raw) {
        String text = OaTexts.trim(raw);
        if (text.isEmpty()) {
            return null;
        }
        try {
            return Long.valueOf(text);
        } catch (NumberFormatException e) {
            return null; // swallow-ok: 非法 id 视同未带 id (按因子元组匹配已有行)
        }
    }

    /**
     * 组合业务唯一键: 因子 id:值 元组按因子 id 归一排序后拼接 (同键即同组合)。
     */
    public static String comboKey(Map<String, String> vals) {
        Map<String, String> sorted = new TreeMap<>(vals);
        List<String> pairs = new ArrayList<>();
        for (Map.Entry<String, String> e : sorted.entrySet()) {
            pairs.add(String.format(ProjectConstants.FMT_FACTOR_PAIR, e.getKey(), e.getValue()));
        }
        return String.join(ProjectConstants.SEP_BAR, pairs);
    }

    /**
     * 计价条目维度键 (判重 / 匹配 / 读聚合): 因子元组 + 队列 + 备注 (去首尾空格, 其余逐字);
     * JSON 数组编码防分隔符注入撞键。
     */
    public static String itemKey(Map<String, String> vals, String queue, String remark) {
        String q = OaTexts.trim(queue);
        String r = OaTexts.trim(remark);
        return ProjectMapping.toJson(List.of(comboKey(vals), q, r));
    }

    /** 实体行维度键 (缺因子 JSON 时回退 legacy data_type/unit 列) */
    public static String itemKey(PrjPricingEntity row) {
        Map<String, String> vals = PricingConfigMapping.parseVals(row.getFactorVals());
        if (vals.isEmpty()) {
            String dataType = OaTexts.text(row.getDataType());
            String unit = OaTexts.text(row.getUnit());
            if (!dataType.isEmpty()) {
                vals.put(ProjectConstants.FACTOR_CODE_DATA_TYPE, dataType);
            }
            if (!unit.isEmpty()) {
                vals.put(ProjectConstants.FACTOR_CODE_UNIT, unit);
            }
        }
        return itemKey(vals, row.getQueue(), row.getRemark());
    }

    /** 旧列回填值 (data_type / unit 因子): 没有该因子出空串 */
    public static String legacyVal(Map<String, String> vals, String factorCode) {
        String value = vals.get(factorCode);
        return value == null ? OaConstants.EMPTY : value;
    }

    /** 组合因子集与模板一致: 缺因子/多因子 → PRJ-0046 */
    public static void assertValsInTemplate(Map<String, String> vals, List<String> factorCodes,
            String templateName) {
        List<String> missing = new ArrayList<>();
        for (String code : factorCodes) {
            if (!vals.containsKey(code)) {
                missing.add(code);
            }
        }
        List<String> extra = new ArrayList<>();
        for (String key : vals.keySet()) {
            if (!factorCodes.contains(key)) {
                extra.add(key);
            }
        }
        if (!missing.isEmpty() || !extra.isEmpty()) {
            throw ProjectErrorCode.COMBO_TEMPLATE_MISMATCH.of(templateName,
                    detail(missing, extra));
        }
    }

    private static String detail(List<String> missing, List<String> extra) {
        List<String> parts = new ArrayList<>();
        if (!missing.isEmpty()) {
            parts.add(ProjectConstants.LABEL_FACTOR_MISSING
                    + String.join(ProjectConstants.SEP_DUNHAO, missing));
        }
        if (!extra.isEmpty()) {
            parts.add(ProjectConstants.LABEL_FACTOR_EXTRA
                    + String.join(ProjectConstants.SEP_DUNHAO, extra));
        }
        return String.join(ProjectConstants.SEP_SEMI, parts);
    }

    /** 组合因子值 ⊆ 各因子值域字典 (字典空放行, 同 PRJ-0030 口径) */
    public static void assertValsInDict(PrjDictRefMapper dictMapper, Map<String, String> vals,
            Map<String, FactorMeta> factors) {
        for (Map.Entry<String, String> e : vals.entrySet()) {
            FactorMeta meta = factors.get(e.getKey());
            if (meta == null) {
                continue;
            }
            Set<String> allowed = PricingConfigSupport.dictValues(dictMapper, meta.dictType());
            if (allowed.isEmpty() || allowed.contains(e.getValue())) {
                continue;
            }
            throw ProjectErrorCode.COMBO_VALUE_IN_DICT.of(meta.label(), e.getValue());
        }
    }
}
