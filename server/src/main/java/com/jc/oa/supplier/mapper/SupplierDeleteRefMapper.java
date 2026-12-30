package com.jc.oa.supplier.mapper;

import java.util.List;
import com.jc.oa.supplier.SupplierConstants;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 供应商删除只读反查投影 (禁写): 审批在途探测 (hros_approval_form) + 删除引用闸
 * (未付清结算申请/结算单、活跃项目计价挂接、待确认变更申请)。跨域读走消费域 *RefMapper,
 * 无聚合 (Java 计数并点名编号)。
 */
@Mapper
public interface SupplierDeleteRefMapper {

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

    /** 未付清结算申请 (同项目口径: 非草稿且未到「已结算(5) + 并入支付成功(3)结算单」终态的都拦; ADR-0022 排除草稿) */
    @Select("""
        select a.code from settle_apply a
         where a.supplier_id = #{supplierId} and a.deleted = false
           and a.status <> 0
           and (a.status <> 5 or not exists (
                 select 1 from settle_bill_apply ba
                   join settle_bill b on b.id = ba.bill_id and b.deleted = false
                  where ba.apply_id = a.id and b.status = 3))
         order by a.id
        """)
    List<String> openSettleApplies(@Param(SupplierConstants.PARAM_SUPPLIER_ID) long supplierId);

    /** 审批中结算申请 (待商务/待供应商确认/待总经办/待财务) */
    @Select("""
        select a.code from settle_apply a
         where a.supplier_id = #{supplierId} and a.deleted = false
           and a.status in (1, 2, 3, 4)
         order by a.id
        """)
    List<String> pendingSettleApplies(@Param(SupplierConstants.PARAM_SUPPLIER_ID) long supplierId);

    /** 已结算但未挂进在用结算单的申请 (已退回单据不算占用) */
    @Select("""
        select a.code from settle_apply a
         where a.supplier_id = #{supplierId} and a.deleted = false and a.status = 5
           and not exists (
                 select 1 from settle_bill_apply ba
                   join settle_bill b on b.id = ba.bill_id and b.deleted = false
                  where ba.apply_id = a.id and b.status <> 7)
         order by a.id
        """)
    List<String> settledUnbilledApplies(@Param(SupplierConstants.PARAM_SUPPLIER_ID) long supplierId);

    /** 未付清在用结算单绑定的收款账户投影 (accountId=0 表示旧载体备用账户, 按快照账号匹配) */
    record OpenBillAccountRef(Long supplierId, Long accountId, String bankSnapshot,
            String accountSnapshot, String code) {
    }

    @Select("""
        select b.supplier_id as supplierId, b.account_id as accountId, b.bank_snapshot as bankSnapshot,
               b.account_snapshot as accountSnapshot, b.code as code
          from settle_bill b
         where b.supplier_id = #{supplierId} and b.deleted = false
           and b.status not in (3, 7)
         order by b.id
        """)
    List<OpenBillAccountRef> openBillAccounts(@Param(SupplierConstants.PARAM_SUPPLIER_ID) long supplierId);

    /** 全量未付清在用结算单绑定账户投影 (SupplierQueryService.rows 批量装载防 N+1) */
    @Select("""
        select b.supplier_id as supplierId, b.account_id as accountId, b.bank_snapshot as bankSnapshot,
               b.account_snapshot as accountSnapshot, b.code as code
          from settle_bill b
         where b.deleted = false
           and b.status not in (3, 7)
         order by b.supplier_id, b.id
        """)
    List<OpenBillAccountRef> allOpenBillAccounts();

    /** 未付清结算单 (排除 3 支付成功 与 7 已退回) */
    @Select("""
        select b.code from settle_bill b
         where b.supplier_id = #{supplierId} and b.deleted = false
           -- 3=支付成功 / 7=已退回
           and b.status not in (3, 7)
         order by b.id
        """)
    List<String> openSettleBills(@Param(SupplierConstants.PARAM_SUPPLIER_ID) long supplierId);

    /** 活跃项目计价挂接 (未终止项目 status<>6 的 prj_pricing.supplier_id 引用; 已终止项目历史不拦) */
    @Select("""
        select distinct p.code from prj_pricing g
          join prj_project p on p.id = g.project_id and p.deleted = false and p.status <> 6
         where g.supplier_id = #{supplierId} and g.deleted = false
         order by p.code
        """)
    List<String> activeProjectPricing(@Param(SupplierConstants.PARAM_SUPPLIER_ID) long supplierId);

    /** 待商务确认的变更申请 (state = 待商务确认) */
    @Select("""
        select r.code from sup_change_req r
         where r.supplier_id = #{supplierId} and r.deleted = false and r.state = #{state}
         order by r.id
        """)
    List<String> pendingChangeReqs(@Param(SupplierConstants.PARAM_SUPPLIER_ID) long supplierId,
            @Param("state") String state);
}