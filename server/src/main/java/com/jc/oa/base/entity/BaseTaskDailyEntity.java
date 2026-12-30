package com.jc.oa.base.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/**
 * 任务日报 (V219 base_task_daily; V233 单量简化): 任务一任务一单位, 人×任务×日一行只记单量,
 * 同天重填覆盖; 未结月任意补填。非出勤天允许填 (加班情形, 负责人把关);
 * 超量值不落库 —— 点结时按 Σ max(0, 当日量 − 任务保底量) 现算冻结进月结。
 */
@Getter
@Setter
@TableName("base_task_daily")
public class BaseTaskDailyEntity extends BaseEntity {

    /** 任务 id (base_task) */
    private Long taskId;

    /** 员工 id (hros_employee) */
    private Long empId;

    /** 员工姓名快照 */
    private String empName;

    /** 日报日 (不能晚于今天) */
    private LocalDate reportDate;

    /** 当日单量 */
    private BigDecimal qty;
}
