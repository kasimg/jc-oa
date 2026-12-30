package com.jc.oa.base.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/**
 * 任务量留痕 (V238 base_task_daily_log, 定案 15): append-only, 日报「删除重插」覆盖
 * 语义下<b>值变即落痕、不抵消</b> —— 改回原值也是两条记录如实保留, 来回痕迹即审计价值;
 * 首次填报 old_qty 为 NULL (从无到有)。操作人区分自改 (self_flag=true, 成员本人) 与
 * 代改 (false, 任务负责人/admin), 姓名快照随行。消费端 = 填报总览「修改次数」列
 * (本表计数) 与格子 ▲历史浮层; 划界: sys_op_log = HTTP 写面, 本表 = 量业务面留痕。
 */
@Getter
@Setter
@TableName("base_task_daily_log")
public class BaseTaskDailyLogEntity extends AppendOnlyEntity {

    /** 任务 id (base_task) */
    private Long taskId;

    /** 员工 id (hros_employee) */
    private Long empId;

    /** 员工姓名快照 */
    private String empName;

    /** 日报日 */
    private LocalDate reportDate;

    /** 旧量 (首次填报 = NULL) */
    private BigDecimal oldQty;

    /** 新量 */
    private BigDecimal newQty;

    /** 自改 = true (本人填) / 代改 = false (负责人/admin 代) */
    private Boolean selfFlag;

    /** 操作人姓名快照 */
    private String operatorName;
}
