package com.jc.oa.project.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/**
 * 项目执行计价明细挂载基地与参考价 (V455 prj_pricing_base, ticket 03)。
 * 同一执行计价明细可同时挂载多个供应商与多个基地，按基地独立维护执行参考价 ap_price。
 */
@Getter
@Setter
@TableName("prj_pricing_base")
public class PrjPricingBaseEntity extends BaseEntity {

    private Long projectId;

    /** 执行计价明细 id (prj_pricing.id, supplier_id IS NULL) */
    private Long executionDetailId;

    /** 挂载基地 id (base_info.id) */
    private Long baseId;

    /** 所属客户计价行 (prj_customer_pricing.id) */
    private Long customerPricingId;

    /** 基地执行参考价 (NUMERIC(20,8); NULL = 价未定/改单位后已清空) */
    private BigDecimal apPrice;

    /** 排序 */
    private Integer sortNo;
}
