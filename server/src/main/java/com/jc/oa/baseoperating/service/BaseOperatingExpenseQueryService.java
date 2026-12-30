package com.jc.oa.baseoperating.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.dto.BaseExpenseCategoryView;
import com.jc.oa.baseoperating.dto.BaseExpenseDetailView;
import com.jc.oa.baseoperating.dto.BaseExpenseRowView;
import com.jc.oa.baseoperating.entity.BaseExpenseLogEntity;
import com.jc.oa.baseoperating.entity.BaseExpensePaymentEntity;
import com.jc.oa.baseoperating.entity.BaseOperatingExpenseEntity;
import com.jc.oa.baseoperating.mapper.BaseExpenseCategoryMapper;
import com.jc.oa.baseoperating.mapper.BaseExpenseCategoryMapper.CategoryRow;
import com.jc.oa.baseoperating.mapper.BaseExpenseLogMapper;
import com.jc.oa.baseoperating.mapper.BaseExpensePaymentMapper;
import com.jc.oa.baseoperating.mapper.BaseExpensePaymentMapper.PaymentAggRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingApprovalRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingExpenseMapper;
import com.jc.oa.baseoperating.mapping.BaseOperatingExpenseMapping;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.security.ActorUtils;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 单基地支出、AP 付款待办与分类字典读服务（严格校验基地访问范围与功能权限；仅备案与需付款口径严格分列）。
 */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class BaseOperatingExpenseQueryService {

    private static final String ZERO_MONEY = "0.00";

    private final BaseAccessScopeService accessScopeService;
    private final BaseOperatingAccessValidator accessValidator;
    private final BaseExpenseValidator validator;
    private final BaseExpenseCategoryMapper categoryMapper;
    private final BaseOperatingExpenseMapper expenseMapper;
    private final BaseExpensePaymentMapper paymentMapper;
    private final BaseExpenseLogMapper logMapper;
    private final BaseOperatingApprovalRefMapper approvalRefMapper;

    /** 支出列表查询结果（含分列汇总与累计净实付） */
    public record ExpenseListResult(
            List<BaseExpenseRowView> rows,
            String payableTotal,
            String filingTotal,
            String netPaidTotal) {
    }

    /** AP 基地支出付款待办查询结果 */
    public record ApTodoResult(
            List<BaseExpenseRowView> rows,
            String approvedTotal,
            String netPaidTotal,
            String diffTotal,
            int activeTodoCount) {
    }

    public List<BaseExpenseCategoryView> categories(boolean includeDisabled) {
        accessScopeService.requireAnyPoint(
                BaseOperatingConstants.POINT_VIEW,
                BaseOperatingConstants.POINT_EXPENSE,
                BaseOperatingConstants.POINT_PAYMENT);
        return categoryMapper.listAllRows().stream()
                .filter(row -> includeDisabled || !Boolean.FALSE.equals(row.enabled()))
                .map(row -> BaseOperatingExpenseMapping.categoryView(row, isReferenced(row)))
                .toList();
    }

    public ExpenseListResult expenses(
            Long baseId,
            String month,
            Long categoryId,
            Boolean needPayment,
            Boolean voided,
            Boolean hasDiff,
            String kw) {
        accessScopeService.requireAnyPoint(
                BaseOperatingConstants.POINT_VIEW,
                BaseOperatingConstants.POINT_EXPENSE,
                BaseOperatingConstants.POINT_PAYMENT);
        Set<Long> allowed = accessScopeService.resolveFilterBaseIds(baseId);
        if (allowed.isEmpty()) {
            return new ExpenseListResult(List.of(), ZERO_MONEY, ZERO_MONEY, ZERO_MONEY);
        }
        List<BaseOperatingExpenseEntity> rows = expenseMapper.selectList(
                buildExpenseQuery(allowed, month, categoryId, needPayment, voided, kw));
        Map<Long, PaymentAggRow> aggMap = aggregatePayments(rows);
        List<BaseExpenseRowView> views = rows.stream()
                .map(e -> BaseOperatingExpenseMapping.rowView(e, aggMap.get(e.getId())))
                .filter(v -> matchesDiffFilter(v, hasDiff))
                .toList();
        return summarizeExpenseList(views);
    }

    public ApTodoResult apTodo(
            Long baseId,
            String month,
            Long categoryId,
            String paymentStatus,
            Boolean hasDiff,
            boolean includeStopped,
            boolean includeSettled,
            String kw) {
        accessScopeService.requireAnyPoint(
                BaseOperatingConstants.POINT_PAYMENT,
                BaseOperatingConstants.POINT_VIEW,
                BaseOperatingConstants.POINT_EXPENSE);
        Set<Long> allowed = accessScopeService.resolveFilterBaseIds(baseId);
        if (allowed.isEmpty()) {
            return new ApTodoResult(List.of(), ZERO_MONEY, ZERO_MONEY, ZERO_MONEY, 0);
        }
        List<BaseOperatingExpenseEntity> rows = expenseMapper.selectList(
                buildExpenseQuery(allowed, month, categoryId, Boolean.TRUE, Boolean.FALSE, kw));
        Map<Long, PaymentAggRow> aggMap = aggregatePayments(rows);
        List<BaseExpenseRowView> allViews = rows.stream()
                .map(e -> BaseOperatingExpenseMapping.rowView(e, aggMap.get(e.getId())))
                .toList();
        int activeCount = (int) allViews.stream().filter(v -> Boolean.TRUE.equals(v.inTodo())).count();
        List<BaseExpenseRowView> filtered = allViews.stream()
                .filter(v -> matchesTodoVisibility(v, includeStopped, includeSettled))
                .filter(v -> !OaTexts.hasText(paymentStatus) || OaTexts.trim(paymentStatus).equals(v.paymentStatus()))
                .filter(v -> matchesDiffFilter(v, hasDiff))
                .toList();
        return summarizeApTodo(filtered, activeCount);
    }

    public BaseExpenseDetailView detail(long id) {
        return detail(id, null);
    }

    public BaseExpenseDetailView detail(Long id, Long approvalFormId) {
        BaseOperatingExpenseEntity entity = validator.requireExpense(id, approvalFormId);
        accessValidator.requireExpenseDetailAccess(
                entity,
                ActorUtils.idOrNull(),
                accessScopeService.current().allowedBaseIds());
        List<BaseExpensePaymentEntity> payments = paymentMapper.selectList(
                Wrappers.<BaseExpensePaymentEntity>lambdaQuery()
                        .eq(BaseExpensePaymentEntity::getExpenseId, entity.getId())
                        .orderByAsc(BaseExpensePaymentEntity::getPaidOn)
                        .orderByAsc(BaseExpensePaymentEntity::getId));
        List<BaseExpenseLogEntity> logs = logMapper.selectList(
                Wrappers.<BaseExpenseLogEntity>lambdaQuery()
                        .eq(BaseExpenseLogEntity::getExpenseId, entity.getId())
                        .orderByAsc(BaseExpenseLogEntity::getId));
        return BaseOperatingExpenseMapping.detailView(entity, payments, logs);
    }

    private LambdaQueryWrapper<BaseOperatingExpenseEntity> buildExpenseQuery(
            Set<Long> allowed,
            String month,
            Long categoryId,
            Boolean needPayment,
            Boolean voided,
            String kw) {
        LambdaQueryWrapper<BaseOperatingExpenseEntity> query = Wrappers.<BaseOperatingExpenseEntity>lambdaQuery()
                .in(BaseOperatingExpenseEntity::getBaseId, allowed)
                .orderByDesc(BaseOperatingExpenseEntity::getOccurredOn)
                .orderByDesc(BaseOperatingExpenseEntity::getId);
        if (OaTexts.hasText(month)) {
            query.eq(BaseOperatingExpenseEntity::getAttributionMonth, OaTexts.trim(month));
        }
        if (categoryId != null) {
            query.eq(BaseOperatingExpenseEntity::getCategoryId, categoryId);
        }
        if (needPayment != null) {
            query.eq(BaseOperatingExpenseEntity::getNeedPayment, needPayment);
        }
        if (voided != null) {
            query.eq(BaseOperatingExpenseEntity::getVoided, voided);
        }
        if (OaTexts.hasText(kw)) {
            String word = OaTexts.trim(kw);
            query.and(w -> w.like(BaseOperatingExpenseEntity::getCode, word)
                    .or().like(BaseOperatingExpenseEntity::getReason, word)
                    .or().like(BaseOperatingExpenseEntity::getCategoryName, word)
                    .or().like(BaseOperatingExpenseEntity::getPayeeName, word)
                    .or().like(BaseOperatingExpenseEntity::getPayerEntity, word));
        }
        return query;
    }

    Map<Long, PaymentAggRow> aggregatePayments(List<BaseOperatingExpenseEntity> rows) {
        List<Long> ids = rows.stream()
                .filter(e -> Boolean.TRUE.equals(e.getNeedPayment()))
                .map(BaseOperatingExpenseEntity::getId)
                .toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<Long, PaymentAggRow> map = new LinkedHashMap<>();
        for (PaymentAggRow agg : paymentMapper.aggregateByExpenseIds(ids)) {
            map.put(agg.expenseId(), agg);
        }
        return map;
    }

    private static boolean matchesDiffFilter(BaseExpenseRowView row, Boolean hasDiff) {
        if (hasDiff == null) {
            return true;
        }
        if (Boolean.TRUE.equals(hasDiff)) {
            return !Boolean.TRUE.equals(row.voided())
                    && Boolean.TRUE.equals(row.needPayment())
                    && OaMoneyUtils.cents(row.diffAmount()).compareTo(BigDecimal.ZERO) != 0;
        }
        return OaMoneyUtils.cents(row.diffAmount()).compareTo(BigDecimal.ZERO) == 0;
    }

    private static boolean matchesTodoVisibility(
            BaseExpenseRowView row,
            boolean includeStopped,
            boolean includeSettled) {
        if (Boolean.TRUE.equals(row.followUpStopped()) && !includeStopped) {
            return false;
        }
        boolean settled = BaseOperatingConstants.PAYMENT_STATUS_SETTLED.equals(row.paymentStatus());
        return !settled || includeSettled;
    }

    private static ExpenseListResult summarizeExpenseList(List<BaseExpenseRowView> views) {
        BigDecimal payableSum = BigDecimal.ZERO;
        BigDecimal filingSum = BigDecimal.ZERO;
        BigDecimal netPaidSum = BigDecimal.ZERO;
        for (BaseExpenseRowView row : views) {
            if (Boolean.TRUE.equals(row.voided())) {
                continue;
            }
            if (Boolean.TRUE.equals(row.needPayment())) {
                payableSum = OaMoneyUtils.sum(payableSum, row.amount());
                netPaidSum = OaMoneyUtils.sum(netPaidSum, row.netPaid());
            } else {
                filingSum = OaMoneyUtils.sum(filingSum, row.amount());
            }
        }
        return new ExpenseListResult(
                views,
                OaMoneyUtils.moneyText(payableSum),
                OaMoneyUtils.moneyText(filingSum),
                OaMoneyUtils.moneyText(netPaidSum));
    }

    private static ApTodoResult summarizeApTodo(List<BaseExpenseRowView> views, int activeCount) {
        BigDecimal approvedSum = BigDecimal.ZERO;
        BigDecimal netPaidSum = BigDecimal.ZERO;
        BigDecimal diffSum = BigDecimal.ZERO;
        for (BaseExpenseRowView row : views) {
            approvedSum = OaMoneyUtils.sum(approvedSum, row.amount());
            netPaidSum = OaMoneyUtils.sum(netPaidSum, row.netPaid());
            diffSum = OaMoneyUtils.sum(diffSum, row.diffAmount());
        }
        return new ApTodoResult(
                views,
                OaMoneyUtils.moneyText(approvedSum),
                OaMoneyUtils.moneyText(netPaidSum),
                OaMoneyUtils.moneyText(diffSum),
                activeCount);
    }

    private boolean isReferenced(CategoryRow row) {
        return categoryMapper.isReferencedByExpense(row.id())
                || categoryMapper.isReferencedByAdjustment(row.id())
                || approvalRefMapper.isCategoryUsedInApproval(
                        BaseOperatingConstants.EXPENSE_APPROVAL_FORM_TYPE, row.name());
    }
}
