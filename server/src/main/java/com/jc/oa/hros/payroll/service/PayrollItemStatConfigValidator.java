package com.jc.oa.hros.payroll.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.payroll.PayrollEngineConstants;
import com.jc.oa.hros.payroll.PayrollEngineErrorCode;
import com.jc.oa.hros.payroll.entity.PayrollItemEntity;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.service.support.PayrollItemCalcConfig;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 统计(合计)配置闸 (kind 13, 薪资统计列刀 V268; 自 PayrollItemValidator 拆出保 300 行线, 同比例×基数/
 * 考勤扣额两闸先例): 源项目去重保序且至少一个, 逐个须为未删 + 启用 + 非统计类型 + 非本项目 (禁嵌套一层);
 * 统计方式空折 SUM, 其余值拒 SAL-1117。错误出口同 SAL-1117。
 */
@Component
@RequiredArgsConstructor
public class PayrollItemStatConfigValidator {

    private final PayrollQueryService queryService;

    /** 非 kind 13 原样返回槽配置 (传了不生效, 同 v7/项目绑定价口径) */
    public PayrollItemCalcConfig mergeStatConfig(PayrollItemValueKindEnum kind, PayrollItemCalcConfig slot,
            Long selfId, List<Long> sourceIds, String op) {
        if (kind != PayrollItemValueKindEnum.STAT) {
            return slot;
        }
        List<Long> sources = sourceIds == null ? List.of() : sourceIds.stream().distinct().toList();
        if (sources.isEmpty()) {
            throw PayrollEngineErrorCode.ITEM_CONFIG_INVALID.of(PayrollEngineConstants.CONFIG_STAT_NEED_SOURCE);
        }
        sources.forEach(id -> checkStatSource(id, selfId));
        String rawOp = OaTexts.hasText(op) ? OaTexts.trim(op) : PayrollEngineConstants.STAT_OP_SUM;
        if (!PayrollEngineConstants.STAT_OP_SUM.equalsIgnoreCase(rawOp)) {
            throw PayrollEngineErrorCode.ITEM_CONFIG_INVALID.of(
                    String.format(PayrollEngineConstants.CONFIG_STAT_BAD_OP, rawOp));
        }
        return withStat(slot, sources, PayrollEngineConstants.STAT_OP_SUM);
    }

    /**
     * 生成闸 (SAL-1122, 月度单生成时唯一入口): 每个统计项的源项目须 ⊆ 本单模板现存项目
     * (停用不展开列 / 已删同属缺失 —— 引擎读不到列); 第一个缺即抛并指名。
     */
    public void checkStatSources(List<PayrollItemEntity> templateItems) {
        Set<Long> ids = templateItems.stream().map(PayrollItemEntity::getId).collect(Collectors.toSet());
        for (PayrollItemEntity item : templateItems) {
            if (PayrollItemValueKindEnum.ofCode(item.getValueKind()) != PayrollItemValueKindEnum.STAT) {
                continue;
            }
            for (Long sourceId : PayrollItemCalcConfig.read(item.getCalcConfig()).statSourceItemIds()) {
                if (!ids.contains(sourceId)) {
                    PayrollItemEntity source = queryService.findItemOrNull(sourceId);
                    throw PayrollEngineErrorCode.STAT_SOURCE_MISSING.of(OaTexts.text(item.getName()),
                            source == null ? OaTexts.text(sourceId) : source.getName());
                }
            }
        }
    }

    /** 统计源闸: 未删 + 启用 + 非统计类型 + 非本项目 (勿复用 checkBindable —— 它只认固定值应发) */
    private void checkStatSource(Long itemId, Long selfId) {
        PayrollItemEntity source = itemId == null ? null : queryService.findItemOrNull(itemId);
        boolean ok = source != null && !source.getId().equals(selfId)
                && Boolean.TRUE.equals(source.getEnabled())
                && PayrollItemValueKindEnum.ofCode(source.getValueKind()) != PayrollItemValueKindEnum.STAT;
        if (!ok) {
            throw PayrollEngineErrorCode.ITEM_CONFIG_INVALID.of(String.format(
                    PayrollEngineConstants.CONFIG_STAT_BAD_SOURCE,
                    source == null ? OaTexts.text(itemId) : source.getName()));
        }
    }

    /** 槽配置续填统计列两段 (其余段原样保留) */
    private static PayrollItemCalcConfig withStat(PayrollItemCalcConfig slot, List<Long> sources, String op) {
        return new PayrollItemCalcConfig(slot.dayWageBaseItemIds(), slot.fullAttendanceItemId(),
                slot.sickPercent(), slot.seniorityPerYear(), slot.otHourlyWage(),
                slot.projectId(), slot.projectCode(), slot.unitPrices(), slot.unitFixed(),
                slot.rateBaseItemId(), slot.rate(), slot.groupRates(),
                slot.hourWageBaseItemId(), sources, op);
    }
}
