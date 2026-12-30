package com.jc.oa.baseoperating.service;

import com.jc.oa.baseoperating.dto.BaseOperatingAdjustmentCreateRequest;
import com.jc.oa.baseoperating.dto.BaseOperatingAdjustmentView;
import com.jc.oa.baseoperating.entity.BaseExpenseCategoryEntity;
import com.jc.oa.baseoperating.entity.BaseOperatingAdjustmentEntity;
import com.jc.oa.baseoperating.mapper.BaseOperatingAdjustmentMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingBaseRefMapper.BaseRow;
import com.jc.oa.baseoperating.mapping.BaseOperatingLedgerMapping;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.security.ActorUtils;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地经营微调写服务（append-only 只追加；无支出原单外键，绝不修改审批原单与财务实付流水）。
 */
@Service
@RequiredArgsConstructor
public class BaseOperatingAdjustmentWriteService {

    private final BaseAccessScopeService accessScopeService;
    private final BaseExpenseValidator expenseValidator;
    private final BaseOperatingAdjustmentValidator adjustmentValidator;
    private final BaseOperatingAdjustmentMapper adjustmentMapper;

    @Transactional
    public BaseOperatingAdjustmentView create(BaseOperatingAdjustmentCreateRequest req) {
        long baseId = accessScopeService.requireBaseAccess(req.baseId());
        BaseRow base = expenseValidator.requireEnabledBaseRow(baseId);
        BaseExpenseCategoryEntity category = expenseValidator.requireEnabledCategory(req.categoryId(), null);
        String month = adjustmentValidator.requireValidMonth(req.attributionMonth());
        BigDecimal amount = adjustmentValidator.requireNonZeroSignedAmount(req.amount());
        String reason = adjustmentValidator.requireReason(req.reason());

        Long actorId = ActorUtils.idOrNull();
        String actorName = ActorUtils.nicknameOrSystem();
        LocalDateTime now = OaTime.now();

        BaseOperatingAdjustmentEntity entity = new BaseOperatingAdjustmentEntity();
        entity.setBaseId(baseId);
        entity.setBaseName(base.name());
        entity.setAttributionMonth(month);
        entity.setCategoryId(category.getId());
        entity.setCategoryName(category.getName());
        entity.setAmount(amount);
        entity.setReason(reason);
        entity.setOperatorId(actorId);
        entity.setOperatorName(actorName);
        entity.stamp(now);
        adjustmentMapper.insert(entity);

        return BaseOperatingLedgerMapping.adjustmentView(entity);
    }
}
