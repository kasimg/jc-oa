package com.jc.oa.project.mapper;

import java.util.List;
import com.jc.oa.project.ProjectConstants;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 项目删除只读反查投影 (禁写): 审批在途探测 (hros_approval_form) + 删除引用闸
 * (未付清结算申请/结算单链路、未回款应收、未收款发票、未付款报销、进行中基地任务)。
 * 跨域读走消费域 *RefMapper 单表投影, 无聚合 (Java 计数并点名编号)。
 */
@Mapper
public interface ProjectDeleteRefMapper {

    @Select("""
        select ext from hros_approval_form
         where deleted = false and form_type = #{formType} and status = 1
         order by id
        """)
    List<String> pendingExts(@Param("formType") int formType);

    @Select("""
        select exists(
          select 1 from hros_approval_form f
           where f.deleted = false and f.form_type = #{formType} and f.status = 1
             and f.ext @> cast(#{probe} as jsonb))
        """)
    boolean existsPending(@Param("formType") int formType, @Param("probe") String probe);

    /**
     * 未付清结算: 该项目的非草稿结算申请存在未删行, 且未走到「已结算(5) + 已并入支付成功(3)结算单」终态。
     * 未成单的已结算申请、审批中/已回退、以及并入未支付结算单的都拦; 草稿 (0) 不拦 (ADR-0022)。
     */
    @Select("""
        select a.code from settle_apply a
         where a.project_id = #{projectId} and a.deleted = false
           and a.status <> 0
           and (a.status <> 5 or not exists (
                 select 1 from settle_bill_apply ba
                   join settle_bill b on b.id = ba.bill_id and b.deleted = false
                  where ba.apply_id = a.id and b.status = 3))
         order by a.id
        """)
    List<String> openSettles(@Param(ProjectConstants.PARAM_PROJECT_ID) long projectId);

    /** 已录入客户结算 (任一未删客户结算期即拦) */
    @Select("""
        select 'CS-' || c.id from settle_customer c
         where c.project_id = #{projectId} and c.deleted = false
         order by c.id
        """)
    List<String> customerSettles(@Param(ProjectConstants.PARAM_PROJECT_ID) long projectId);

    /** 未删除项目专项费用 (fin_expense kind=project) */
    @Select("""
        select e.code from fin_expense e
         where e.project_id = #{projectId} and e.deleted = false and e.kind = 'project'
         order by e.id
        """)
    List<String> projectSpecialExpenses(@Param(ProjectConstants.PARAM_PROJECT_ID) long projectId);

    /** 未回款应收 (status < 2 已回款) */
    @Select("""
        select r.code from fin_receivable r
         where r.project_id = #{projectId} and r.deleted = false and r.status < 2
         order by r.id
        """)
    List<String> unpaidReceivables(@Param(ProjectConstants.PARAM_PROJECT_ID) long projectId);

    /** 未收款发票 (pay_state = 0 未收款) */
    @Select("""
        select i.invoice_no from fin_invoice i
         where i.project_id = #{projectId} and i.deleted = false and i.pay_state = 0
         order by i.id
        """)
    List<String> unpaidInvoices(@Param(ProjectConstants.PARAM_PROJECT_ID) long projectId);

    /** 未付款报销 (state 0 待财务 / 1 待总经办 / 2 待付款) */
    @Select("""
        select r.code from reim_reimbursement r
         where r.project_id = #{projectId} and r.deleted = false and r.state in (0, 1, 2)
         order by r.id
        """)
    List<String> unpaidReimbursements(@Param(ProjectConstants.PARAM_PROJECT_ID) long projectId);

    /** 进行中基地任务 (status 1 进行中) */
    @Select("""
        select t.title from base_task t
         where t.project_id = #{projectId} and t.deleted = false and t.status = 1
         order by t.id
        """)
    List<String> runningBaseTasks(@Param(ProjectConstants.PARAM_PROJECT_ID) long projectId);
}