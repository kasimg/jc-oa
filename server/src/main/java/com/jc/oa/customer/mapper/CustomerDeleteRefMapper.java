package com.jc.oa.customer.mapper;

import java.time.LocalDate;
import java.util.List;
import com.jc.oa.customer.CustomerConstants;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 客户删除只读反查投影 (禁写): 审批在途探测 (hros_approval_form) + 删除引用闸
 * (未终止项目 / 生效合同 / 未回款应收 / 未收款销项发票)。跨域读走消费域 *RefMapper 单表投影,
 * 无聚合 (计数在 Java 侧做, 附单据编号供报错点名)。
 */
@Mapper
public interface CustomerDeleteRefMapper {

    /** 在途删除申请 (form_type=2130 status=1) 的 ext 原文 (Java 侧按控件解析目标) */
    @Select("""
        select ext from hros_approval_form
         where deleted = false and form_type = #{formType} and status = 1
         order by id
        """)
    List<String> pendingExts(@Param("formType") int formType);

    /** 指定主档在途删除申请存在性 (probe = MasterDeleteSupport.probe(type, id) 的 jsonb 包含判) */
    @Select("""
        select exists(
          select 1 from hros_approval_form f
           where f.deleted = false and f.form_type = #{formType} and f.status = 1
             and f.ext @> cast(#{probe} as jsonb))
        """)
    boolean existsPending(@Param("formType") int formType, @Param("probe") String probe);

    /** 未终止项目 (status 0-5; 6=已终止不拦) */
    @Select("""
        select p.code from prj_project p
         where p.customer_id = #{customerId} and p.deleted = false and p.status <> 6
         order by p.id
        """)
    List<String> activeProjects(@Param(CustomerConstants.PARAM_CUSTOMER_ID) long customerId);

    /** 生效/草稿合同 (未终止且未到期: ended_on 空 且 (to_date 空或 >= 今天)) */
    @Select("""
        select c.no from cus_contract c
         where c.customer_id = #{customerId} and c.deleted = false
           and c.ended_on is null and (c.to_date is null or c.to_date >= #{today})
         order by c.id
        """)
    List<String> activeContracts(@Param(CustomerConstants.PARAM_CUSTOMER_ID) long customerId,
            @Param("today") LocalDate today);

    /** 已录入客户结算 (按所属项目或客户快照命中; 历史询报价记录不在此列, 不拦客户删除) */
    @Select("""
        select distinct 'CS-' || c.id from settle_customer c
          join prj_project p on p.id = c.project_id
         where c.deleted = false
           and (p.customer_id = #{customerId} or c.snapshot_customer_id = #{customerId})
         order by 1
        """)
    List<String> customerSettles(@Param(CustomerConstants.PARAM_CUSTOMER_ID) long customerId);

    /** 未回款应收 (status 0 整理中 / 1 已录入 < 2 已回款) */
    @Select("""
        select r.code from fin_receivable r
         where r.customer_id = #{customerId} and r.deleted = false and r.status < 2
         order by r.id
        """)
    List<String> unpaidReceivables(@Param(CustomerConstants.PARAM_CUSTOMER_ID) long customerId);

    /** 未收款销项发票 (direction 1 销项; pay_state 0 未收款) */
    @Select("""
        select i.invoice_no from fin_invoice i
         where i.customer_id = #{customerId} and i.deleted = false
           and i.direction = 1 and i.pay_state = 0
         order by i.id
        """)
    List<String> unpaidOutInvoices(@Param(CustomerConstants.PARAM_CUSTOMER_ID) long customerId);
}