package com.jc.oa.project.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/**
 * 客户计价行 (V346 prj_customer_pricing): 客户环节下的一项承接报价。
 * 一条客户计价行下挂多条执行计价明细 (prj_pricing.customer_pricing_id); 客户预估量与供应商人数
 * 按本行只计一次, 执行侧独立计量。
 */
@Getter
@Setter
@TableName("prj_customer_pricing")
public class PrjCustomerPricingEntity extends BaseEntity {

    private Long projectId;

    /** 客户环节 (prj_customer_stage.id) */
    private Long customerStageId;

    /** 数据类型 (客户侧, 字典 dataType) */
    private String dataType;

    /** 计价单位 (客户侧, 字典 unit) */
    private String unit;

    /** 队列 (客户侧) */
    private String queue;

    /** 计价备注 (客户侧) */
    private String remark;

    /** 承接单价 AR (客户侧) */
    private BigDecimal arPrice;

    /** 客户预估量 (每客户计价行计一次) */
    private BigDecimal estQty;

    /** 供应商人数 (每客户计价行计一次) */
    private Integer supplierHeadcount;

    /** 排序 (块内录入序) */
    private Integer sortNo;

    /** 停用标记 (V431): 停用后本行及下属执行计价明细退出新结算候选, 历史与挂载保留 */
    private Boolean disabled;
}
