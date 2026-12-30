package com.jc.oa.pricinghistory.mapper;

import java.math.BigDecimal;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 历史计价台账跨域只读投影 (禁写): 项目/客户/供应商/客户环节/执行计价明细/供应商参考价时段.
 * 只做单表无聚合查询; 历史记录写入时用当时快照, 不在读取旧账时用现价回填.
 */
@Mapper
public interface PricingHistoryRefMapper {

    /** 项目归属快照 (pm/biz_owner/customer_id) */
    record ProjectRef(Long id, String code, String name, String pm, String bizOwner, Long customerId) {
    }

    @Select("""
        select id, code, name, pm, biz_owner as bizOwner, customer_id as customerId
        from prj_project where id = #{id} and deleted = false limit 1
        """)
    ProjectRef project(@Param("id") Long id);

    /** 客户快照 (名称/行业/商务负责人) */
    record CustomerRef(Long id, String name, String industry, String bizOwner) {
    }

    @Select("""
        select id, name, industry, biz_owner as bizOwner
        from cus_customer where id = #{id} and deleted = false limit 1
        """)
    CustomerRef customer(@Param("id") Long id);

    /** 供应商快照 (名称) */
    record SupplierRef(Long id, String name) {
    }

    @Select("""
        select id, name from sup_supplier where id = #{id} and deleted = false limit 1
        """)
    SupplierRef supplier(@Param("id") Long id);

    /** 基地快照 (编码/名称) */
    record BaseRef(Long id, String code, String name) {
    }

    @Select("""
        select id, code, name from base_info where id = #{id} and deleted = false limit 1
        """)
    BaseRef base(@Param("id") Long id);

    /** 客户环节名称 */
    @Select("""
        select name from prj_customer_stage where id = #{id} and deleted = false limit 1
        """)
    String customerStageName(@Param("id") Long id);

    /** 执行计价明细快照 (类型/单位/队列/备注/执行参考价/完成量/归属客户计价行) */
    record DetailRef(Long id, Long customerPricingId, String stage, String dataType, String unit,
            String queue, String remark, BigDecimal apPrice, BigDecimal doneQty) {
    }

    @Select("""
        select d.id, d.customer_pricing_id as customerPricingId,
        coalesce(nullif(l.stage, ''), nullif(d.stage, ''), '') as stage,
        d.data_type as dataType, d.unit, d.queue, d.remark,
        d.ap_price as apPrice, d.done_qty as doneQty
        from prj_pricing d
        left join prj_pricing_line l on l.id = d.parent_line_id and l.deleted = false
        where d.id = #{id} and d.deleted = false limit 1
        """)
    DetailRef executionDetail(@Param("id") Long id);

    /** 供应商参考价行 (含时段 ranges JSONB 原文) */
    record SupplierRowRef(Long id, Long combinationRowId, Long customerPricingId, String ranges,
            BigDecimal apPrice, String dataType, String unit, String stage, String queue, String remark) {
    }

    @Select("""
        select m.id, m.combination_row_id as combinationRowId, m.customer_pricing_id as customerPricingId,
        m.ranges::text as ranges, m.ap_price as apPrice, m.data_type as dataType, m.unit,
        m.stage, m.queue, m.remark
        from prj_pricing m
        where m.project_id = #{projectId} and m.supplier_id = #{supplierId}
          and m.combination_row_id = #{executionDetailId} and m.deleted = false
        order by m.id limit 1
        """)
    SupplierRowRef supplierRow(@Param("projectId") Long projectId, @Param("supplierId") Long supplierId,
            @Param("executionDetailId") Long executionDetailId);
}
