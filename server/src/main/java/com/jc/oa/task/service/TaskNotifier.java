package com.jc.oa.task.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.msg.notify.NotifyConstants;
import com.jc.oa.msg.service.NotifyWriteService;
import com.jc.oa.task.entity.TaskMainEntity;
import com.jc.oa.task.enums.TaskReminderPositionEnum;
import com.jc.oa.task.factory.TaskFactory;
import com.jc.oa.task.mapping.TaskMapping;
import com.jc.oa.task.notify.TaskNotifyTemplateSource;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 任务中心发信单点: 六个事件各一枚模板, 收件人一律现算 (不走角色/权限点解析)。
 *
 * <p>收件人 = 事件的对侧: 下发/改期/撤回发给目标人, 完成发给发起人, 临期/逾期发给目标人。
 * <b>自记任务不给自己发</b> (发起人 = 目标人时下发/改期/撤回/完成静默跳过) —— 自己给自己
 * 派活再收到「张三给你派了个活」是纯噪声; 但临期/逾期<b>照发</b>: 那是闹钟, 不是通知,
 * 自记待办到点响一声恰恰是它唯一的价值。</p>
 *
 * <p>渠道与跳转由库里的路由决定 (V189: 三枚 push + 六枚 site, 深链 {@code /tasks?focus={taskId}});
 * 本类只给类型化变量集 + 收件人 scope, 模板/路由缺失由 NotifyWriteService 记日志跳过 (不拖回滚)。</p>
 */
@Component
@RequiredArgsConstructor
public class TaskNotifier {

    private final NotifyWriteService notify;

    /** 下发: 目标人收「新任务」 */
    public void dispatch(TaskMainEntity task) {
        if (TaskMapping.selfOf(task)) {
            return;
        }
        notify.send(TaskNotifyTemplateSource.DISPATCH, new TaskNotifyTemplateSource.DispatchVars(
                        task.getId(), OaTexts.text(task.getInitiatorName()), OaTexts.text(task.getTitle()),
                        TaskFactory.dueText(task.getDueAt())),
                receivers(task.getAssigneeId()));
    }

    /** 完成: 发起人收「任务已完成」 */
    public void done(TaskMainEntity task) {
        if (TaskMapping.selfOf(task)) {
            return;
        }
        notify.send(TaskNotifyTemplateSource.DONE, new TaskNotifyTemplateSource.DoneVars(
                        task.getId(), OaTexts.text(task.getAssigneeName()), OaTexts.text(task.getTitle()),
                        TaskFactory.noteText(task.getCompleteNote())),
                receivers(task.getInitiatorId()));
    }

    /** 改期: 目标人收「期望完成时间变更」 */
    public void reschedule(TaskMainEntity task) {
        if (TaskMapping.selfOf(task)) {
            return;
        }
        notify.send(TaskNotifyTemplateSource.RESCHEDULE, new TaskNotifyTemplateSource.DueVars(
                        task.getId(), OaTexts.text(task.getTitle()),
                        TaskFactory.dueText(task.getDueAt())),
                receivers(task.getAssigneeId()));
    }

    /** 撤回: 目标人收「任务已撤回」 */
    public void retract(TaskMainEntity task) {
        if (TaskMapping.selfOf(task)) {
            return;
        }
        notify.send(TaskNotifyTemplateSource.RETRACT, new TaskNotifyTemplateSource.RetractVars(
                        task.getId(), OaTexts.text(task.getInitiatorName()), OaTexts.text(task.getTitle()),
                        TaskFactory.reasonText(task.getRetractReason())),
                receivers(task.getAssigneeId()));
    }

    /**
     * 到期提醒 (扫描器命中计划行): 截止前 = 临期, 截止后 = 逾期催办; 两者都只发目标人,
     * 自记任务照发 (闹钟语义)。
     */
    public void remind(long taskId, String taskTitle, LocalDateTime dueAt, long assigneeId, int position) {
        TaskNotifyTemplateSource.DueVars vars = new TaskNotifyTemplateSource.DueVars(
                taskId, OaTexts.text(taskTitle), TaskFactory.dueText(dueAt));
        boolean after = TaskReminderPositionEnum.ofCode(position) == TaskReminderPositionEnum.AFTER;
        notify.send(after ? TaskNotifyTemplateSource.OVERDUE : TaskNotifyTemplateSource.DUE_SOON, vars,
                receivers(assigneeId));
    }

    private Map<String, Object> receivers(Long userId) {
        return Map.of(NotifyConstants.SCOPE_RECEIVER_IDS,
                userId == null ? List.of() : List.of(userId));
    }
}
