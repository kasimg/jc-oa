package com.jc.oa.settle.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.settle.dto.SettleCustomerSupplierLineView;
import com.jc.oa.settle.entity.SettleCustomerLineEntity;
import com.jc.oa.settle.mapping.SettleCustomerMapping;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 客户对账主行种子装配 (自 SettleCustomerViewAssembler 拆出守文件行数上限):
 * 已存快照按客户计价行归组汇总, 未录月按当前启用模板铺行; 模板未覆盖的历史/停用行也按计价行归组,
 * 同项多行汇总且其下执行成本只计一次。
 */
final class SettleCustomerSeedSupport {

    private SettleCustomerSeedSupport() {
    }

    /** 主行工作态 */
    static final class Seed {
        String id = "";
        String customerPricingId;
        String pricingKey;
        String customerStageId;
        String customerStageName;
        String stage;
        String type;
        String unit;
        String queue;
        String pricingRemark;
        String remark;
        String storedCalcBasis;
        String storedRuleVersion;
        BigDecimal ar;
        BigDecimal qty = BigDecimal.ZERO;
        BigDecimal amount = BigDecimal.ZERO;
        BigDecimal scaledSum = BigDecimal.ZERO;
        BigDecimal bonus = BigDecimal.ZERO;
        BigDecimal finalAmount = BigDecimal.ZERO;
        Integer coef = 100;
        boolean mixedCoef;
        boolean multiRow;
        final List<SettleCustomerSupplierLineView> settled = new ArrayList<>();
    }

    static List<Seed> seeds(List<SettleCustomerTemplateQuery.Row> templates,
            List<SettleCustomerLineEntity> storedRows, boolean exists) {
        List<Seed> out = new ArrayList<>();
        boolean[] used = new boolean[storedRows.size()];
        for (SettleCustomerTemplateQuery.Row tpl : templates) {
            List<SettleCustomerLineEntity> matched = matchStored(tpl, storedRows, used);
            if (!matched.isEmpty()) {
                out.add(seedFromStored(tpl, matched));
            } else if (!exists) {
                out.add(seedFromTemplate(tpl));
            }
        }
        appendLeftovers(out, storedRows, used);
        return out;
    }

    private static List<SettleCustomerLineEntity> matchStored(SettleCustomerTemplateQuery.Row tpl,
            List<SettleCustomerLineEntity> storedRows, boolean[] used) {
        List<SettleCustomerLineEntity> matched = new ArrayList<>();
        for (int i = 0; i < storedRows.size(); i++) {
            if (!used[i] && matches(tpl, storedRows.get(i))) {
                used[i] = true;
                matched.add(storedRows.get(i));
            }
        }
        return matched;
    }

    /** 模板未覆盖的历史/停用计价行也按客户计价行归组, 同项多行汇总且执行成本只计一次 */
    private static void appendLeftovers(List<Seed> out, List<SettleCustomerLineEntity> storedRows,
            boolean[] used) {
        Map<String, List<SettleCustomerLineEntity>> leftovers = new LinkedHashMap<>();
        for (int i = 0; i < storedRows.size(); i++) {
            if (!used[i]) {
                SettleCustomerLineEntity row = storedRows.get(i);
                leftovers.computeIfAbsent(leftoverKey(row), key -> new ArrayList<>()).add(row);
            }
        }
        for (List<SettleCustomerLineEntity> group : leftovers.values()) {
            out.add(seedFromStored(null, group));
        }
    }

    private static String leftoverKey(SettleCustomerLineEntity row) {
        if (row.getCustomerPricingId() != null) {
            return "id:" + row.getCustomerPricingId();
        }
        String key = OaTexts.blankToNull(row.getPricingKey());
        return "key:" + (key != null ? key : fallbackKey(row));
    }

    private static boolean matches(SettleCustomerTemplateQuery.Row tpl,
            SettleCustomerLineEntity stored) {
        if (tpl.customerPricingId() != null && stored.getCustomerPricingId() != null) {
            return tpl.customerPricingId().equals(stored.getCustomerPricingId());
        }
        String storedKey = OaTexts.blankToNull(stored.getPricingKey());
        if (storedKey != null && storedKey.equals(tpl.pricingKey())) {
            return true;
        }
        return stored.getCustomerPricingId() == null
                && fallbackKey(stored).equals(tpl.pricingKey());
    }

