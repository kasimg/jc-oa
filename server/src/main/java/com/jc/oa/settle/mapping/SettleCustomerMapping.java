package com.jc.oa.settle.mapping;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.entity.SettleCustomerLineEntity;
import com.jc.oa.settle.mapper.SettleProjectRefMapper;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 客户结算口径单源: 项目客户环节映射 (customer_stage_ids 优先, 老单选回落)、金额口径
 * (amount = round(qty×ar, 2, HALF_UP); ar null → 0) 与差额 HALF_UP 到分。
 */
public final class SettleCustomerMapping {

    private SettleCustomerMapping() {
    }

    /** 项目客户环节 id 有序数组: customer_stage_ids JSONB 数组优先, 空则回落老单选 customer_stage_id */
    public static List<String> customerStageIds(String json, Long legacyId) {
        List<String> out = new ArrayList<>();
        for (Object item : OaJsonb.readAnyList(json)) {
            String id = OaTexts.trim(OaTexts.text(item));
            if (!id.isEmpty() && !out.contains(id)) {
                out.add(id);
            }
        }
        if (out.isEmpty() && legacyId != null) {
            out.add(String.valueOf(legacyId));
        }
        return out;
    }

    /** 客户环节字典 (id → 行) */
    public static Map<Long, SettleProjectRefMapper.CustStageRef> stageDict(
            List<SettleProjectRefMapper.CustStageRef> rows) {
        Map<Long, SettleProjectRefMapper.CustStageRef> out = new LinkedHashMap<>();
        for (SettleProjectRefMapper.CustStageRef row : SettleMapping.safe(rows)) {
            if (row.csid() != null) {
                out.put(row.csid(), row);
            }
        }
        return out;
    }

    /** 客户环节字典行 → 执行环节有序数组 */
    public static List<String> stages(SettleProjectRefMapper.CustStageRef row) {
        return OaJsonb.readStrList(OaTexts.text(row.stages()));
    }

