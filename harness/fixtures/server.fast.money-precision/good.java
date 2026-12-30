package com.jc.oa.settle.mapping;

import com.jc.oa.common.base.OaMoneyUtils;
import java.math.BigDecimal;

/** fixture good: 金额计算/舍入/输出统一经公共金额工具。 */
public class GoodFixture {
    public static String money(BigDecimal amount) {
        return OaMoneyUtils.moneyText(amount);
    }

    public static BigDecimal cents(BigDecimal amount) {
        return OaMoneyUtils.cents(amount);
    }

    public static Object price(BigDecimal price) {
        return OaMoneyUtils.decText(price);
    }
}
