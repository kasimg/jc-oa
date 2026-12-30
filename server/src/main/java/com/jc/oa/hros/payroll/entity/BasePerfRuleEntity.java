package com.jc.oa.hros.payroll.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/**
 * 基地项目绩效规则 (V465 base_perf_rule):
 * 按「基地 × 执行计价明细」维护唯一当前规则 (DAILY/MONTHLY, 保底量 t, 基础绩效 b 允许 0, 超额单价 x),
 * 不设生效月份或月中分段; 每次变更自动递增 version 并写入 base_perf_rule_log.
 */
@Getter
@Setter
@TableName("base_perf_rule")
public class BasePerfRuleEntity extends BaseEntity {

    /** 所属基地 ID */
    private Long baseId;

    /** 执行计价明细 ID (prj_pricing.id) */
    private Long pricingDetailId;

    /** 核算周期: DAILY 按自然日 / MONTHLY 按自然月 */
    private String cycleType;

    /** 保底量 t (>= 0) */
    private BigDecimal floorQty;

    /** 基础绩效 b (>= 0, 允许为 0) */
    private BigDecimal basePerf;

    /** 超额单价 x (>= 0, 高精度) */
    private BigDecimal overUnitPrice;

    /** 规则版本号 (从 1 递增) */
    private Integer version;

    /** 最近更新人姓名快照 */
    private String updatedByName;
}
