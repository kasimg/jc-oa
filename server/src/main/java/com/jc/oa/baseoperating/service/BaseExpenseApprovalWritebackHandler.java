package com.jc.oa.baseoperating.service;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.entity.BaseExpenseCategoryEntity;
import com.jc.oa.baseoperating.entity.BaseOperatingExpenseEntity;
import com.jc.oa.baseoperating.factory.BaseOperatingExpenseFactory;
import com.jc.oa.baseoperating.mapper.BaseExpenseLogMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingApprovalRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingApprovalRefMapper.ApprovalFormRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingBaseRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingBaseRefMapper.BaseRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingExpenseMapper;
import com.jc.oa.baseoperating.mapping.BaseOperatingExpenseMapping;
import com.jc.oa.baseoperating.mapping.BaseOperatingExpenseMapping.ApprovalExtFold;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.approval.event.ApprovalApprovedInput;
import com.jc.oa.hros.approval.event.ApprovalSubmittedInput;
import com.jc.oa.hros.approval.writeback.ApprovalWritebackHandler;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 固定「基地支出申请表」（formType=2140）审批回写处理器：
 * 提交时校验基地访问范围/启用分类/全部快照字段，失败整体回滚发起；
 * 终审通过幂等入账唯一有效需付款基地支出（整单冻结，重复回写防重）；
 * 驳回或撤销不入账（supportsCustomType 兜底路由）。
 */
@Component
@Transactional
@RequiredArgsConstructor
public class BaseExpenseApprovalWritebackHandler implements ApprovalWritebackHandler {

    private final BaseAccessScopeService accessScopeService;
    private final BaseExpenseValidator validator;
    private final BaseOperatingExpenseFactory factory;
    private final BaseOperatingExpenseMapper expenseMapper;
    private final BaseExpenseLogMapper logMapper;
    private final BaseOperatingApprovalRefMapper approvalRefMapper;
    private final BaseOperatingBaseRefMapper baseRefMapper;

    @Override
    public Collection<Integer> supports() {
        return List.of();
    }

    @Override
    public boolean supportsCustomType() {
        return true;
    }

    @Override
    public void onSubmitted(ApprovalSubmittedInput event) {
        if (!isBaseExpenseForm(event.formType())) {
            return;
        }
        ApprovalExtFold fold = BaseOperatingExpenseMapping.foldApprovalExt(event.ext(), event.reason());
        validator.validateApprovalSubmit(fold, event.amount(), accessScopeService);
    }

    @Override
    public void onApproved(ApprovalApprovedInput event) {
        if (!isBaseExpenseForm(event.formType()) || event.formId() == null) {
            return;
        }
        if (expenseMapper.idByApprovalFormId(event.formId()) != null) {
            return;
        }
        ApprovalFormRow form = approvalRefMapper.findFormById(event.formId());
        BaseOperatingExpenseEntity entity = form == null ? null : buildApprovedEntity(event, form);
        if (entity != null && expenseMapper.insertApprovalIdempotent(entity) > 0) {
            recordApproveLog(entity, event);
        }
    }

    private BaseOperatingExpenseEntity buildApprovedEntity(ApprovalApprovedInput event, ApprovalFormRow form) {
        ApprovalExtFold fold = BaseOperatingExpenseMapping.foldApprovalExt(form.ext(), form.reason());
        if (fold.baseId() == null) {
            return null;
        }
        String baseName = resolveBaseName(fold.baseId(), fold.baseName());
        BaseExpenseCategoryEntity category = validator.findCategoryByNameLenient(fold.categoryName());
        Long categoryId = category == null ? null : category.getId();
        String categoryName = category != null ? category.getName() : fold.categoryName();
        BigDecimal amount = OaMoneyUtils.cents(form.amount());
        LocalDate occurredOn = validator.requireDate(fold.occurredOnRaw(), "发生日期");
        String month = validator.resolveAttributionMonth(fold.attributionMonthRaw(), occurredOn);
        LocalDate expectedPayDate = validator.optionalDate(fold.expectedPayDateRaw(), "期望付款日");
        String attachments = OaTexts.hasText(form.attachments()) ? form.attachments() : "[]";
        return factory.approvalExpense(
                event.formId(), fold.baseId(), baseName, categoryId, categoryName,
                amount, occurredOn, month, fold.reason(), attachments,
                fold.payerEntity(), fold.payeeName(), fold.payeeBank(), fold.payeeAccount(),
                expectedPayDate, event.applicantUserId(), event.applicantName(), OaTime.now());
    }

    private void recordApproveLog(BaseOperatingExpenseEntity entity, ApprovalApprovedInput event) {
        Long expenseId = expenseMapper.idByApprovalFormId(event.formId());
        if (expenseId == null) {
            return;
        }
        entity.setId(expenseId);
        logMapper.insert(factory.log(expenseId, BaseOperatingConstants.EXPENSE_ACTION_APPROVE,
                event.applicantUserId(), event.applicantName(), "审批终审通过自动入账",
                null, BaseOperatingExpenseMapping.snapshotJson(entity)));
    }

    private String resolveBaseName(long baseId, String fallbackName) {
        for (BaseRow row : baseRefMapper.allBases()) {
            if (row.id() == baseId) {
                return row.name();
            }
        }
        return OaTexts.text(fallbackName);
    }

    private static boolean isBaseExpenseForm(Integer formType) {
        return formType != null && formType == BaseOperatingConstants.EXPENSE_APPROVAL_FORM_TYPE;
    }
}
