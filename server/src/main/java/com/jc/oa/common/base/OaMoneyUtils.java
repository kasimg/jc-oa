package com.jc.oa.common.base;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 全仓金额十进制口径单点 (ADR 0005): 交易金额以人民币元为基础单位, 加减乘保留完整精度,
 * 入账节点按 HALF_UP 取到分; 接口以十进制字符串表达 (金额固定两位小数, 单价/数量省略无效尾零)。
 */
public final class OaMoneyUtils {

    /** 当前计算规则版本 (随规则升级递增; 落库到计算依据, 规则升级不改写历史已确认金额) */
    public static final String RULE_VERSION = "MONEY_RULE_V1";

    /** 入账金额标度: 分 */
    public static final int CENT_SCALE = 2;

    private static final BigDecimal HUNDRED = new BigDecimal(100);
    private static final BigDecimal TWO = new BigDecimal(2);

    private OaMoneyUtils() {
    }

    /** 金额舍入到分 (HALF_UP); null → 0.00 */
    public static BigDecimal cents(BigDecimal value) {
        return OaTexts.nvl(value).setScale(CENT_SCALE, RoundingMode.HALF_UP);
    }

    /** 金额接口/展示字符串: 固定两位小数 (null → "0.00") */
    public static String moneyText(BigDecimal value) {
        return cents(value).toPlainString();
    }

    /** 单价/数量字符串: 保留有效精度, 省略无效尾零; null → 空串 */
    public static String decText(BigDecimal value) {
        return value == null ? "" : value.stripTrailingZeros().toPlainString();
    }

    /** 计算依据用完整精度字符串: 保留运算标度 (如 1.0050); null → 空串 */
    public static String exactText(BigDecimal value) {
        return value == null ? "" : value.toPlainString();
    }

    /** 有效金额字符串: 需要超过两位小数保留完整精度 (如 1.0050), 否则按金额两位小数 */
    public static String effectiveText(BigDecimal value) {
        if (value == null) {
            return "";
        }
        return value.stripTrailingZeros().scale() <= CENT_SCALE ? moneyText(value) : exactText(value);
    }

    /** 乘法: 不提前舍入 */
    public static BigDecimal mul(BigDecimal left, BigDecimal right) {
        return OaTexts.nvl(left).multiply(OaTexts.nvl(right));
    }

    /** 客户结算行入账金额: ROUND(qty × ar, 2, HALF_UP) */
    public static BigDecimal customerLineAmount(BigDecimal qty, BigDecimal ar) {
        return cents(mul(qty, ar));
    }

    /** 供应商系数中间值: 有效金额 × 系数% (未舍入, 供计算依据留存) */
    public static BigDecimal scaledPreRound(BigDecimal effective, Integer coef) {
        int c = coef == null ? 100 : coef;
        return OaTexts.nvl(effective).multiply(BigDecimal.valueOf(c)).divide(HUNDRED);
    }

    /** 供应商乘系数后入账金额: HALF_UP 到分 */
    public static BigDecimal supplierScaled(BigDecimal effective, Integer coef) {
        return cents(scaledPreRound(effective, coef));
    }

    /** 供应商行最终入账金额: 系数后取分 + 奖惩 */
    public static BigDecimal lineFinal(BigDecimal scaledRounded, BigDecimal bonus) {
        return cents(scaledRounded).add(cents(bonus));
    }

    /** 以万元登记的资料字段换算为元 (参与交易计算前; 仅换算不改写原字段) */
    public static BigDecimal wanToYuan(BigDecimal amountWan) {
        return cents(OaTexts.nvl(amountWan).movePointRight(4));
    }

    /** 十进制精确汇总 (保留完整精度; null 按 0) */
    public static BigDecimal sum(BigDecimal... values) {
        BigDecimal total = BigDecimal.ZERO;
        for (BigDecimal value : values) {
            total = total.add(OaTexts.nvl(value));
        }
        return total;
    }

    /** 十进制精确相减 (保留完整精度; null 按 0) */
    public static BigDecimal subtract(BigDecimal minuend, BigDecimal subtrahend) {
        return OaTexts.nvl(minuend).subtract(OaTexts.nvl(subtrahend));
    }

    /** 入账到分后的差额: cents(left) - cents(right) */
    public static BigDecimal diffCents(BigDecimal left, BigDecimal right) {
        return cents(left).subtract(cents(right));
    }

