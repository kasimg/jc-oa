package com.jc.oa.common.base;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import java.math.BigDecimal;

/**
 * 全仓文本/金额兜底单点 : 各域散落的 nz/text/trim/blankToNull/nvl/firstNonBlank
 * 收拢为一份语义 —— null 出空串、去空白、空白出 null、金额 null 出 0; 编号定宽补零也在。
 * 新代码不得再私设同名小方法 ArchUnit 拦)。
 */
public final class OaTexts {

    private static final String ZERO = "0";

    private OaTexts() {
    }

    /** null → 空串 (展示/拼接兜底) */
    public static String text(String value) {
        return value == null ? EMPTY : value;
    }

    /** null → 空串, Object 出 toString (Map/JSON 取值兜底) */
    public static String text(Object value) {
        return value == null ? EMPTY : value.toString();
    }

    /** 类型守卫取串: 字符串原样, 其余 (含 null) → null (Map/JSON 行取值, 非串不吞成串) */
    public static String textOrNull(Object value) {
        return value instanceof String s ? s : null;
    }

    /** null → 空串, 再去首尾空白 (表单/留痕入参归一) */
    public static String trim(String value) {
        return value == null ? EMPTY : value.trim();
    }

    /** 空白 (含 null) → null, 其余去空白 (「空 = 没填」入库口径) */
    public static String blankToNull(String value) {
        String raw = trim(value);
        return raw.isEmpty() ? null : raw;
    }

    /** 金额兜底: null → 0 */
    public static BigDecimal nvl(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    /** 第一个非空非白的, 全空落第二候选 */
    public static String firstNonBlank(String first, String fallback) {
        return first != null && !first.isBlank() ? first : fallback;
    }

    /** 非空非白 (守卫谓词) */
    public static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    /** 序号左补零到定宽 (编号尾段); 超宽原样 */
    public static String pad(long value, int width) {
        String digits = Long.toString(value);
        return digits.length() >= width ? digits : ZERO.repeat(width - digits.length()).concat(digits);
    }

    /** 整数兜底解析: null/非法 → fallback (散落 parseInt-catch 收敛出口, 异常卫生刀; 原样解析不补 trim, 保 catch 语义) */
    public static Integer intOr(String value, Integer fallback) {
        if (value == null) {
            return fallback;
        }
        try {
            return Integer.valueOf(value);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /** 长整数兜底解析: null/非法 → fallback (同 intOr 口径) */
    public static Long longOr(String value, Long fallback) {
        if (value == null) {
            return fallback;
        }
        try {
            return Long.valueOf(value);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /** 请求侧数值归一: Number/数字字符串 → BigDecimal; "" / null → null (六域 Mapping 委托单源, PMD CPD 收编) */
    public static BigDecimal num(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof BigDecimal bd) {
            return bd;
        }
        if (value instanceof Number number) {
            return new BigDecimal(number.toString());
        }
        String raw = trim(value.toString());
        if (raw.isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(raw);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** 输出侧标度: BigDecimal → JSON number。整数出 Integer, 小数出 Double, null → 0 (六域 Mapping 委托单源; null 透传形留各域自持) */
    public static Object outNum(BigDecimal value) {
        if (value == null) {
            return 0;
        }
        BigDecimal stripped = value.stripTrailingZeros();
        if (stripped.scale() <= 0) {
            try {
                return stripped.intValueExact();
            } catch (ArithmeticException e) {
                return stripped.doubleValue();
            }
        }
        return stripped.doubleValue();
    }
}
