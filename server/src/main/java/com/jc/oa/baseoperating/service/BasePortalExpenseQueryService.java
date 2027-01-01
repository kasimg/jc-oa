package com.jc.oa.baseoperating.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.baseoperating.entity.BaseOperatingAdjustmentEntity;
import com.jc.oa.baseoperating.entity.BaseOperatingExpenseEntity;
import com.jc.oa.baseoperating.mapper.BaseOperatingAdjustmentMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingExpenseMapper;
import com.jc.oa.baseoperating.service.BasePortalExpenseWriteService.AdjustmentRowView;
import com.jc.oa.baseoperating.service.BasePortalExpenseWriteService.PortalExpenseRowView;
import com.jc.oa.common.base.OaTexts;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地门户基地支出与双线经营台账只读查询服务（09 号工单，承接 ADR-0015）。
 */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class BasePortalExpenseQueryService {

    public record DualLineSnapshotView(
            Long baseId,
            String ym,
            List<PortalExpenseRowView> expenses,
            List<AdjustmentRowView> adjustments,
            BigDecimal payrollAggregatedTotal) {
    }

    private final BaseAccessScopeService accessScope;
    private final BaseOperatingExpenseMapper expenseMapper;
    private final BaseOperatingAdjustmentMapper adjustmentMapper;

    public DualLineSnapshotView loadDualLineSnapshot(Long baseId, String ym, String categoryName, String kw) {
        accessScope.requireBaseAccess(baseId);
        String monthText = normalizeOptionalMonth(ym);
        String categoryFilter = OaTexts.trim(categoryName);
        String keyword = OaTexts.trim(kw).toLowerCase(Locale.ROOT);
        List<BaseOperatingExpenseEntity> rawExpenses = queryExpenses(baseId, monthText, categoryFilter);
        List<BaseOperatingAdjustmentEntity> rawAdjustments = queryAdjustments(baseId, monthText, categoryFilter);
        Map<String, BigDecimal> adjByCategory = new LinkedHashMap<>();
        List<AdjustmentRowView> adjViews = buildAdjustmentViews(rawAdjustments, keyword, adjByCategory);
        List<PortalExpenseRowView> expViews = buildExpenseViews(rawExpenses, keyword, adjByCategory);
        return new DualLineSnapshotView(baseId, monthText, expViews, adjViews, BigDecimal.ZERO);
    }

    private List<BaseOperatingExpenseEntity> queryExpenses(Long baseId, String monthText, String categoryFilter) {
        return expenseMapper.selectList(
                Wrappers.<BaseOperatingExpenseEntity>lambdaQuery()
                        .eq(BaseOperatingExpenseEntity::getBaseId, baseId)
                        .eq(!monthText.isEmpty(), BaseOperatingExpenseEntity::getAttributionMonth, monthText)
                        .eq(!categoryFilter.isEmpty() && !"all".equalsIgnoreCase(categoryFilter),
                                BaseOperatingExpenseEntity::getCategoryName, categoryFilter)
                        .orderByDesc(BaseOperatingExpenseEntity::getId));
    }

    private List<BaseOperatingAdjustmentEntity> queryAdjustments(Long baseId, String monthText, String categoryFilter) {
        return adjustmentMapper.selectList(
                Wrappers.<BaseOperatingAdjustmentEntity>lambdaQuery()
                        .eq(BaseOperatingAdjustmentEntity::getBaseId, baseId)
                        .eq(!monthText.isEmpty(), BaseOperatingAdjustmentEntity::getAttributionMonth, monthText)
                        .eq(!categoryFilter.isEmpty() && !"all".equalsIgnoreCase(categoryFilter),
                                BaseOperatingAdjustmentEntity::getCategoryName, categoryFilter)
                        .orderByDesc(BaseOperatingAdjustmentEntity::getId));
    }

    private static List<AdjustmentRowView> buildAdjustmentViews(List<BaseOperatingAdjustmentEntity> raw,
            String keyword, Map<String, BigDecimal> adjByCategory) {
        List<AdjustmentRowView> views = new ArrayList<>();
        for (BaseOperatingAdjustmentEntity adj : raw) {
            if (!keyword.isEmpty() && !containsKw(keyword, adj.getCategoryName(), adj.getReason(), adj.getOperatorName())) {
                continue;
            }
            BigDecimal amt = adj.getAmount() == null ? BigDecimal.ZERO : adj.getAmount();
            adjByCategory.merge(adj.getCategoryName(), amt, BigDecimal::add);
            views.add(new AdjustmentRowView(
                    adj.getId(), adj.getBaseId(), adj.getBaseName(), adj.getAttributionMonth(),
                    adj.getCategoryName(), amt, adj.getReason(), adj.getOperatorName(),
                    adj.getCreatedAt() == null ? "" : adj.getCreatedAt().toString()));
        }
        return views;
    }

    private static List<PortalExpenseRowView> buildExpenseViews(List<BaseOperatingExpenseEntity> raw,
            String keyword, Map<String, BigDecimal> adjByCategory) {
        List<PortalExpenseRowView> views = new ArrayList<>();
        for (BaseOperatingExpenseEntity exp : raw) {
            if (!keyword.isEmpty() && !containsKw(keyword, exp.getCode(), exp.getCategoryName(), exp.getReason())) {
                continue;
            }
            BigDecimal amt = exp.getAmount() == null ? BigDecimal.ZERO : exp.getAmount();
            BigDecimal adjSum = adjByCategory.getOrDefault(exp.getCategoryName(), BigDecimal.ZERO);
            boolean voided = Boolean.TRUE.equals(exp.getVoided());
            boolean needPay = Boolean.TRUE.equals(exp.getNeedPayment());
            views.add(new PortalExpenseRowView(
                    exp.getId(), exp.getCode(), exp.getBaseId(), exp.getBaseName(), exp.getCategoryName(),
                    needPay, needPay ? "需付款审批" : "仅备案直录", amt, BigDecimal.ZERO,
                    voided ? BigDecimal.ZERO : amt, exp.getAttributionMonth(),
                    exp.getOccurredOn() == null ? "" : exp.getOccurredOn().toString(),
                    exp.getReason(), voided ? "已作废" : (needPay ? "待付款" : "仅备案"),
                    voided, adjSum, voided ? BigDecimal.ZERO : amt.add(adjSum)));
        }
        return views;
    }

    private static boolean containsKw(String keyword, String... fields) {
        StringBuilder sb = new StringBuilder();
        for (String f : fields) {
            sb.append(OaTexts.trim(f)).append(' ');
        }
        return sb.toString().toLowerCase(Locale.ROOT).contains(keyword);
    }

    private static String normalizeOptionalMonth(String rawYm) {
        String trimmed = OaTexts.trim(rawYm);
        return trimmed.isEmpty() ? "" : BasePortalExpenseWriteService.requireMonth(trimmed).toString();
    }
}
