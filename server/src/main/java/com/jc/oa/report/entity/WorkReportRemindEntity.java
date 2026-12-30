package com.jc.oa.report.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 工作汇报每日提醒台账 (当期未交者一人一行, 行留作历史不清理)。
 * sent_at 置位即幂等 (认领式, 照 task_reminder 形; 不设分布式锁)。
 */
@Getter
@Setter
@TableName("work_report_remind")
public class WorkReportRemindEntity extends BaseEntity {

    /** 周期归属开始日 (一天一提醒) */
    private LocalDate periodDate;

    /** 未交者 sys_user.id */
    private Long userId;

    /** 实际发出/处理时刻 (非空即不再扫) */
    private LocalDateTime sentAt;
}
