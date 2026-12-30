package com.jc.oa.task.notify;

import com.jc.oa.msg.notify.NotifyCatalog;
import com.jc.oa.msg.notify.NotifyConstants;
import com.jc.oa.msg.notify.NotifyTemplateSource;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 任务中心模板登记 (六枚): 下发 / 临期 / 逾期催办 / 完成 / 改期 / 撤回。
 *
 * <p>变量集类型化, 调用方只能按下面的 Vars 形状给值; 正文在库 (V189),
 * 受众一律 RECEIVERS (由事件方现算收件人写进 scope, 不走角色/权限点解析 ——
 * 一条任务的收件人是「这一行的目标人/发起人」, 与岗位无关)。</p>
 *
 * <p>每个 Vars 的 {@code values()} 都带一个正文契约之外的 {@code taskId}: 模板正文里没有
 * 任务编号可写, 它只喂路由的 jump_url 渲染 ({@code /tasks?focus={taskId}})。契约校验只比对
 * 标题+正文的占位符集合与声明变量集合, 多出来的键不影响 (见 NotifyWriteService#send)。</p>
 */
@Component
public class TaskNotifyTemplateSource implements NotifyTemplateSource {

    private static final NotifyCatalog.Var V_INITIATOR = new NotifyCatalog.Var(
            TaskNotifyConstants.VAR_INITIATOR_NAME, TaskNotifyConstants.LABEL_INITIATOR_NAME,
            NotifyConstants.VAR_TYPE_TEXT, TaskNotifyConstants.SAMPLE_INITIATOR_NAME);
    private static final NotifyCatalog.Var V_TASK_TITLE = new NotifyCatalog.Var(
            TaskNotifyConstants.VAR_TASK_TITLE, TaskNotifyConstants.LABEL_TASK_TITLE,
            NotifyConstants.VAR_TYPE_TEXT, TaskNotifyConstants.SAMPLE_TASK_TITLE);
    private static final NotifyCatalog.Var V_DUE_TEXT = new NotifyCatalog.Var(
            TaskNotifyConstants.VAR_DUE_TEXT, TaskNotifyConstants.LABEL_DUE_TEXT,
            NotifyConstants.VAR_TYPE_TEXT, TaskNotifyConstants.SAMPLE_DUE_TEXT);
    private static final NotifyCatalog.Var V_ASSIGNEE = new NotifyCatalog.Var(
            TaskNotifyConstants.VAR_ASSIGNEE_NAME, TaskNotifyConstants.LABEL_ASSIGNEE_NAME,
            NotifyConstants.VAR_TYPE_TEXT, TaskNotifyConstants.SAMPLE_ASSIGNEE_NAME);
    private static final NotifyCatalog.Var V_NOTE = new NotifyCatalog.Var(
            TaskNotifyConstants.VAR_NOTE, TaskNotifyConstants.LABEL_NOTE,
            NotifyConstants.VAR_TYPE_TEXT, TaskNotifyConstants.SAMPLE_NOTE);
    private static final NotifyCatalog.Var V_REASON = new NotifyCatalog.Var(
            TaskNotifyConstants.VAR_REASON, TaskNotifyConstants.LABEL_REASON,
            NotifyConstants.VAR_TYPE_TEXT, TaskNotifyConstants.SAMPLE_REASON);

    private static final List<NotifyCatalog.Var> DISPATCH_VARS = List.of(V_INITIATOR, V_TASK_TITLE, V_DUE_TEXT);
    private static final List<NotifyCatalog.Var> DUE_VARS = List.of(V_TASK_TITLE, V_DUE_TEXT);
    private static final List<NotifyCatalog.Var> DONE_VARS = List.of(V_ASSIGNEE, V_TASK_TITLE, V_NOTE);
    private static final List<NotifyCatalog.Var> RETRACT_VARS = List.of(V_INITIATOR, V_TASK_TITLE, V_REASON);

    public static final NotifyCatalog.Template<DispatchVars> DISPATCH =
            new NotifyCatalog.Template<>(TaskNotifyConstants.TPL_DISPATCH, DISPATCH_VARS);
    public static final NotifyCatalog.Template<DueVars> DUE_SOON =
            new NotifyCatalog.Template<>(TaskNotifyConstants.TPL_DUE_SOON, DUE_VARS);
    public static final NotifyCatalog.Template<DueVars> OVERDUE =
            new NotifyCatalog.Template<>(TaskNotifyConstants.TPL_OVERDUE, DUE_VARS);
    public static final NotifyCatalog.Template<DoneVars> DONE =
            new NotifyCatalog.Template<>(TaskNotifyConstants.TPL_DONE, DONE_VARS);
    public static final NotifyCatalog.Template<DueVars> RESCHEDULE =
            new NotifyCatalog.Template<>(TaskNotifyConstants.TPL_RESCHEDULE, DUE_VARS);
    public static final NotifyCatalog.Template<RetractVars> RETRACT =
            new NotifyCatalog.Template<>(TaskNotifyConstants.TPL_RETRACT, RETRACT_VARS);

    @Override
    public List<NotifyCatalog.Template<?>> templates() {
        return List.of(DISPATCH, DUE_SOON, OVERDUE, DONE, RESCHEDULE, RETRACT);
    }

    /** 下发变量 (dueText = 期望完成时间文案, 未填「未设置」) */
    public record DispatchVars(long taskId, String initiatorName, String taskTitle, String dueText)
            implements NotifyCatalog.Vars {

        @Override
        public Map<String, String> values() {
            return Map.of(TaskNotifyConstants.VAR_INITIATOR_NAME, initiatorName,
                    TaskNotifyConstants.VAR_TASK_TITLE, taskTitle,
                    TaskNotifyConstants.VAR_DUE_TEXT, dueText,
                    TaskNotifyConstants.VAR_TASK_ID, String.valueOf(taskId));
        }
    }

    /** 临期/逾期/改期变量 (同一张形状) */
    public record DueVars(long taskId, String taskTitle, String dueText) implements NotifyCatalog.Vars {

        @Override
        public Map<String, String> values() {
            return Map.of(TaskNotifyConstants.VAR_TASK_TITLE, taskTitle,
                    TaskNotifyConstants.VAR_DUE_TEXT, dueText,
                    TaskNotifyConstants.VAR_TASK_ID, String.valueOf(taskId));
        }
    }

    /** 完成变量 (note = 备注段, 无备注为空串) */
    public record DoneVars(long taskId, String assigneeName, String taskTitle, String note)
            implements NotifyCatalog.Vars {

        @Override
        public Map<String, String> values() {
            return Map.of(TaskNotifyConstants.VAR_ASSIGNEE_NAME, assigneeName,
                    TaskNotifyConstants.VAR_TASK_TITLE, taskTitle,
                    TaskNotifyConstants.VAR_NOTE, note,
                    TaskNotifyConstants.VAR_TASK_ID, String.valueOf(taskId));
        }
    }

    /** 撤回变量 (reason = 原因段, 未填为空串) */
    public record RetractVars(long taskId, String initiatorName, String taskTitle, String reason)
            implements NotifyCatalog.Vars {

        @Override
        public Map<String, String> values() {
            return Map.of(TaskNotifyConstants.VAR_INITIATOR_NAME, initiatorName,
                    TaskNotifyConstants.VAR_TASK_TITLE, taskTitle,
                    TaskNotifyConstants.VAR_REASON, reason,
                    TaskNotifyConstants.VAR_TASK_ID, String.valueOf(taskId));
        }
    }
}
