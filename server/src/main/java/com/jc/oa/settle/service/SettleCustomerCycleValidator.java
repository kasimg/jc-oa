package com.jc.oa.settle.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.mapping.SettleCustomerPeriodMapping;
import org.springframework.stereotype.Component;

/**
 * 项目结算周期值域闸 (STL-0057): 仅自然月/跨月区间/手动指定; 跨月缺省上月 21 日至本月 20 日,
 * 起止日须为 1~31。
 */
@Component
public class SettleCustomerCycleValidator {

    /** 项目结算周期归一结果 */
    public record CycleInput(String type, Integer startDay, Integer endDay) {
    }

    public CycleInput requireCycle(String type, Integer startDay, Integer endDay) {
        String raw = requireCycleType(type);
        if (!SettleCustomerPeriodMapping.CYCLE_CUSTOM.equals(raw)) {
            return new CycleInput(raw, null, null);
        }
        boolean bothBlank = startDay == null && endDay == null;
        Integer start = bothBlank ? Integer.valueOf(21) : startDay;
        Integer end = bothBlank ? Integer.valueOf(20) : endDay;
        requireCustomDays(start, end);
        return new CycleInput(raw, start, end);
    }

    private static String requireCycleType(String type) {
        String raw = OaTexts.trim(OaTexts.text(type));
        boolean known = SettleCustomerPeriodMapping.CYCLE_MONTHLY.equals(raw)
                || SettleCustomerPeriodMapping.CYCLE_CUSTOM.equals(raw)
                || SettleCustomerPeriodMapping.CYCLE_MANUAL.equals(raw);
        if (!known) {
            throw SettleErrorCode.CUSTOMER_CYCLE_INVALID.of("仅支持自然月、跨月区间或手动指定");
        }
        return raw;
    }

    private static void requireCustomDays(Integer startDay, Integer endDay) {
        if (startDay == null || endDay == null || startDay < 1 || startDay > 31 || endDay < 1 || endDay > 31) {
            throw SettleErrorCode.CUSTOMER_CYCLE_INVALID.of("自定义区间须填写 1~31 的起止日");
        }
    }
}