    /** 执行环节 → 所属客户环节 id (按项目所选客户环节块序; 存量重叠取首个) */
    public static Map<String, String> stageToCs(List<String> csIds,
            Map<Long, SettleProjectRefMapper.CustStageRef> dict) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String id : SettleMapping.safe(csIds)) {
            Long cid = OaTexts.longOr(id, null);
            SettleProjectRefMapper.CustStageRef row = cid == null ? null : dict.get(cid);
            if (row == null) {
                continue;
            }
            for (String stage : stages(row)) {
                out.putIfAbsent(stage, id);
            }
        }
        return out;
    }

    /** 客户环节名 (id 空/字典查无 → 未归类/空串) */
    public static String customerStageName(String csId, Map<Long, SettleProjectRefMapper.CustStageRef> dict) {
        if (!OaTexts.hasText(csId)) {
            return SettleConstants.UNCLASSIFIED;
        }
        Long cid = OaTexts.longOr(csId, null);
        SettleProjectRefMapper.CustStageRef row = cid == null ? null : dict.get(cid);
        return row == null ? EMPTY : OaTexts.text(row.name());
    }

    /** 客户结算行金额: ar null → 0; 否则 qty×ar HALF_UP 到分 (不提前舍入单价) */
    public static BigDecimal amount(BigDecimal qty, BigDecimal ar) {
        if (ar == null) {
            return BigDecimal.ZERO;
        }
        return com.jc.oa.common.base.OaMoneyUtils.customerLineAmount(qty, ar);
    }

    /** 系数归一: null → 100 (库内缺省) */
    public static int coefOf(Integer coef) {
        return coef == null ? 100 : coef;
    }

    /** 奖惩归一: null → 0.00 */
    public static BigDecimal bonusOf(BigDecimal bonus) {
        return com.jc.oa.common.base.OaMoneyUtils.cents(bonus);
    }

    /** 客户行乘系数后入账金额: ROUND(amount×coef/100, 2, HALF_UP) */
    public static BigDecimal scaled(BigDecimal amount, Integer coef) {
        return com.jc.oa.common.base.OaMoneyUtils.supplierScaled(amount, coefOf(coef));
    }

    /** 客户行系数前有效金额展示: 超两位保留完整精度并去库列补零 (1.0050→1.005), 否则两位小数 */
    public static String effectiveAmountText(BigDecimal value) {
        if (value == null) {
            return OaMoneyUtils.moneyText(null);
        }
        BigDecimal stripped = value.stripTrailingZeros();
        return stripped.scale() <= OaMoneyUtils.CENT_SCALE
                ? OaMoneyUtils.moneyText(value)
                : OaMoneyUtils.decText(stripped);
    }

    /** 客户行最终入账金额: 已落库 final_amount 优先 (规则升级不改写历史), 缺则按现行口径算 */
    public static BigDecimal finalAmount(com.jc.oa.settle.entity.SettleCustomerLineEntity line) {
        if (line == null) {
            return BigDecimal.ZERO;
        }
        if (line.getFinalAmount() != null) {
            return com.jc.oa.common.base.OaMoneyUtils.cents(line.getFinalAmount());
        }
        return com.jc.oa.common.base.OaMoneyUtils.lineFinal(scaled(line.getAmount(), line.getCoef()),
                bonusOf(line.getBonus()));
    }

    /** 计价行键 (单源口径, 2026-12-22): trim 后 5 字符串 JSON 数组串
     *  [customerStageId, type, unit, queue, pricingRemark] (空/null → "") */
    public static String pricingKey(String customerStageId, String type, String unit, String queue,
            String pricingRemark) {
        return OaJsonb.write(List.of(OaTexts.trim(OaTexts.text(customerStageId)),
                OaTexts.trim(OaTexts.text(type)), OaTexts.trim(OaTexts.text(unit)),
                OaTexts.trim(OaTexts.text(queue)), OaTexts.trim(OaTexts.text(pricingRemark))));
    }

    /** 客户结算明细行快照键: 有 pricingKey 用原键 (不改写历史条件), 缺失回退 5 元组 */
    public static String pricingKeyOf(SettleCustomerLineEntity line) {
        if (line == null) {
            return pricingKey("", "", "", "", "");
        }
        if (OaTexts.hasText(line.getPricingKey())) {
            return line.getPricingKey();
        }
        return pricingKeyOfFields(line);
    }

    /** 客户结算明细行按条件字段重算 5 元组键 (存量空 pricingKey 回退) */
    public static String pricingKeyOfFields(SettleCustomerLineEntity line) {
        if (line == null) {
            return pricingKey("", "", "", "", "");
        }
        return pricingKey(line.getCustomerStageId(), line.getDataType(), line.getUnit(),
                line.getQueue(), line.getPricingRemark());
    }

    /** 客户侧计价组合行按 pricingKey 归并: 键序 = 首次出现, 值 = 组首行 (ar/stage/组合行快照取首行) */
    public static Map<String, SettleProjectRefMapper.CustComboRef> firstComboByKey(
            List<SettleProjectRefMapper.CustComboRef> combos, Map<String, String> stageToCs) {
        Map<String, SettleProjectRefMapper.CustComboRef> out = new LinkedHashMap<>();
        for (SettleProjectRefMapper.CustComboRef combo : SettleMapping.safe(combos)) {
            String csId = stageToCs.getOrDefault(OaTexts.text(combo.stage()), EMPTY);
            out.putIfAbsent(pricingKey(csId, combo.dataType(), combo.unit(), combo.queue(), combo.remark()),
                    combo);
        }
        return out;
    }

    /** 差额 (客户 − 供应商) HALF_UP 到分 */
    public static BigDecimal diff(BigDecimal customer, BigDecimal supplier) {
        return OaMoneyUtils.cents(OaTexts.nvl(customer).subtract(OaTexts.nvl(supplier)));
    }
}
