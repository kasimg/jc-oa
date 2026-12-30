package com.jc.oa.task.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.task.TaskConstants;
import com.jc.oa.task.entity.TaskReminderEntity;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 任务提醒计划行 mapper: 到期行 (带任务快照) + 认领置位。
 *
 * <p>认领 = {@code update ... where id = ? and sent_at is null} 的受影响行数判定 —— 置位成功
 * 才发通知, 同一行不会被两轮/两实例重复发; 任务已转终态或目标人已停用的行同样先认领再跳过,
 * 保证永远不会被反复扫到 (软删行同理, 扫描 SQL 自带 deleted = false)。</p>
 */
@Mapper
public interface TaskReminderMapper extends BaseMapper<TaskReminderEntity> {

    /** 到期行 (join 任务快照; 任务已删的行不进结果) */
    record DueRow(long reminderId, long taskId, int position, String title, String initiatorName,
            LocalDateTime dueAt, long assigneeId, int status) {
    }

    /** 本轮到期行 (fire_at <= now 且未发未删), 按计划时刻先到先发, 上限 limit */
    @Select("""
            select r.id as reminderId, r.task_id as taskId, r.position as position,
                   m.title as title, m.initiator_name as initiatorName, m.due_at as dueAt,
                   m.assignee_id as assigneeId, m.status as status
              from task_reminder r
              join task_main m on m.id = r.task_id and m.deleted = false
             where r.deleted = false and r.sent_at is null and r.fire_at <= #{now}
             order by r.fire_at
             limit #{limit}
            """)
    List<DueRow> dueList(@Param(TaskConstants.PARAM_NOW) LocalDateTime now,
            @Param(TaskConstants.PARAM_LIMIT) int limit);

    /** 认领置位 (>0 = 本轮归我发, 0 = 已被别轮认领) */
    @Update("""
            update task_reminder set sent_at = #{now}
             where id = #{reminderId} and sent_at is null and deleted = false
            """)
    int claim(@Param(TaskConstants.PARAM_REMINDER_ID) long reminderId,
            @Param(TaskConstants.PARAM_NOW) LocalDateTime now);
}