    private static String fallbackKey(SettleCustomerLineEntity row) {
        return SettleCustomerMapping.pricingKeyOfFields(row);
    }

    private static Seed seedFromTemplate(SettleCustomerTemplateQuery.Row tpl) {
        Seed seed = new Seed();
        seed.customerPricingId = tpl.customerPricingId() == null ? "" : String.valueOf(tpl.customerPricingId());
        seed.pricingKey = tpl.pricingKey();
        seed.customerStageId = tpl.customerStageId() == null ? "" : String.valueOf(tpl.customerStageId());
        seed.customerStageName = OaTexts.text(tpl.customerStageName());
        seed.stage = OaTexts.text(tpl.stage());
        seed.type = OaTexts.text(tpl.dataType());
        seed.unit = OaTexts.text(tpl.unit());
        seed.queue = OaTexts.text(tpl.queue());
        seed.pricingRemark = OaTexts.text(tpl.remark());
        seed.ar = tpl.arPrice();
        seed.remark = "";
        return seed;
    }

    private static Seed seedFromStored(SettleCustomerTemplateQuery.Row tpl, List<SettleCustomerLineEntity> rows) {
        SettleCustomerLineEntity first = rows.get(0);
        Seed seed = new Seed();
        seed.id = rows.size() == 1 && first.getId() != null ? String.valueOf(first.getId()) : "";
        seed.customerPricingId = first.getCustomerPricingId() != null ? String.valueOf(first.getCustomerPricingId())
                : (tpl != null && tpl.customerPricingId() != null ? String.valueOf(tpl.customerPricingId()) : "");
        seed.pricingKey = OaTexts.hasText(first.getPricingKey()) ? first.getPricingKey()
                : (tpl != null ? tpl.pricingKey() : fallbackKey(first));
        seed.customerStageId = OaTexts.text(first.getCustomerStageId());
        seed.customerStageName = OaTexts.text(first.getCustomerStageName());
        seed.stage = OaTexts.text(first.getStage());
        seed.type = OaTexts.text(first.getDataType());
        seed.unit = OaTexts.text(first.getUnit());
        seed.queue = OaTexts.text(first.getQueue());
        seed.pricingRemark = OaTexts.text(first.getPricingRemark());
        seed.ar = first.getArPrice();
        seed.remark = OaTexts.text(first.getRemark());
        seed.storedRuleVersion = first.getRuleVersion();
        accumulateRows(seed, rows, first);
        return seed;
    }

    private static void accumulateRows(Seed seed, List<SettleCustomerLineEntity> rows, SettleCustomerLineEntity first) {
        int firstCoef = SettleCustomerMapping.coefOf(first.getCoef());
        for (SettleCustomerLineEntity row : rows) {
            seed.mixedCoef |= SettleCustomerMapping.coefOf(row.getCoef()) != firstCoef;
            BigDecimal b = SettleCustomerMapping.bonusOf(row.getBonus());
            BigDecimal f = SettleCustomerMapping.finalAmount(row);
            seed.qty = seed.qty.add(OaTexts.nvl(row.getQty()));
            seed.amount = seed.amount.add(OaTexts.nvl(row.getAmount()));
            seed.scaledSum = seed.scaledSum.add(f.subtract(b));
            seed.bonus = seed.bonus.add(b);
            seed.finalAmount = seed.finalAmount.add(f);
        }
        seed.coef = seed.mixedCoef ? null : firstCoef;
        seed.multiRow = rows.size() > 1;
        seed.storedCalcBasis = rows.size() == 1 ? first.getCalcBasis() : null;
    }

    static Seed seedOf(List<Seed> seeds, SettleCustomerSupplierLineView line) {
        String cpId = OaTexts.blankToNull(line.customerPricingId());
        if (cpId != null) {
            for (Seed seed : seeds) {
                if (cpId.equals(seed.customerPricingId)) {
                    return seed;
                }
            }
        }
        for (Seed seed : seeds) {
            if (line.pricingKey().equals(seed.pricingKey)) {
                return seed;
            }
        }
        return null;
    }
}
