package com.jc.oa.task.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 任务单 (V188 task_main): 一人一行 —— 组下发 = 每人一份独立任务, batch_no 只做归批展示
 * 与整批撤回; 自记任务 = 发起人 = 目标人的普通行 (不另立表)。
 *
 * <p>状态三档 (1 进行中 / 2 已完成 / 3 已撤回) 只经完成/撤回两个动作口流转, 编辑不碰 status;
 * 逾期与临期不落库 (查询现算)。发起人/目标人名与目标部门都是<b>快照</b> (列表零 join),
 * 改名不回填历史行 —— 待办要的是「当时发给谁」。</p>
 */
@Getter
@Setter
@TableName("task_main")
public class TaskMainEntity extends BaseEntity {

    /** 批号 TK-&lt;epoch 毫秒&gt; (同一次下发共享) */
    private String batchNo;

    /** 任务标题 */
    private String title;

    /** 任务说明 */
    private String description;

    /** 紧急程度 1 普通 / 2 重要 / 3 紧急 */
    private Integer priority;

    /** 发起人 sys_user.id */
    private Long initiatorId;

    /** 发起人显示名快照 */
    private String initiatorName;

    /** 目标人 sys_user.id */
    private Long assigneeId;

    /** 目标人显示名快照 */
    private String assigneeName;

    /** 目标人部门名快照 (可空) */
    private String assigneeDept;

    /** 期望完成时刻 (可空; 只填日期 = 当天 23:59) */
    private LocalDateTime dueAt;

    /** 状态 1 进行中 / 2 已完成 / 3 已撤回 */
    private Integer status;

    /** 完成时刻 (仅 status=2) */
    private LocalDateTime completedAt;

    /** 完成备注 (目标人填, 完成后不可改) */
    private String completeNote;

    /** 撤回时刻 (仅 status=3) */
    private LocalDateTime retractedAt;

    /** 撤回原因 (选填) */
    private String retractReason;
}
