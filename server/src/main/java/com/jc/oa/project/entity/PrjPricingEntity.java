package com.jc.oa.project.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/**
 * 项目计价行 (V13 prj_pricing + V31 supplier_id/ranges/base_done)。
 * 一行 = 一个计价条目: supplier_id 非空 → 供应商侧条目 (bootstrap parties 分组);
 * 为空 → 客户侧/内部条目 (bootstrap pricing)。价格区间时间线见 AGENTS.md pricing-ranges 定稿。
 */
@Getter
@Setter
@TableName(value = "prj_pricing", autoResultMap = true)
public class PrjPricingEntity extends BaseEntity {

    private Long projectId;

    /** 供应商 (parties[].sup 分组; 输出档案编号 S-xxxx, 口径见 ProjectMapping.supNo); NULL=客户侧 */
    private Long supplierId;

    /** 数据类型 → 前端 type */
    private String dataType;

    /** 计价单位 */
    private String unit;

    /** 项目环节 (来自本项目验收环节配置) */
    private String stage;

    /** 承接价 AR 客户→我司 (NULL=价未定) */
    private BigDecimal arPrice;

    /** 执行价 AP 我司→供应商 → 前端 ap (NULL=价未定, 不写 0) */
    private BigDecimal apPrice;

    /** 客户预估量 (客户侧行用) → 前端 est */
    private BigDecimal estQty;

    /** 已完成量 (客户侧行直读本列; 供应商侧行读侧现算 = base_done + Σ日报, 本列不参与) */
    private BigDecimal doneQty;

    /** 供应商人数 → 前端 people */
    private Integer supplierHeadcount;

    /** 排序 (bootstrap items/pricing 按 id ASC, 本列仅存录入序) */
    private Integer sortNo;

    /** 价格时间区间 [{ap,ar,from,to,note}] 闭区间日粒度不重叠; [] = legacy 条目走条目价 (V31) */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String ranges;

    /** 完成量基线 (日报偏移量) → 前端 baseDone; done 读侧 = 本列 + Σ日报 qty (契约 §5-B) */
    private BigDecimal baseDone;

    /** 备注 (客户侧行选填 ≤500 字; 供应商侧条目无编辑入口不写, V215) */
    private String remark;

    /** 队列 (V306 平铺行级选填单行文本 ≤100 字; 同逻辑行各环节组合行同值) */
    private String queue;

    /** 所属一级明细 (V297 prj_pricing_line.id; 二级组合行专用, 供应商 ap 挂载行为 NULL) */
    private Long parentLineId;

    /** 组合行因子取值 JSONB {factorCode: value} (V297; 业务唯一键 = 归一排序元组) */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String factorVals;

    /** 手填完成量 (V297; done = base_done + done_manual, 与日报解耦) */
    private BigDecimal doneManual;

    /** 供应商 ap 挂载行 → 项目执行计价明细 id (V297; supplier_id IS NULL 行本列为 NULL) */
    private Long combinationRowId;

    /** 所属客户计价行 (V346 prj_customer_pricing.id; 供应商挂载行同带) */
    private Long customerPricingId;

    /** 执行计价明细停用标记 (V431; 有效可用性 = 父客户计价行未停用 AND 本标记为 false) */
    private Boolean disabled;
}
