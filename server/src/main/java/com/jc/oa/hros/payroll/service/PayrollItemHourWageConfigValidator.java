package com.jc.oa.hros.payroll.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.payroll.PayrollEngineConstants;
import com.jc.oa.hros.payroll.PayrollEngineErrorCode;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.service.support.PayrollItemCalcConfig;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 1c 刀 V250 计时工资时薪绑定闸 (自 PayrollItemDeductConfigValidator 收窄 —— 考勤扣额参数段随
 * V283 老规则退役删除, 本闸只剩计时工资): 时薪绑定必选且须为启用中的固定值应发项目 (非本项目)。
 * 错误出口同 SAL-1117。
 */
@Component
@RequiredArgsConstructor
public class PayrollItemHourWageConfigValidator {

    private final PayrollItemValidator itemValidator;

    /** 非 kind 12 原样返回槽配置 (传了不生效, 同 v7/比例×基数口径) */
    public PayrollItemCalcConfig merge(PayrollItemValueKindEnum kind, PayrollItemCalcConfig slot, Long selfId,
            String hourWageBaseItemId) {
        if (kind != PayrollItemValueKindEnum.TIMED_WAGE) {
            return slot;
        }
        if (!OaTexts.hasText(hourWageBaseItemId)) {
            throw PayrollEngineErrorCode.ITEM_CONFIG_INVALID.of(
                    PayrollEngineConstants.CONFIG_HOUR_WAGE_NEED_BASE);
        }
        Long baseItemId = Long.valueOf(OaTexts.trim(hourWageBaseItemId));
        itemValidator.checkBindable(baseItemId, selfId);
        return new PayrollItemCalcConfig(slot.dayWageBaseItemIds(), slot.fullAttendanceItemId(),
                slot.sickPercent(), slot.seniorityPerYear(), slot.otHourlyWage(),
                slot.projectId(), slot.projectCode(), slot.unitPrices(), slot.unitFixed(),
                slot.rateBaseItemId(), slot.rate(), slot.groupRates(), baseItemId);
    }
}
