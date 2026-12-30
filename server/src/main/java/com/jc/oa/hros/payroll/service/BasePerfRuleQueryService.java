package com.jc.oa.hros.payroll.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.payroll.dto.BasePerfRuleLogView;
import com.jc.oa.hros.payroll.dto.BasePerfRuleView;
import com.jc.oa.hros.payroll.entity.BasePerfRuleEntity;
import com.jc.oa.hros.payroll.entity.BasePerfRuleLogEntity;
import com.jc.oa.hros.payroll.mapper.BasePerfRuleLogMapper;
import com.jc.oa.hros.payroll.mapper.BasePerfRuleMapper;
import com.jc.oa.hros.payroll.mapper.PayrollBasePerfRefMapper;
import com.jc.oa.hros.payroll.mapper.PayrollBasePerfRefMapper.PricingDetailRow;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地项目绩效规则只读查询服务 (V465 ticket 08).
 */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class BasePerfRuleQueryService {

    private static final String CYCLE_DAILY_TEXT = "按日";
    private static final String CYCLE_MONTHLY_TEXT = "按月";
    private static final String ACTION_CREATE_TEXT = "新建规则";
    private static final String ACTION_UPDATE_TEXT = "修改规则";
    private static final String ACTION_DELETE_TEXT = "删除规则";

    private final BasePerfRuleMapper ruleMapper;
    private final BasePerfRuleLogMapper ruleLogMapper;
    private final PayrollBasePerfRefMapper perfRefMapper;

    public List<BasePerfRuleView> listRules(long baseId, String keyword) {
        List<PricingDetailRow> mounted = perfRefMapper.mountedPricingDetails(baseId);
        List<BasePerfRuleEntity> rules = ruleMapper.selectList(Wrappers.<BasePerfRuleEntity>lambdaQuery()
                .eq(BasePerfRuleEntity::getBaseId, baseId)
                .orderByAsc(BasePerfRuleEntity::getId));
        Map<Long, BasePerfRuleEntity> ruleByDetail = rules.stream()
                .collect(Collectors.toMap(BasePerfRuleEntity::getPricingDetailId, r -> r, (a, b) -> a));
        Map<Long, PricingDetailRow> detailMap = new LinkedHashMap<>();
        Set<Long> mountedIds = new LinkedHashSet<>();
        for (PricingDetailRow d : mounted) {
            detailMap.put(d.pricingDetailId(), d);
            mountedIds.add(d.pricingDetailId());
        }
        loadExtraRuleDetails(rules, detailMap);

        List<BasePerfRuleView> out = new ArrayList<>();
        for (PricingDetailRow d : mounted) {
            out.add(buildRuleView(d, ruleByDetail.get(d.pricingDetailId()), true));
        }
        for (BasePerfRuleEntity r : rules) {
            if (!mountedIds.contains(r.getPricingDetailId())) {
                out.add(buildRuleView(detailMap.get(r.getPricingDetailId()), r, false));
            }
        }
        String needle = OaTexts.blankToNull(OaTexts.trim(keyword));
        if (needle == null) {
            return out;
        }
        String lower = needle.toLowerCase(Locale.ROOT);
        return out.stream().filter(v -> matchesKeyword(v, lower)).toList();
    }

    public List<BasePerfRuleLogView> listLogs(long baseId, Long pricingDetailId) {
        List<BasePerfRuleLogEntity> logs = ruleLogMapper.selectList(Wrappers.<BasePerfRuleLogEntity>lambdaQuery()
                .eq(BasePerfRuleLogEntity::getBaseId, baseId)
                .eq(pricingDetailId != null, BasePerfRuleLogEntity::getPricingDetailId, pricingDetailId)
                .orderByDesc(BasePerfRuleLogEntity::getId));
        if (logs.isEmpty()) {
            return List.of();
        }
        Set<Long> detailIds = logs.stream().map(BasePerfRuleLogEntity::getPricingDetailId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Map<Long, PricingDetailRow> detailMap = perfRefMapper.pricingDetailsByIds(detailIds).stream()
                .collect(Collectors.toMap(PricingDetailRow::pricingDetailId, d -> d, (a, b) -> a));
        return logs.stream().map(l -> toLogView(l, detailMap.get(l.getPricingDetailId()))).toList();
    }

    static BasePerfRuleView buildRuleView(PricingDetailRow detail, BasePerfRuleEntity rule, boolean mounted) {
        PricingDetailRow d = detail != null ? detail
                : new PricingDetailRow(rule.getPricingDetailId(), 0L, OaConstants.EMPTY, OaConstants.EMPTY,
                        OaConstants.EMPTY, OaConstants.EMPTY, OaConstants.EMPTY, OaConstants.EMPTY, false, null);
        if (rule == null) {
            return new BasePerfRuleView(null, d.pricingDetailId(), d.projectId(),
                    OaTexts.text(d.projectCode()), OaTexts.text(d.projectName()),
                    OaTexts.text(d.stage()), OaTexts.text(d.dataType()),
                    OaTexts.text(d.unit()), OaTexts.text(d.queue()),
                    d.disabled(), mounted, d.baseApPrice(), false,
                    null, OaConstants.EMPTY, null, null, null, null, OaConstants.EMPTY, OaConstants.EMPTY);
        }
        String updatedAt = rule.getUpdatedAt() == null ? OaConstants.EMPTY : rule.getUpdatedAt().format(OaTime.DATE_TIME);
        return new BasePerfRuleView(rule.getId(), d.pricingDetailId(), d.projectId(),
                OaTexts.text(d.projectCode()), OaTexts.text(d.projectName()),
                OaTexts.text(d.stage()), OaTexts.text(d.dataType()),
                OaTexts.text(d.unit()), OaTexts.text(d.queue()),
                d.disabled(), mounted, d.baseApPrice(), true,
                rule.getCycleType(), cycleText(rule.getCycleType()),
                rule.getFloorQty(), rule.getBasePerf(), rule.getOverUnitPrice(),
                rule.getVersion(), OaTexts.text(rule.getUpdatedByName()), updatedAt);
    }

    private void loadExtraRuleDetails(List<BasePerfRuleEntity> rules, Map<Long, PricingDetailRow> detailMap) {
        Set<Long> missing = new LinkedHashSet<>();
        for (BasePerfRuleEntity r : rules) {
            if (!detailMap.containsKey(r.getPricingDetailId())) {
                missing.add(r.getPricingDetailId());
            }
        }
        if (!missing.isEmpty()) {
            for (PricingDetailRow d : perfRefMapper.pricingDetailsByIds(missing)) {
                detailMap.put(d.pricingDetailId(), d);
            }
        }
    }

    private static BasePerfRuleLogView toLogView(BasePerfRuleLogEntity l, PricingDetailRow d) {
        String createdAt = l.getCreatedAt() == null ? OaConstants.EMPTY : l.getCreatedAt().format(OaTime.DATE_TIME);
        return new BasePerfRuleLogView(
                l.getId(), l.getRuleId(), l.getPricingDetailId(),
                d == null ? OaConstants.EMPTY : OaTexts.text(d.projectCode()),
                d == null ? OaConstants.EMPTY : OaTexts.text(d.projectName()),
                d == null ? OaConstants.EMPTY : OaTexts.text(d.stage()),
                d == null ? OaConstants.EMPTY : OaTexts.text(d.dataType()),
                d == null ? OaConstants.EMPTY : OaTexts.text(d.unit()),
                l.getAction(), actionText(l.getAction()),
                l.getVersionBefore(), l.getVersionAfter(),
                l.getBeforeCycleType(), l.getBeforeFloorQty(), l.getBeforeBasePerf(), l.getBeforeOverUnitPrice(),
                l.getAfterCycleType(), l.getAfterFloorQty(), l.getAfterBasePerf(), l.getAfterOverUnitPrice(),
                OaTexts.text(l.getReason()), OaTexts.text(l.getOperatorName()), createdAt);
    }

    private static String cycleText(String cycle) {
        if (BasePerfRuleValidator.CYCLE_DAILY.equals(cycle)) {
            return CYCLE_DAILY_TEXT;
        }
        if (BasePerfRuleValidator.CYCLE_MONTHLY.equals(cycle)) {
            return CYCLE_MONTHLY_TEXT;
        }
        return OaConstants.EMPTY;
    }

    private static String actionText(String action) {
        if (BasePerfRuleValidator.ACTION_CREATE.equals(action)) {
            return ACTION_CREATE_TEXT;
        }
        if (BasePerfRuleValidator.ACTION_UPDATE.equals(action)) {
            return ACTION_UPDATE_TEXT;
        }
        if (BasePerfRuleValidator.ACTION_DELETE.equals(action)) {
            return ACTION_DELETE_TEXT;
        }
        return OaTexts.text(action);
    }

    private static boolean matchesKeyword(BasePerfRuleView v, String lower) {
        return containsLower(v.projectCode(), lower)
                || containsLower(v.projectName(), lower)
                || containsLower(v.stage(), lower)
                || containsLower(v.dataType(), lower)
                || containsLower(v.unit(), lower);
    }

    private static boolean containsLower(String val, String lower) {
        return val != null && val.toLowerCase(Locale.ROOT).contains(lower);
    }
}
