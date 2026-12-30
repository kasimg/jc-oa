package com.jc.oa.baseoperating.mapper;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import java.math.BigDecimal;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 审批域单表只读投影（消费域 *RefMapper 纪律 红线 19b：单表投影 + deleted=false + 禁写）。
 */
@Mapper
public interface BaseOperatingApprovalRefMapper {

    /** 审批单据快照投影（终审入账读 amount / attachments / ext / applicant） */
    record ApprovalFormRow(
            Long id,
            Integer formType,
            Long applicantUserId,
            BigDecimal amount,
            String reason,
            String ext,
            String attachments) {
    }

    @Select("""
        select id, form_type as formType, applicant_user_id as applicantUserId,
               amount, reason, ext::text as ext, attachments::text as attachments
          from hros_approval_form
         where deleted = false and id = #{id}
         limit 1
        """)
    ApprovalFormRow findFormById(@Param(BaseOperatingConstants.PARAM_ID) long id);

    /** 判断某分类是否已被 2140 审批单引用（含审批中/已通过/已驳回，防删除被引用分类） */
    @Select("""
        select exists(
            select 1 from hros_approval_form
             where deleted = false
               and form_type = #{formType}
               and ext -> 'ctrls' @> jsonb_build_array(jsonb_build_object('k', 'dictPick', 'v', cast(#{name} as text)))
        )
        """)
    boolean isCategoryUsedInApproval(
            @Param(BaseOperatingConstants.PARAM_FORM_TYPE) int formType,
            @Param("name") String categoryName);
}
