package com.jc.oa.supplier.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/**
 * 供应商经验/案例 (V31 sup_exp; 详情「经验」页签)。
 * amount_wan (万元) → 前端 amount (JSON number, 读侧 outNum)。
 */
@Getter
@Setter
@TableName("sup_exp")
public class SupExpEntity extends BaseEntity {

    private Long supplierId;

    /** 案例名 */
    private String name;

    /** 简介 (如 日均 20 万条) */
    private String intro;

    /** 合作方 → 前端 party */
    private String party;

    /** 量级 → 前端 scale */
    private String scale;

    /** 金额(万) → 前端 amount */
    private BigDecimal amountWan;

    /** 展示序 (sort_no ASC) */
    private Integer sortNo;
}
