package com.jc.oa.hros.payroll.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/**
 * 基地项目绩效规则变更日志 (V465 base_perf_rule_log, append-only).
 */
@Getter
@Setter
@TableName("base_perf_rule_log")
public class BasePerfRuleLogEntity extends AppendOnlyEntity {

    /** 规则 ID (base_perf_rule.id) */
    private Long ruleId;

    /** 所属基地 ID */
    private Long baseId;

    /** 执行计价明细 ID */
    private Long pricingDetailId;

    /** 动作: CREATE / UPDATE / DELETE */
    private String action;

    /** 变更前版本号 */
    private Integer versionBefore;

    /** 变更后版本号 */
    private Integer versionAfter;

    /** 变更前周期 */
    private String beforeCycleType;

    /** 变更前保底量 */
    private BigDecimal beforeFloorQty;

    /** 变更前基础绩效 */
    private BigDecimal beforeBasePerf;

    /** 变更前超额单价 */
    private BigDecimal beforeOverUnitPrice;

    /** 变更后周期 */
    private String afterCycleType;

    /** 变更后保底量 */
    private BigDecimal afterFloorQty;

    /** 变更后基础绩效 */
    private BigDecimal afterBasePerf;

    /** 变更后超额单价 */
    private BigDecimal afterOverUnitPrice;

    /** 变更说明 */
    private String reason;

    /** 操作人账号 ID */
    private Long operatorId;

    /** 操作人姓名快照 */
    private String operatorName;
}
