package com.jc.oa.task.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 任务提醒计划行 (V188 task_reminder): 一条规则 = 一行, 写侧按 due_at 展开 fire_at。
 *
 * <p>扫描器每分钟取 {@code fire_at <= now and sent_at is null} 的行, 先置 sent_at 再发 ——
 * 置位即幂等 (单实例部署, 不设分布式锁); 任务转终态或改期重算时未发行一并作废 (软删),
 * 已发行的保留 sent_at 留痕。</p>
 */
@Getter
@Setter
@TableName("task_reminder")
public class TaskReminderEntity extends BaseEntity {

    /** task_main.id */
    private Long taskId;

    /** 位置 1 截止前 / 2 截止后 */
    private Integer position;

    /** 偏移数量 1~9999 */
    private Integer offsetValue;

    /** 偏移单位 1 分钟 / 2 小时 / 3 天 */
    private Integer offsetUnit;

    /** 计划发出时刻 (写侧按 due_at 展开) */
    private LocalDateTime fireAt;

    /** 实际发出/作废时刻 (非空即不再扫) */
    private LocalDateTime sentAt;
}
