package com.jc.oa.task.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.task.TaskConstants;
import com.jc.oa.task.entity.TaskReminderEntity;
import com.jc.oa.task.enums.TaskStatusEnum;
import com.jc.oa.task.factory.TaskFactory;
import com.jc.oa.task.mapper.TaskReminderMapper;
import com.jc.oa.task.mapper.TaskUserRefMapper;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 提醒计划行写服务: 下发/改期时展开计划, 终态时作废未发行, 每分钟扫一轮到期行。
 *
 * <p>幂等靠「认领置位」而不是锁: 先 {@code update ... where sent_at is null} 抢到(受影响 1 行)
 * 才发, 抢不到就跳 —— 单实例部署下这已足够, 多实例同抢也只会有一轮真的发出。任务已转终态
 * 或目标人已停用的行<b>同样先认领再跳过</b>: 否则每分钟重复扫同一条死行。</p>
 *
 * <p>改期重算 = 只作废<b>未发行</b>的行 (软删), 已发出的行留着当留痕 (抽屉里显示「已发出」);
 * 已发出的行 fire_at 必然已过, 重新展开的规则也不会再造出同一行, 不产生重复提醒。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TaskReminderWriteService {

    private final TaskReminderMapper reminderMapper;
    private final TaskUserRefMapper userRefMapper;
    private final TaskNotifier taskNotifier;

    /** 一轮扫描结果 (扫到几条 / 实际发出几条; 差额 = 已终态/目标人停用/被别轮认领) */
    public record ScanResult(int scanned, int fired) {
    }

    /** 按计划落行 (无计划 = 不提醒) */
    @Transactional
    public void plan(long taskId, List<TaskFactory.ReminderRule> rules) {
        for (TaskFactory.ReminderRule rule : rules) {
            TaskReminderEntity entity = new TaskReminderEntity();
            entity.setTaskId(taskId);
            entity.setPosition(rule.position());
            entity.setOffsetValue(rule.offsetValue());
            entity.setOffsetUnit(rule.offsetUnit());
            entity.setFireAt(rule.fireAt());
            reminderMapper.insert(entity);
        }
    }

    /** 改期/编辑重算: 作废未发行行后按新计划重建 (已发行行留痕不动) */
    @Transactional
    public void replace(long taskId, List<TaskFactory.ReminderRule> rules) {
        discardUnsent(taskId);
        plan(taskId, rules);
    }

    /** 任务转终态 (完成/撤回): 作废全部未发行计划行 */
    @Transactional
    public void voidUnsent(long taskId) {
        discardUnsent(taskId);
    }

    /** 扫描到期行并发出提醒 (扫描器每分钟调一次) */
    @Transactional
    public ScanResult fireDue() {
        LocalDateTime now = OaTime.now();
        List<TaskReminderMapper.DueRow> rows = reminderMapper.dueList(now, TaskConstants.SCAN_LIMIT);
        int fired = 0;
        for (TaskReminderMapper.DueRow row : rows) {
            if (reminderMapper.claim(row.reminderId(), now) == 0) {
                continue;
            }
            if (row.status() != TaskStatusEnum.RUNNING.code()) {
                log.warn(TaskConstants.WARN_REMINDER_SKIP, row.taskId(), row.reminderId());
                continue;
            }
            if (!userRefMapper.activeUserExists(row.assigneeId())) {
                log.warn(TaskConstants.WARN_REMINDER_SKIP, row.taskId(), row.reminderId());
                continue;
            }
            taskNotifier.remind(row.taskId(), row.title(), row.dueAt(), row.assigneeId(), row.position());
            fired++;
        }
        return new ScanResult(rows.size(), fired);
    }

    private void discardUnsent(long taskId) {
        reminderMapper.delete(Wrappers.<TaskReminderEntity>lambdaQuery()
                .eq(TaskReminderEntity::getTaskId, taskId)
                .isNull(TaskReminderEntity::getSentAt));
    }
}
