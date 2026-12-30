package com.jc.oa.settle.dto;

import com.jc.oa.common.base.OaMoneyUtils;

/**
 * 金额计算依据 (ADR 0005): 关键公式留存计算输入、规则版本、舍入前后值、人工覆盖/调整与最终入账金额。
 * 所有金额/数量/单价以十进制字符串表达 (金额两位小数; 单价/数量省略无效尾零; 运算中间值保留完整标度)。
 *
 * @param ruleVersion     计算规则版本 (如 MONEY_RULE_V1 / LEGACY)
 * @param qty             数量输入
 * @param price           单价输入 (待定价为空串)
 * @param amountOverride  人工覆盖金额 (未覆盖为 null)
 * @param coef            系数 (%) (缺省 100)
 * @param rawProduct      未提前舍入的乘积 (或人工覆盖金额)
 * @param scaledPreRound  乘系数后、舍入前的中间值
 * @param roundedAmount   入账节点按 HALF_UP 舍入到分后的金额
 * @param manualOverride  是否采用人工覆盖金额
 * @param manualAdjustment 人工调整 (奖惩金额; 无则 "0.00")
 * @param finalAmount     最终入账金额 (含系数/人工调整)
 */
public record MoneyCalcBasisView(String ruleVersion, String qty, String price, String amountOverride,
        Integer coef, String rawProduct, String scaledPreRound, String roundedAmount,
        boolean manualOverride, String manualAdjustment, String finalAmount) {

    /** 公共金额工具计算依据 → 结算行计算依据 DTO */
    public static MoneyCalcBasisView of(OaMoneyUtils.LineBasis basis) {
        return new MoneyCalcBasisView(basis.ruleVersion(), basis.qty(), basis.price(),
                basis.amountOverride(), basis.coef(), basis.rawProduct(), basis.scaledPreRound(),
                basis.roundedAmount(), basis.manualOverride(), basis.manualAdjustment(),
                basis.finalAmount());
    }
}
