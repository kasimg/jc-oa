package com.jc.oa.hros.payroll.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.payroll.PayrollEngineConstants;
import com.jc.oa.hros.payroll.PayrollEngineErrorCode;
import com.jc.oa.hros.payroll.dto.PayrollItemSaveRequest;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.service.support.PayrollItemCalcConfig;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 比例×基数配置闸 (kind 11, 1a 刀 V248 五险并入薪资项目; 自 PayrollItemValidator 拆出保 300 行线):
 * 基数项目必选且须为启用中的固定值应发项目 (非本项目); 比例必填且落 [0,1];
 * 按组覆写逐行同值域 + 同组拒重 + 组须存在。错误出口同 SAL-1117。
 */
@Component
@RequiredArgsConstructor
public class PayrollItemRateConfigValidator {

    private final PayrollItemValidator itemValidator;
    private final PayrollQueryService queryService;

    /** 非 kind 11 原样返回槽配置 (传了不生效, 同 v7/项目绑定价口径) */
    public PayrollItemCalcConfig merge(PayrollItemValueKindEnum kind, PayrollItemCalcConfig slot,
            Long selfId, String rateBaseItemId, String rate,
            List<PayrollItemSaveRequest.GroupRateParam> groupRates) {
        if (kind != PayrollItemValueKindEnum.RATE_BASE) {
            return slot;
        }
        Long baseItemId = requireBase(rateBaseItemId, selfId);
        BigDecimal defaultRate = rateParam(rate);
        if (defaultRate == null) {
            throw PayrollEngineErrorCode.ITEM_CONFIG_INVALID.of(PayrollEngineConstants.CONFIG_RATE_NEED_RATE);
        }
        return new PayrollItemCalcConfig(slot.dayWageBaseItemIds(), slot.fullAttendanceItemId(),
                slot.sickPercent(), slot.seniorityPerYear(), slot.otHourlyWage(),
                slot.projectId(), slot.projectCode(), slot.unitPrices(), slot.unitFixed(),
                baseItemId, defaultRate, overrides(groupRates), slot.hourWageBaseItemId());
    }

    /** 基数项目必选 + 可绑定 */
    private Long requireBase(String rateBaseItemId, Long selfId) {
        if (!OaTexts.hasText(rateBaseItemId)) {
            throw PayrollEngineErrorCode.ITEM_CONFIG_INVALID.of(PayrollEngineConstants.CONFIG_RATE_NEED_BASE);
        }
        Long baseItemId = Long.valueOf(OaTexts.trim(rateBaseItemId));
        itemValidator.checkBindable(baseItemId, selfId);
        return baseItemId;
    }

    /** 按组覆写行: 组 id 必填/存在 + 同组拒重 + 比例值域 */
    private List<PayrollItemCalcConfig.GroupRate> overrides(
            List<PayrollItemSaveRequest.GroupRateParam> groupRates) {
        List<PayrollItemCalcConfig.GroupRate> out = new ArrayList<>();
        Set<Long> groups = new LinkedHashSet<>();
        if (groupRates == null) {
            return out;
        }
        for (PayrollItemSaveRequest.GroupRateParam row : groupRates) {
            Long groupId = OaTexts.hasText(row.groupId()) ? Long.valueOf(OaTexts.trim(row.groupId())) : null;
            if (groupId == null || !groups.add(groupId)) {
                throw PayrollEngineErrorCode.ITEM_CONFIG_INVALID.of(PayrollEngineConstants.CONFIG_RATE_DUP_GROUP);
            }
            if (queryService.findGroupOrNull(groupId) == null) {
                throw PayrollEngineErrorCode.ITEM_CONFIG_INVALID.of(
                        String.format(PayrollEngineConstants.CONFIG_BAD_RATE_GROUP, String.valueOf(groupId)));
            }
            out.add(new PayrollItemCalcConfig.GroupRate(groupId, rateParam(row.rate())));
        }
        return out;
    }

    /** 比例串 → [0,1] 内 4 位小数 (空折 null; 脏串/越界 SAL-1117 人话) */
    private static BigDecimal rateParam(String raw) {
        if (!OaTexts.hasText(raw)) {
            return null;
        }
        BigDecimal value;
        try {
            value = new BigDecimal(OaTexts.trim(raw));
        } catch (NumberFormatException e) {
            throw PayrollEngineErrorCode.ITEM_CONFIG_INVALID.of(raw);
        }
        if (value.signum() < 0 || value.compareTo(BigDecimal.ONE) > 0) {
            throw PayrollEngineErrorCode.ITEM_CONFIG_INVALID.of(
                    String.format(PayrollEngineConstants.CONFIG_BAD_RATE, value.toPlainString()));
        }
        return value.setScale(4, RoundingMode.HALF_UP);
    }
}
