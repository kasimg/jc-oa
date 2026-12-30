package com.jc.oa.task.factory;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.task.TaskConstants;
import com.jc.oa.task.TaskErrorCode;
import com.jc.oa.task.TaskProps;
import com.jc.oa.task.dto.TaskReminderRuleRequest;
import com.jc.oa.task.enums.TaskPriorityEnum;
import com.jc.oa.task.enums.TaskReminderPositionEnum;
import com.jc.oa.task.enums.TaskReminderUnitEnum;
import com.jc.oa.task.enums.TaskStatusEnum;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 任务域入参工厂: 表单串 → 强类型 (时间/优先级/人/提醒计划) 与写库前的文本值域闸。
 *
 * <p>时间口径单点: 只填日期按<b>当天 23:59</b> 算 (用户 2026-10-30 拍板), 到分钟的串原样,
 * 允许过去时间 (补录遗留待办)。提醒规则在此展开 fire_at, 并且<b>已过时点的规则直接丢弃</b> ——
 * 补录一条上月到期的任务不该立刻炸出一串历史提醒。</p>
 *
 * <p>纯函数无依赖: 不注入 mapper, 不查库 (查库在 TaskQueryService/TaskWriteService)。</p>
 */
public final class TaskFactory {

    private TaskFactory() {
    }

    /** 提醒计划行 (工厂产物: 落库前还没有 task_id) */
    public record ReminderRule(int position, int offsetValue, int offsetUnit, LocalDateTime fireAt) {
    }

    /** 标题 (必填 ≤60) */
    public static String title(String raw) {
        String value = OaTexts.trim(raw);
        if (!OaTexts.hasText(value)) {
            throw TaskErrorCode.TITLE_EMPTY.of();
        }
        if (value.length() > TaskConstants.TITLE_MAX) {
            throw TaskErrorCode.TITLE_TOO_LONG.of(TaskConstants.TITLE_MAX);
        }
        return value;
    }

    /** 说明 (选填 ≤1000; 空 = null) */
    public static String description(String raw) {
        String value = OaTexts.blankToNull(OaTexts.trim(raw));
        if (value != null && value.length() > TaskConstants.DESC_MAX) {
            throw TaskErrorCode.DESC_TOO_LONG.of(TaskConstants.DESC_MAX);
        }
        return value;
    }

    /** 完成备注 (选填 ≤500; 空 = null) */
    public static String note(String raw) {
        String value = OaTexts.blankToNull(OaTexts.trim(raw));
        if (value != null && value.length() > TaskConstants.NOTE_MAX) {
            throw TaskErrorCode.NOTE_TOO_LONG.of(TaskConstants.NOTE_MAX);
        }
        return value;
    }

    /** 撤回原因 (选填 ≤200; 空 = null) */
    public static String reason(String raw) {
        String value = OaTexts.blankToNull(OaTexts.trim(raw));
        if (value != null && value.length() > TaskConstants.REASON_MAX) {
            throw TaskErrorCode.REASON_TOO_LONG.of(TaskConstants.REASON_MAX);
        }
        return value;
    }

    /**
     * 期望完成时间: 空 = null; yyyy-MM-dd = 当天 23:59; yyyy-MM-dd HH:mm[:ss] = 原值。
     * 解析失败抛 TASK-1006 (不静默按空处理 —— 静默丢截止日会让提醒悄悄不发)。
     */
    public static LocalDateTime dueAt(String raw) {
        String value = OaTexts.blankToNull(OaTexts.trim(raw));
        if (value == null) {
            return null;
        }
        if (value.length() <= TaskConstants.LEN_DATE) {
            LocalDate date = OaTime.parseDate(value);
            if (date == null) {
                throw TaskErrorCode.DUE_BAD.of();
            }
            return date.atTime(TaskConstants.DUE_END_HOUR, TaskConstants.DUE_END_MINUTE);
        }
        try {
            return LocalDateTime.parse(value, value.length() > TaskConstants.LEN_MINUTE
                    ? OaTime.DATE_TIME : OaTime.MINUTE);
        } catch (DateTimeParseException e) {
            throw TaskErrorCode.DUE_BAD.of();
        }
    }

    /** 紧急程度 (空/非法按普通; 只上色排序, 不参与提醒计算) */
    public static int priority(String raw) {
        TaskPriorityEnum value = TaskPriorityEnum.ofCode(intOrNull(raw));
        return value == null ? TaskPriorityEnum.NORMAL.code() : value.code();
    }

    /**
     * 状态筛选 (空 = 不筛); 给了但不认识的值抛 TASK-1019 —— 静默回落到「全部状态」会让
     * 用户以为筛过了, 列表却没筛。
     */
    public static Integer statusCode(String raw) {
        String value = OaTexts.blankToNull(OaTexts.trim(raw));
        if (value == null) {
            return null;
        }
        TaskStatusEnum status = TaskStatusEnum.ofCode(intOrNull(value));
        if (status == null) {
            throw TaskErrorCode.FILTER_BAD.of();
        }
        return status.code();
    }

