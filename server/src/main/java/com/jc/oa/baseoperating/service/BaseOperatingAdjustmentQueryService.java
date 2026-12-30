package com.jc.oa.baseoperating.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.dto.BaseOperatingAdjustmentView;
import com.jc.oa.baseoperating.entity.BaseOperatingAdjustmentEntity;
import com.jc.oa.baseoperating.mapper.BaseOperatingAdjustmentMapper;
import com.jc.oa.baseoperating.mapping.BaseOperatingLedgerMapping;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地经营微调读服务（受 baseoperating.view / baseoperating.expense 与基地访问范围双重隔离）。
 */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class BaseOperatingAdjustmentQueryService {

    private static final String ZERO_MONEY = "0.00";

    private final BaseAccessScopeService accessScopeService;
    private final BaseOperatingAdjustmentValidator validator;
    private final BaseOperatingAdjustmentMapper adjustmentMapper;

    /** 微调列表结果（含正负微调净合计） */
    public record AdjustmentListResult(List<BaseOperatingAdjustmentView> rows, String adjustmentTotal) {
    }

    public AdjustmentListResult list(Long baseId, String month, Long categoryId, String kw) {
        accessScopeService.requireAnyPoint(BaseOperatingConstants.POINT_VIEW, BaseOperatingConstants.POINT_EXPENSE);
        Set<Long> allowed = accessScopeService.resolveFilterBaseIds(baseId);
        if (allowed.isEmpty()) {
            return new AdjustmentListResult(List.of(), ZERO_MONEY);
        }
        String validMonth = validator.optionalValidMonth(month);
        LambdaQueryWrapper<BaseOperatingAdjustmentEntity> query = Wrappers.<BaseOperatingAdjustmentEntity>lambdaQuery()
                .in(BaseOperatingAdjustmentEntity::getBaseId, allowed)
                .orderByDesc(BaseOperatingAdjustmentEntity::getAttributionMonth)
                .orderByDesc(BaseOperatingAdjustmentEntity::getId);
        if (validMonth != null) {
            query.eq(BaseOperatingAdjustmentEntity::getAttributionMonth, validMonth);
        }
        if (categoryId != null) {
            query.eq(BaseOperatingAdjustmentEntity::getCategoryId, categoryId);
        }
        if (OaTexts.hasText(kw)) {
            String word = OaTexts.trim(kw);
            query.and(w -> w.like(BaseOperatingAdjustmentEntity::getCategoryName, word)
                    .or().like(BaseOperatingAdjustmentEntity::getReason, word)
                    .or().like(BaseOperatingAdjustmentEntity::getOperatorName, word)
                    .or().like(BaseOperatingAdjustmentEntity::getBaseName, word));
        }
        List<BaseOperatingAdjustmentEntity> entities = adjustmentMapper.selectList(query);
        BigDecimal total = BigDecimal.ZERO;
        for (BaseOperatingAdjustmentEntity entity : entities) {
            total = OaMoneyUtils.sum(total, entity.getAmount());
        }
        List<BaseOperatingAdjustmentView> views = entities.stream()
                .map(BaseOperatingLedgerMapping::adjustmentView)
                .toList();
        return new AdjustmentListResult(views, OaMoneyUtils.moneyText(total));
    }
}
