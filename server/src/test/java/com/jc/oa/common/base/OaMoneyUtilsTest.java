package com.jc.oa.common.base;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 全仓金额公共模块单测 (ADR 0005 边界算例, 与 Web/App biz/money.ts 同构):
 * 单次舍入单行算账、50/50 拆批、按百分比算金额、精确加减汇总与零容差比较、展示/回显口径。
 */
class OaMoneyUtilsTest {

    private static BigDecimal dec(String value) {
        return new BigDecimal(value);
    }

    private static OaMoneyUtils.LineInput auto(String qty, String price, Integer coef, String bonus) {
        return new OaMoneyUtils.LineInput(dec(qty), price == null ? null : dec(price), null, null,
                coef, bonus == null ? null : dec(bonus));
    }

    @Test
    void quantityTimesPriceKeepsFullPrecisionUntilCents() {
        OaMoneyUtils.LineCalc calc = OaMoneyUtils.settleLine(auto("1000", "0.0055", null, null));
        assertThat(calc.finalAmount()).isEqualByComparingTo("5.50");
        assertThat(calc.scaledRounded()).isEqualByComparingTo("5.50");
        assertThat(calc.rawProduct()).isEqualByComparingTo("5.50");
        assertThat(calc.basis().ruleVersion()).isEqualTo(OaMoneyUtils.RULE_VERSION);
        assertThat(calc.basis()).extracting(OaMoneyUtils.LineBasis::roundedAmount,
                OaMoneyUtils.LineBasis::finalAmount, OaMoneyUtils.LineBasis::manualOverride)
                .containsExactly("5.50", "5.50", false);
    }

    @Test
    void bothSidesShareSingleRoundingBeforeCoef() {
        // 客户侧与供应商侧同式: 未提前舍入乘积 × 系数 50% 后一次性 HALF_UP 到分
        OaMoneyUtils.LineCalc customerSide = OaMoneyUtils.settleLine(auto("1", "1.0050", 50, "0"));
        OaMoneyUtils.LineCalc supplierSide = OaMoneyUtils.settleLine(
                new OaMoneyUtils.LineInput(dec("1"), dec("1.0050"), null, false, 50, dec("0")));
        for (OaMoneyUtils.LineCalc calc : List.of(customerSide, supplierSide)) {
            assertThat(calc.rawProduct()).isEqualByComparingTo("1.0050");
            assertThat(calc.scaledPreRound()).isEqualByComparingTo("0.5025");
            assertThat(calc.scaledRounded()).isEqualByComparingTo("0.50");
            assertThat(calc.finalAmount()).isEqualByComparingTo("0.50");
            assertThat(calc.basis().scaledPreRound()).isEqualTo("0.5025");
            assertThat(calc.basis().roundedAmount()).isEqualTo("0.50");
        }
    }

    @Test
    void twoLinesAreRoundedPerLineThenSummed() {
        OaMoneyUtils.LineCalc first = OaMoneyUtils.settleLine(auto("1", "1.0050", 100, null));
        OaMoneyUtils.LineCalc second = OaMoneyUtils.settleLine(auto("1", "1.0050", 100, null));
        assertThat(first.finalAmount()).isEqualByComparingTo("1.01");
        assertThat(second.finalAmount()).isEqualByComparingTo("1.01");
        assertThat(OaMoneyUtils.sum(first.finalAmount(), second.finalAmount()))
                .isEqualByComparingTo("2.02");
    }

