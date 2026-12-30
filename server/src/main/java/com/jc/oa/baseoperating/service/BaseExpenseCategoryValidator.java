package com.jc.oa.baseoperating.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.BaseOperatingErrorCode;
import com.jc.oa.baseoperating.entity.BaseExpenseCategoryEntity;
import com.jc.oa.baseoperating.mapper.BaseExpenseCategoryMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingApprovalRefMapper;
import com.jc.oa.common.base.OaTexts;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 基地支出分类字典校验器（红线 I-24 外置 Validator）。
 */
@Component
@RequiredArgsConstructor
public class BaseExpenseCategoryValidator {

    private final BaseExpenseCategoryMapper categoryMapper;
    private final BaseOperatingApprovalRefMapper approvalRefMapper;

    /** 校验并归一分类名称（禁建「自营工资」，禁重名） */
    public String requireValidName(String rawName, Long excludeId) {
        String name = OaTexts.text(OaTexts.trim(rawName));
        if (BaseOperatingConstants.FORBIDDEN_CATEGORY_NAME.equals(name)) {
            throw BaseOperatingErrorCode.EXPENSE_CATEGORY_FORBIDDEN.of();
        }
        BaseExpenseCategoryEntity dup = categoryMapper.selectOne(
                Wrappers.<BaseExpenseCategoryEntity>lambdaQuery()
                        .eq(BaseExpenseCategoryEntity::getName, name)
                        .last("limit 1"));
        if (dup != null && !dup.getId().equals(excludeId)) {
            throw BaseOperatingErrorCode.EXPENSE_CATEGORY_DUPLICATE.of(name);
        }
        return name;
    }

    /** 定位未删分类 */
    public BaseExpenseCategoryEntity requireById(long id) {
        return BaseOperatingErrorCode.EXPENSE_CATEGORY_NOT_FOUND.require(
                categoryMapper.selectById(id));
    }

    /** 删除前引用保护：已被支出单或 2140 审批单引用时拒绝删除，仅允许停用 */
    public void requireDeletable(BaseExpenseCategoryEntity entity) {
        if (isReferenced(entity)) {
            throw BaseOperatingErrorCode.EXPENSE_CATEGORY_REFERENCED.of();
        }
    }

    public boolean isReferenced(BaseExpenseCategoryEntity entity) {
        return categoryMapper.isReferencedByExpense(entity.getId())
                || categoryMapper.isReferencedByAdjustment(entity.getId())
                || approvalRefMapper.isCategoryUsedInApproval(
                        BaseOperatingConstants.EXPENSE_APPROVAL_FORM_TYPE, entity.getName());
    }
}
