package com.jc.oa.baseoperating.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.entity.BaseOperatingExpenseEntity;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 单基地支出主表 Mapper（单表查走 wrapper，审批入账防重走 PG ON CONFLICT DO NOTHING）。
 */
@Mapper
public interface BaseOperatingExpenseMapper extends BaseMapper<BaseOperatingExpenseEntity> {

    @Select("""
        select id from base_operating_expense
         where deleted = false and approval_form_id = #{approvalFormId}
         limit 1
        """)
    Long idByApprovalFormId(@Param(BaseOperatingConstants.PARAM_APPROVAL_FORM_ID) long approvalFormId);

    /**
     * 幂等插入需付款审批入账单（DB 部分唯一索引 uk_base_op_expense_approval_form 防重，
     * ON CONFLICT DO NOTHING 保证 PG 事务不因并发/重复回写中断）。
     */
    @Insert("""
        insert into base_operating_expense (
            created_by, created_at, updated_by, updated_at, deleted,
            code, base_id, base_name, category_id, category_name,
            need_payment, amount, occurred_on, attribution_month, reason, attachments,
            approval_form_id, payer_entity, payee_name, payee_bank, payee_account,
            expected_pay_date, applicant_user_id, applicant_name, approved_at, copied_from_id,
            follow_up_stopped, follow_up_note, voided, void_reason, voided_by_name
        ) values (
            #{createdBy}, #{createdAt}, #{updatedBy}, #{updatedAt}, false,
            #{code}, #{baseId}, #{baseName}, #{categoryId}, #{categoryName},
            true, #{amount}, #{occurredOn}, #{attributionMonth}, #{reason}, #{attachments}::jsonb,
            #{approvalFormId}, #{payerEntity}, #{payeeName}, #{payeeBank}, #{payeeAccount},
            #{expectedPayDate}, #{applicantUserId}, #{applicantName}, #{approvedAt}, #{copiedFromId},
            false, '', false, '', ''
        )
        on conflict (approval_form_id) where approval_form_id is not null and deleted = false do nothing
        """)
    int insertApprovalIdempotent(BaseOperatingExpenseEntity row);
}