    /** 对账零容差比较: 双方入账到分后相等 (分以下尾数不参与比较) */
    public static boolean sameAmount(BigDecimal left, BigDecimal right) {
        return diffCents(left, right).compareTo(BigDecimal.ZERO) == 0;
    }

    /** Excel 数值格边界: POI 只收 double, 金额写格统一经此转换 (业务域禁自行 doubleValue) */
    public static double excelNumber(Number value) {
        if (value == null) {
            return 0d;
        }
        if (value instanceof BigDecimal decimal) {
            return decimal.doubleValue();
        }
        return Double.parseDouble(value.toString());
    }

    /** 按百分比算金额: total × pct / 100, HALF_UP 到分 */
    public static BigDecimal pctAmount(BigDecimal pct, BigDecimal total) {
        return OaTexts.nvl(total).multiply(OaTexts.nvl(pct))
                .divide(HUNDRED, CENT_SCALE, RoundingMode.HALF_UP);
    }

    /** 50/50 拆批结果 (奇数分归月中批; mid + end 恒等于总额) */
    public record HalfSplit(BigDecimal mid, BigDecimal end) {
    }

    /** 50/50 拆批: mid = HALF_UP(total / 2, 2), end = total - mid (奇数分归月中批) */
    public static HalfSplit splitHalf(BigDecimal total) {
        BigDecimal totalCents = cents(total);
        BigDecimal mid = totalCents.divide(TWO, CENT_SCALE, RoundingMode.HALF_UP);
        return new HalfSplit(mid, totalCents.subtract(mid));
    }

    /** 单行算账输入: 数量、单价、手填金额、人工覆盖标记 (null = 按金额非空推断)、系数%、奖惩 */
    public record LineInput(BigDecimal qty, BigDecimal price, BigDecimal amount, Boolean amountEdited,
            Integer coef, BigDecimal bonus) {
    }

    /** 单行计算依据 (与结算 DTO 同字段; 不依赖域包, 由消费方映射) */
    public record LineBasis(String ruleVersion, String qty, String price, String amountOverride,
            Integer coef, String rawProduct, String scaledPreRound, String roundedAmount,
            boolean manualOverride, String manualAdjustment, String finalAmount) {
    }

    /** 单行算账结果 (含未舍入乘积、乘系数舍入前后、最终入账金额与计算依据) */
    public record LineCalc(BigDecimal qty, BigDecimal price, BigDecimal effective, BigDecimal bonus,
            int coef, boolean manualOverride, BigDecimal rawProduct, BigDecimal scaledPreRound,
            BigDecimal scaledRounded, BigDecimal finalAmount, LineBasis basis) {
    }

    /**
     * 单行统一算账 (客户结算与供应商结算共用): 未提前舍入的 qty×price 或手填覆盖额 → × coef/100
     * → 一次性 HALF_UP 到分 → + 经 HALF_UP 取分的奖惩; 产出计算依据与规则版本号。
     */
    public static LineCalc settleLine(LineInput input) {
        BigDecimal qty = OaTexts.nvl(input.qty());
        BigDecimal price = input.price();
        BigDecimal given = input.amount();
        boolean manual = given != null && !Boolean.FALSE.equals(input.amountEdited())
                && (price != null || Boolean.TRUE.equals(input.amountEdited()));
        BigDecimal rawProduct;
        BigDecimal effective;
        if (manual) {
            rawProduct = given;
            effective = given;
        } else if (price == null) {
            rawProduct = BigDecimal.ZERO;
            effective = BigDecimal.ZERO;
        } else {
            rawProduct = mul(qty, price);
            effective = rawProduct;
        }
        int coef = input.coef() == null ? 100 : input.coef();
        BigDecimal scaledRaw = scaledPreRound(effective, coef);
        BigDecimal scaledRounded = cents(scaledRaw);
        BigDecimal bonusCents = cents(input.bonus());
        BigDecimal finalAmount = lineFinal(scaledRounded, bonusCents);
        LineBasis basis = new LineBasis(RULE_VERSION,
                exactText(qty), price == null ? EMPTY : exactText(price),
                manual ? exactText(given) : null, Integer.valueOf(coef),
                exactText(rawProduct), exactText(scaledRaw), moneyText(scaledRounded),
                manual, moneyText(bonusCents), moneyText(finalAmount));
        return new LineCalc(qty, price, effective, bonusCents, coef, manual, rawProduct, scaledRaw,
                scaledRounded, finalAmount, basis);
    }
}