    /** 任务 id (必填; 非数字按「不存在」拒) */
    public static long taskId(String raw) {
        String value = OaTexts.blankToNull(OaTexts.trim(raw));
        if (value == null) {
            throw TaskErrorCode.TARGET_EMPTY.of();
        }
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            throw TaskErrorCode.NOT_FOUND.of();
        }
    }

    /** 目标人 id 列表 (去重保序; 空 → TASK-1004, 超上限 → TASK-1016) */
    public static List<Long> assigneeIds(List<String> raw, TaskProps props) {
        List<Long> out = new ArrayList<>();
        for (String one : raw == null ? List.<String>of() : raw) {
            String value = OaTexts.blankToNull(OaTexts.trim(one));
            if (value == null) {
                continue;
            }
            try {
                long id = Long.parseLong(value);
                if (!out.contains(id)) {
                    out.add(id);
                }
            } catch (NumberFormatException e) {
                throw TaskErrorCode.ASSIGNEE_UNAVAILABLE.of();
            }
        }
        if (out.isEmpty()) {
            throw TaskErrorCode.ASSIGNEE_EMPTY.of();
        }
        if (out.size() > props.maxAssignees()) {
            throw TaskErrorCode.DISPATCH_TOO_MANY.of(props.maxAssignees());
        }
        return out;
    }

    /**
     * 提醒计划展开: rules == null = 未指定 → 有锚点时默认「截止前 1 天」; rules == [] = 明确
     * 不要提醒; <b>无期望完成时间时给了规则抛 TASK-1020</b> —— 提醒没有锚点, 静默丢弃会让用户
     * 以为提醒已设 (2026-10-31 拍板); 其余逐条校验值域并展开 fire_at, 已过时点的行丢弃 (补录不补发)。
     */
    public static List<ReminderRule> reminderPlan(List<TaskReminderRuleRequest> rules,
            LocalDateTime dueAt, LocalDateTime now) {
        if (dueAt == null) {
            if (rules != null && rules.stream().anyMatch(Objects::nonNull)) {
                throw TaskErrorCode.REMINDER_NO_DUE.of();
            }
            return List.of();
        }
        List<TaskReminderRuleRequest> source = rules == null ? List.of(defaultRule()) : rules;
        List<ReminderRule> out = new ArrayList<>();
        for (TaskReminderRuleRequest rule : source) {
            if (rule == null) {
                continue;
            }
            TaskReminderPositionEnum position = TaskReminderPositionEnum.ofCode(intOrNull(rule.position()));
            TaskReminderUnitEnum unit = TaskReminderUnitEnum.ofCode(intOrNull(rule.unit()));
            Integer value = intOrNull(rule.value());
            if (position == null || unit == null || value == null
                    || value < TaskConstants.OFFSET_MIN || value > TaskConstants.OFFSET_MAX) {
                throw TaskErrorCode.REMINDER_BAD.of();
            }
            LocalDateTime fireAt = shift(dueAt, position, unit, value);
            if (fireAt.isAfter(now)) {
                out.add(new ReminderRule(position.code(), value, unit.code(), fireAt));
            }
        }
        return out;
    }

    /** 批号 (同一次下发共享; 秒级毫秒戳足够单实例内唯一) */
    public static String batchNo() {
        return String.format(TaskConstants.FMT_BATCH_NO, System.currentTimeMillis());
    }

    /** 期望完成时间展示文案 (未设置 = 「未设置」) */
    public static String dueText(LocalDateTime dueAt) {
        return dueAt == null ? TaskConstants.DUE_NONE : OaTime.MINUTE.format(dueAt);
    }

    /** 完成通知的备注段 (无备注 = 空串; 有则带前导「，备注：」) */
    public static String noteText(String note) {
        return OaTexts.hasText(note) ? String.format(TaskConstants.FMT_NOTE, note) : OaConstants.EMPTY;
    }

    /** 撤回通知的原因段 (未填 = 空串; 有则带前导「，原因：」) */
    public static String reasonText(String reason) {
        return OaTexts.hasText(reason) ? String.format(TaskConstants.FMT_REASON, reason) : OaConstants.EMPTY;
    }

    /** id 列表 → CSV (mapper 的 {@code = any(string_to_array(...))} 入参) */
    public static String csv(List<Long> ids) {
        return ids.stream().map(String::valueOf).collect(Collectors.joining(TaskConstants.SEPARATOR_CSV));
    }

    private static TaskReminderRuleRequest defaultRule() {
        return new TaskReminderRuleRequest(String.valueOf(TaskConstants.DEFAULT_POSITION),
                String.valueOf(TaskConstants.DEFAULT_OFFSET_VALUE),
                String.valueOf(TaskConstants.DEFAULT_OFFSET_UNIT));
    }

    private static LocalDateTime shift(LocalDateTime dueAt, TaskReminderPositionEnum position,
            TaskReminderUnitEnum unit, int value) {
        int signed = position == TaskReminderPositionEnum.BEFORE ? -value : value;
        return switch (unit) {
            case MINUTE -> dueAt.plusMinutes(signed);
            case HOUR -> dueAt.plusHours(signed);
            case DAY -> dueAt.plusDays(signed);
        };
    }

    private static Integer intOrNull(String raw) {
        String value = OaTexts.blankToNull(OaTexts.trim(raw));
        if (value == null) {
            return null;
        }
        return OaTexts.intOr(value, null);
    }
}
