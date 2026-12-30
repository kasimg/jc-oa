package com.jc.oa.settle.mapping;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** fixture bad: 业务域直调 setScale / doubleValue / Double 输出 —— 应被拦截。 */
public class BadFixture {
    public static BigDecimal scale(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP);
    }

    public static double leak(BigDecimal amount) {
        return amount.doubleValue();
    }

    public static Double leakBoxed(BigDecimal amount) {
        return Double.valueOf(amount.toString());
    }
}
