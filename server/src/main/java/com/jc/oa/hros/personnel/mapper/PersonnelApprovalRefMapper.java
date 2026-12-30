package com.jc.oa.hros.personnel.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * 审批域只读反查投影 (红线 D19b: 跨域只读走消费域 *RefMapper, 单表投影 + 写死 deleted
 * 过滤, 禁写; 禁注入 approval 域 mapper/entity)。人事域只消费一处: 单据行「审批状态」列 ——
 * 按 approval_form_id 反查审批单状态码 (文案由前端从状态码折, 避免跨域词面重复)。
 */
@Mapper
public interface PersonnelApprovalRefMapper {

    /** 审批单投影行 (状态: 1 审批中 / 2 已通过 / 3 已驳回 / 4 已撤销, approval 域口径) */
    record ApprovalFormRow(long id, Integer formType, Integer status) {
    }

    /** 全部未删审批单 (沙箱量级, 全量单查一次拼 Map; 禁写, 只读) */
    @Select("""
        select id, form_type, status from hros_approval_form where deleted = false
        """)
    List<ApprovalFormRow> forms();
}
