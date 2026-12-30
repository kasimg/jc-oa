package com.jc.oa.project.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * 计价配置锁定跨域只读投影 (ADR 0011): 结算申请引用 (链上/终态 vs 未完结)、
 * 客户结算明细引用、未删除基地任务匹配、供应商启用门户账号状态。全文件禁写, 无聚合。
 */
@Mapper
public interface PrjSettleRefMapper {

    /** 供应商 × 执行计价明细 未完结结算申请引用行 */
    record SupApplyRef(Long supplierId, Long comboId, Integer status) {
    }

    /** 未删除基地任务 计价维度三元组投影行 */
    record BaseTaskComboRef(String stage, String dataType, String unit) {
    }

    /** 组合行是否已被结算行引用 (未删) */
    @Select("""
        select exists(select 1 from settle_apply_line
        where combination_row_id = #{comboId} and deleted = false)
        """)
    boolean comboUsed(Long comboId);

    /** 项目内已被链上/已结算结算申请引用的执行计价明细 id (排除草稿 0 与已回退 6) */
    @Select("""
        select distinct l.combination_row_id
        from settle_apply_line l
        join settle_apply a on a.id = l.apply_id
        where a.project_id = #{projectId}
          and a.deleted = false
          and l.deleted = false
          and l.combination_row_id is not null
          and a.status in (1, 2, 3, 4, 5)
        """)
    List<Long> activeOrSettledComboIds(long projectId);

    /** 项目内供应商 × 执行计价明细 存在未完结非草稿结算申请 (审批中 1~4 / 已回退 6; ADR-0022 排除草稿 0) */
    @Select("""
        select distinct a.supplier_id as supplierId, l.combination_row_id as comboId, a.status as status
        from settle_apply_line l
        join settle_apply a on a.id = l.apply_id
        where a.project_id = #{projectId}
          and a.deleted = false
          and l.deleted = false
          and l.combination_row_id is not null
          and a.status in (1, 2, 3, 4, 6)
        order by a.supplier_id, l.combination_row_id, a.status
        """)
    List<SupApplyRef> unsettledSupplierApplies(long projectId);

    /** 项目内已被未删除客户结算明细引用的客户计价行 id */
    @Select("""
        select distinct l.customer_pricing_id
        from settle_customer_line l
        join settle_customer c on c.id = l.customer_id
        where c.project_id = #{projectId}
          and c.deleted = false
          and l.deleted = false
          and l.customer_pricing_id is not null
        """)
    List<Long> customerPricingUsedIds(long projectId);

    /** 项目内未删除老基地任务的 (执行环节, 数据类型, 计价单位) 三元组 (pricing_detail_id 为空的老任务) */
    @Select("""
        select distinct stage, data_type as dataType, unit
        from base_task
        where project_id = #{projectId}
          and deleted = false
          and pricing_detail_id is null
        """)
    List<BaseTaskComboRef> baseTaskCombos(long projectId);

    /** 项目内未删除基地经营任务关联的执行计价明细 id (pricing_detail_id 非空) */
    @Select("""
        select distinct pricing_detail_id
        from base_task
        where project_id = #{projectId}
          and deleted = false
          and pricing_detail_id is not null
        """)
    List<Long> baseTaskDetailIds(long projectId);

    /** 项目内存在未删除基地内部结算明细的执行计价明细 id (ticket 05) */
    @Select("""
        select distinct pricing_detail_id
        from base_internal_settlement_line
        where project_id = #{projectId}
          and deleted = false
          and pricing_detail_id is not null
        """)
    List<Long> internalSettleDetailIds(long projectId);

    /** 持有启用门户账号的供应商 id 集 (口径与 SettleRefMapper.supplierIdsWithAccount 同源) */
    @Select("""
        select distinct cast(substring(u.username from 2) as bigint) as sid
        from sys_user u
        where u.user_type = 1
          and u.status = 0
          and u.deleted = false
          and u.username ~ '^s[0-9]{4}$'
        """)
    List<Long> supplierIdsWithAccount();
}
