package com.jc.oa.project.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 执行环节一级明细 (V297 prj_pricing_line): 环节 + 组合模板, 纯汇总头
 * (done = Σ二级组合 done, 禁一级独立写量); 二级组合行存在后模板锁定。
 */
@Getter
@Setter
@TableName("prj_pricing_line")
public class PrjPricingLineEntity extends BaseEntity {

    private Long projectId;

    /** 执行环节 (客户环节 stages 合集之一) */
    private String stage;

    /** 所属客户计价行 (V346 prj_customer_pricing.id) */
    private Long customerPricingId;

    /** 组合模板 (prj_combo_template.id; 空 = 未选模板) */
    private Long templateId;

    /** 排序 (手动排, 新行尾插) */
    private Integer sortNo;
}
