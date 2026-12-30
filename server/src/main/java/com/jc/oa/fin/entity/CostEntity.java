package com.jc.oa.fin.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/**
 * 成本台账 (V19 cost; 只读, 单据侧计入快照由 seed/未来写域落库)。
 * 前端 costs 行 {month, code, amount, source}: period→month, node_id→exp_node.code,
 * source 值域 1结算 2报销 3补认 5工资 (5 为本仓扩展, 契约 §5-B)。
 */
@Getter
@Setter
@TableName("cost")
public class CostEntity extends BaseEntity {

    /** 挂 exp_node (分类树唯一口径) → 前端 code */
    private Long nodeId;

    /** 归属月 CHAR(7) → 前端 month */
    private String period;

    private BigDecimal amount;

    /** 1 结算 2 报销 3 无单据补认 4 系统拆分 5 工资代付 (扩展) → 前端 source */
    private Integer source;

    /** 项目归属 (本域快照行不用, 读侧不输出) */
    private Long projectId;

    /** 项目名快照 (读侧不输出) */
    private String projectName;

    /** 来源流水 (拆分/补认; 读侧不输出) */
    private Long flowId;
}
