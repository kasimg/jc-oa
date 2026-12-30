package com.jc.oa.base.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/**
 * 月度量结明细 (V219 base_task_settle_row; V233 去金额化): 人×月行, 点结/重结时按
 * Σ max(0, 当日量 − 任务保底量) 落定并冻结 —— 薪酬域 (D 刀) 只读本列 × 任务计价组合,
 * 不感知任务域任何量规则与日报细节。
 */
@Getter
@Setter
@TableName("base_task_settle_row")
public class BaseTaskSettleRowEntity extends BaseEntity {

    /** 结算主表 id (base_task_settle) */
    private Long settleId;

    /** 员工 id (hros_employee) */
    private Long empId;

    /** 员工姓名快照 */
    private String empName;

    /** 当月超量值 = Σ max(0, 当日量 − 保底量) (点结冻结) */
    private BigDecimal overQty;
}
