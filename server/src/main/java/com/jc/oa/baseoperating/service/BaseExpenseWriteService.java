package com.jc.oa.baseoperating.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.BaseOperatingErrorCode;
import com.jc.oa.baseoperating.dto.BaseExpenseDetailView;
import com.jc.oa.baseoperating.dto.BaseExpenseFilingCreateRequest;
import com.jc.oa.baseoperating.dto.BaseExpenseFilingUpdateRequest;
import com.jc.oa.baseoperating.dto.BaseExpenseFilingVoidRequest;
import com.jc.oa.baseoperating.entity.BaseExpenseCategoryEntity;
import com.jc.oa.baseoperating.entity.BaseOperatingExpenseEntity;
import com.jc.oa.baseoperating.factory.BaseOperatingExpenseFactory;
import com.jc.oa.baseoperating.mapper.BaseExpenseLogMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingBaseRefMapper.BaseRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingExpenseMapper;
import com.jc.oa.baseoperating.mapping.BaseOperatingExpenseMapping;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.security.ActorUtils;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 仅备案直录写服务（权限 baseoperating.expense + 基地范围校验；留痕修改与软作废，禁改需付款冻结单）。
 */
@Service
@RequiredArgsConstructor
public class BaseExpenseWriteService {

    private final BaseAccessScopeService accessScopeService;
    private final BaseExpenseValidator validator;
    private final BaseOperatingExpenseFactory factory;
    private final BaseOperatingExpenseMapper expenseMapper;
    private final BaseExpenseLogMapper logMapper;
    private final BaseOperatingExpenseQueryService queryService;

    @Transactional
    public BaseExpenseDetailView createFiling(BaseExpenseFilingCreateRequest req) {
        long baseId = accessScopeService.requireBaseAccess(req.baseId());
        BaseRow base = validator.requireEnabledBaseRow(baseId);
        BaseExpenseCategoryEntity category = validator.requireEnabledCategory(req.categoryId(), null);
        BigDecimal amount = validator.requirePositiveAmount(req.amount());
        LocalDate occurredOn = validator.requireDate(req.occurredOn(), "发生日期");
        String month = validator.resolveAttributionMonth(req.attributionMonth(), occurredOn);
        String attachmentsJson = BaseOperatingExpenseMapping.attachmentsJson(req.attachments());
        Long actorId = ActorUtils.idOrNull();
        String actorName = ActorUtils.nicknameOrSystem();
        LocalDateTime now = OaTime.now();

        BaseOperatingExpenseEntity entity = factory.filingExpense(
                baseId, base.name(), category.getId(), category.getName(),
                amount, occurredOn, month, OaTexts.trim(req.reason()),
                attachmentsJson, actorId, actorName, now);
        expenseMapper.insert(entity);

        String afterJson = BaseOperatingExpenseMapping.snapshotJson(entity);
        logMapper.insert(factory.log(entity.getId(), BaseOperatingConstants.EXPENSE_ACTION_CREATE,
                actorId, actorName, OaTexts.trim(req.reason()), null, afterJson));
        return queryService.detail(entity.getId());
    }

    @Transactional
    public BaseExpenseDetailView updateFiling(BaseExpenseFilingUpdateRequest req) {
        BaseOperatingExpenseEntity entity = validator.requireExpenseForUpdate(req.id());
        accessScopeService.requireBaseAccess(entity.getBaseId());
        validator.requireFilingEditable(entity);

        String beforeJson = BaseOperatingExpenseMapping.snapshotJson(entity);
        BaseExpenseCategoryEntity category = validator.requireEnabledCategory(
                req.categoryId(), entity.getCategoryId());
        BigDecimal amount = validator.requirePositiveAmount(req.amount());
        LocalDate occurredOn = validator.requireDate(req.occurredOn(), "发生日期");
        String month = validator.resolveAttributionMonth(req.attributionMonth(), occurredOn);

        entity.setCategoryId(category.getId());
        entity.setCategoryName(category.getName());
        entity.setAmount(amount);
        entity.setOccurredOn(occurredOn);
        entity.setAttributionMonth(month);
        entity.setReason(OaTexts.trim(req.reason()));
        if (req.attachments() != null) {
            entity.setAttachments(BaseOperatingExpenseMapping.attachmentsJson(req.attachments()));
        }
        int updated = expenseMapper.update(entity,
                Wrappers.<BaseOperatingExpenseEntity>lambdaUpdate()
                        .eq(BaseOperatingExpenseEntity::getId, entity.getId())
                        .eq(BaseOperatingExpenseEntity::getVoided, Boolean.FALSE));
        if (updated != 1) {
            throw BaseOperatingErrorCode.EXPENSE_ALREADY_VOIDED.of();
        }

        String afterJson = BaseOperatingExpenseMapping.snapshotJson(entity);
        String editReason = OaTexts.hasText(req.editReason())
                ? OaTexts.trim(req.editReason()) : OaTexts.trim(req.reason());
        logMapper.insert(factory.log(entity.getId(), BaseOperatingConstants.EXPENSE_ACTION_UPDATE,
                ActorUtils.idOrNull(), ActorUtils.nicknameOrSystem(), editReason, beforeJson, afterJson));
        return queryService.detail(entity.getId());
    }

    @Transactional
    public BaseExpenseDetailView voidFiling(BaseExpenseFilingVoidRequest req) {
        BaseOperatingExpenseEntity entity = validator.requireExpenseForUpdate(req.id());
        accessScopeService.requireBaseAccess(entity.getBaseId());
        String voidReason = validator.requireFilingVoidable(entity, req.reason());

        String beforeJson = BaseOperatingExpenseMapping.snapshotJson(entity);
        Long actorId = ActorUtils.idOrNull();
        String actorName = ActorUtils.nicknameOrSystem();
        LocalDateTime now = OaTime.now();

        entity.setVoided(Boolean.TRUE);
        entity.setVoidReason(voidReason);
        entity.setVoidedBy(actorId);
        entity.setVoidedByName(actorName);
        entity.setVoidedAt(now);
        int updated = expenseMapper.update(entity,
                Wrappers.<BaseOperatingExpenseEntity>lambdaUpdate()
                        .eq(BaseOperatingExpenseEntity::getId, entity.getId())
                        .eq(BaseOperatingExpenseEntity::getVoided, Boolean.FALSE));
        if (updated != 1) {
            throw BaseOperatingErrorCode.EXPENSE_ALREADY_VOIDED.of();
        }

        String afterJson = BaseOperatingExpenseMapping.snapshotJson(entity);
        logMapper.insert(factory.log(entity.getId(), BaseOperatingConstants.EXPENSE_ACTION_VOID,
                actorId, actorName, voidReason, beforeJson, afterJson));
        return queryService.detail(entity.getId());
    }
}