    @Test
    void manualOverrideAndNegativeBonusProduceBasis() {
        OaMoneyUtils.LineCalc calc = OaMoneyUtils.settleLine(new OaMoneyUtils.LineInput(
                dec("1"), dec("1.0000"), dec("10.01"), true, 50, dec("-0.20")));
        assertThat(calc.manualOverride()).isTrue();
        assertThat(calc.rawProduct()).isEqualByComparingTo("10.01");
        assertThat(calc.scaledPreRound()).isEqualByComparingTo("5.005");
        assertThat(calc.scaledRounded()).isEqualByComparingTo("5.01");
        assertThat(calc.finalAmount()).isEqualByComparingTo("4.81");
        assertThat(calc.basis().amountOverride()).isEqualTo("10.01");
        assertThat(calc.basis().manualAdjustment()).isEqualTo("-0.20");
        assertThat(calc.basis().finalAmount()).isEqualTo("4.81");
        // 奖惩本身也 HALF_UP 取分; 零数量含奖惩仍出最终金额
        OaMoneyUtils.LineCalc zeroQty = OaMoneyUtils.settleLine(auto("0", "60", null, "0.005"));
        assertThat(zeroQty.finalAmount()).isEqualByComparingTo("0.01");
        OaMoneyUtils.LineCalc negativeHalf = OaMoneyUtils.settleLine(auto("1", "1", 100, "-0.005"));
        assertThat(negativeHalf.bonus()).isEqualByComparingTo("-0.01");
        assertThat(negativeHalf.finalAmount()).isEqualByComparingTo("0.99");
    }

    @Test
    void splitHalfPutsOddCentIntoMidAndKeepsTotal() {
        OaMoneyUtils.HalfSplit odd = OaMoneyUtils.splitHalf(dec("100.01"));
        assertThat(odd.mid()).isEqualByComparingTo("50.01");
        assertThat(odd.end()).isEqualByComparingTo("50.00");
        assertThat(odd.mid().add(odd.end())).isEqualByComparingTo("100.01");
        OaMoneyUtils.HalfSplit even = OaMoneyUtils.splitHalf(dec("100.00"));
        assertThat(even.mid()).isEqualByComparingTo("50.00");
        assertThat(even.end()).isEqualByComparingTo("50.00");
    }

    @Test
    void pctAmountRoundsHalfUpToCents() {
        assertThat(OaMoneyUtils.pctAmount(dec("30"), dec("100000"))).isEqualByComparingTo("30000");
        assertThat(OaMoneyUtils.pctAmount(dec("33.3333"), dec("100000"))).isEqualByComparingTo("33333.30");
        assertThat(OaMoneyUtils.pctAmount(dec("50"), dec("1.01"))).isEqualByComparingTo("0.51");
    }

    @Test
    void sumSubtractAndZeroToleranceCompare() {
        assertThat(OaMoneyUtils.sum(dec("1.50"), dec("2.50"))).isEqualByComparingTo("4.00");
        assertThat(OaMoneyUtils.subtract(dec("100.00"), dec("99.99"))).isEqualByComparingTo("0.01");
        assertThat(OaMoneyUtils.diffCents(dec("100.00"), dec("99.99"))).isEqualByComparingTo("0.01");
        assertThat(OaMoneyUtils.sameAmount(dec("100.00"), dec("99.99"))).isFalse();
        // 入账前的分以下尾数不参与比较
        assertThat(OaMoneyUtils.diffCents(dec("100.004"), dec("100.00"))).isEqualByComparingTo("0.00");
        assertThat(OaMoneyUtils.sameAmount(dec("100.004"), dec("100.00"))).isTrue();
        assertThat(OaMoneyUtils.sameAmount(dec("100.005"), dec("100.00"))).isFalse();
    }

    @Test
    void priceDisplayEditEchoAndNullVersusZero() {
        assertThat(OaMoneyUtils.effectiveText(dec("1.50"))).isEqualTo("1.50");
        assertThat(OaMoneyUtils.effectiveText(dec("0.0055"))).isEqualTo("0.0055");
        assertThat(OaMoneyUtils.effectiveText(null)).isEmpty();
        assertThat(OaMoneyUtils.effectiveText(BigDecimal.ZERO)).isEqualTo("0.00");
        assertThat(OaMoneyUtils.decText(dec("1.5000"))).isEqualTo("1.5");
        assertThat(OaMoneyUtils.decText(dec("0.0055"))).isEqualTo("0.0055");
        assertThat(OaMoneyUtils.decText(null)).isEmpty();
        assertThat(OaMoneyUtils.moneyText(null)).isEqualTo("0.00");
        assertThat(OaMoneyUtils.wanToYuan(dec("1.50"))).isEqualByComparingTo("15000.00");
    }
}
