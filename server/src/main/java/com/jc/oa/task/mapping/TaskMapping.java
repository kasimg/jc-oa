package com.jc.oa.task.mapping;

import static com.jc.oa.common.base.OaConstants.EMPTY;
import static com.jc.oa.common.base.OaTexts.text;

import com.jc.oa.common.base.OaTime;
import com.jc.oa.task.TaskConstants;
import com.jc.oa.task.dto.TaskReminderView;
import com.jc.oa.task.dto.TaskRowView;
import com.jc.oa.task.entity.TaskMainEntity;
import com.jc.oa.task.entity.TaskReminderEntity;
import com.jc.oa.task.enums.TaskPriorityEnum;
import com.jc.oa.task.enums.TaskReminderPositionEnum;
import com.jc.oa.task.enums.TaskReminderUnitEnum;
import com.jc.oa.task.enums.TaskStatusEnum;
import com.jc.oa.task.mapper.TaskMainMapper;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 任务域读映射单源: DB 列 ↔ 行键口径全集中在这里 (照 KbFileMapping 先例)。
 *
 * <p>两个推导态只在本类算, 全仓没有第二个地方拿 due_at 比时间: {@code overdue} = 进行中且
 * 期望完成时刻已过; {@code dueSoon} = 进行中且 24 小时内到期 (与 overdue 互斥, 逾期优先)。
 * 时间文案: 期望完成到分钟 (前端表单同精度), 其余到秒 (与全局 stamp 同形); 可空文本归一 ""。</p>
 */
public final class TaskMapping {

    private TaskMapping() {
    }

    /** 行集装配 (筛选/排序在查询侧, 这里纯函数 entity→view) */
    public static List<TaskRowView> rows(List<TaskMainEntity> all,
            Map<String, TaskMainMapper.BatchCountRow> batchStats,
            Map<Long, List<TaskReminderEntity>> reminders, LocalDateTime now, LocalDateTime soon) {
        return all.stream().map(e -> row(e, batchStats.get(text(e.getBatchNo())),
                reminders.getOrDefault(e.getId(), List.of()), now, soon)).toList();
    }

    /** 单行装配 */
    public static TaskRowView row(TaskMainEntity e, TaskMainMapper.BatchCountRow batch,
            List<TaskReminderEntity> reminders, LocalDateTime now, LocalDateTime soon) {
        int status = code(e.getStatus());
        LocalDateTime dueAt = e.getDueAt();
        boolean running = status == TaskStatusEnum.RUNNING.code();
        boolean overdue = running && dueAt != null && !dueAt.isAfter(now);
        boolean dueSoon = running && !overdue && dueAt != null && !dueAt.isAfter(soon);
        long total = batch == null ? 1L : batch.total();
        long done = batch == null ? (status == TaskStatusEnum.DONE.code() ? 1L : 0L) : batch.done();
        return new TaskRowView(e.getId(), text(e.getTitle()), text(e.getDescription()),
                e.getPriority(), TaskPriorityEnum.textOf(e.getPriority()),
                e.getInitiatorId(), text(e.getInitiatorName()),
                e.getAssigneeId(), text(e.getAssigneeName()), text(e.getAssigneeDept()),
                dueText(dueAt), e.getStatus(), TaskStatusEnum.textOf(e.getStatus()),
                dateTime(e.getCompletedAt()), text(e.getCompleteNote()),
                dateTime(e.getRetractedAt()), text(e.getRetractReason()),
                dateTime(e.getCreatedAt()), overdue, dueSoon, selfOf(e), text(e.getBatchNo()),
                total, done, reminders.stream().map(TaskMapping::reminder).toList());
    }

    /** 提醒规则行装配 (文案在服务端合成, 前端只渲染) */
    public static TaskReminderView reminder(TaskReminderEntity e) {
        String positionText = TaskReminderPositionEnum.textOf(e.getPosition());
        String unitText = TaskReminderUnitEnum.textOf(e.getOffsetUnit());
        int value = code(e.getOffsetValue());
        return new TaskReminderView(e.getPosition(), positionText, e.getOffsetValue(), e.getOffsetUnit(),
                unitText, String.format(TaskConstants.FMT_REMINDER, positionText, value, unitText),
                dateTime(e.getFireAt()), e.getSentAt() != null);
    }

    /** 自记任务 (发起人 = 目标人; 通知侧据此跳过自说自话) */
    public static boolean selfOf(TaskMainEntity e) {
        return e.getInitiatorId() != null && e.getInitiatorId().equals(e.getAssigneeId());
    }

    private static int code(Integer value) {
        return value == null ? 0 : value;
    }

    private static String dueText(LocalDateTime value) {
        return value == null ? EMPTY : OaTime.MINUTE.format(value);
    }

    private static String dateTime(LocalDateTime value) {
        return value == null ? EMPTY : OaTime.DATE_TIME.format(value);
    }
}
