package com.jc.oa.task.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.common.security.LoginPrincipal;
import com.jc.oa.task.TaskErrorCode;
import com.jc.oa.task.TaskProps;
import com.jc.oa.task.dto.TaskCompleteRequest;
import com.jc.oa.task.dto.TaskDispatchRequest;
import com.jc.oa.task.dto.TaskEditRequest;
import com.jc.oa.task.dto.TaskRetractRequest;
import com.jc.oa.task.dto.TaskWriteView;
import com.jc.oa.task.entity.TaskMainEntity;
import com.jc.oa.task.enums.TaskStatusEnum;
import com.jc.oa.task.factory.TaskFactory;
import com.jc.oa.task.mapper.TaskMainMapper;
import com.jc.oa.task.mapper.TaskUserRefMapper;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 任务中心写服务: 下发 / 编辑 / 完成 / 撤回四动作。
 *
 * <p>授权模型 = 当事人业务闸, 不挂功能点 (用户 2026-10-30 拍板「任何人可向任何人发起」,
 * 照审批解耦刀「指派即授权」先例): 下发对任何在职账号开放; 撤回/编辑认发起人
 * ({@link TaskErrorCode#NOT_INITIATOR}/{@link TaskErrorCode#ONLY_INITIATOR_EDIT}),
 * 完成认目标人 ({@link TaskErrorCode#NOT_ASSIGNEE}), <b>admin 不免</b> —— 谁能动这条待办
 * 由这一行的 initiator_id/assignee_id 决定, 与岗位无关。</p>
 *
 * <p>一次下发 = 每人一份独立任务 (共用 batch_no): 目标人多选只是「一次填表发多人」的捷径,
 * 不是父子单据 —— 每人各自完成、各自撤回前互不影响, 批号只用于折叠展示与整批撤回。</p>
 *
 * <p>改名/改部门不回填历史 (快照即当时口径); 改期望完成时间会重算提醒计划并给目标人发改期信;
 * 完成/撤回是终态, 之后任何动作拒 TASK-1010 (改目标人这条暗道从一开始就不留: 发错人 = 撤回重发)。</p>
 */
@Service
@RequiredArgsConstructor
public class TaskWriteService {

    private final TaskMainMapper taskMapper;
    private final TaskQueryService queryService;
    private final TaskReminderWriteService reminderWriteService;
    private final TaskNotifier taskNotifier;
    private final TaskProps props;

    /** 下发: 一人一行, 同批共享 batch_no; 任一目标人不可用即整单拒 */
    @Transactional
    public TaskWriteView dispatch(TaskDispatchRequest req) {
        LoginPrincipal actor = ActorUtils.require();
        String title = TaskFactory.title(req.title());
        String description = TaskFactory.description(req.description());
        int priority = TaskFactory.priority(req.priority());
        LocalDateTime dueAt = TaskFactory.dueAt(req.dueAt());
        List<Long> assigneeIds = TaskFactory.assigneeIds(req.assigneeIds(), props);
        Map<Long, TaskUserRefMapper.PersonRow> people = peopleOf(assigneeIds);
        LocalDateTime now = OaTime.now();
        List<TaskFactory.ReminderRule> plan = TaskFactory.reminderPlan(req.reminders(), dueAt, now);
        String batchNo = TaskFactory.batchNo();
        String initiatorName = OaTexts.text(OaTexts.firstNonBlank(actor.nickname(), actor.username()));
        List<TaskMainEntity> created = new ArrayList<>();
        for (Long assigneeId : assigneeIds) {
            TaskUserRefMapper.PersonRow person = people.get(assigneeId);
            TaskMainEntity entity = new TaskMainEntity();
            entity.setBatchNo(batchNo);
            entity.setTitle(title);
            entity.setDescription(description);
            entity.setPriority(priority);
            entity.setInitiatorId(actor.userId());
            entity.setInitiatorName(initiatorName);
            entity.setAssigneeId(assigneeId);
            entity.setAssigneeName(person.displayName());
            entity.setAssigneeDept(OaTexts.blankToNull(person.deptName()));
            entity.setDueAt(dueAt);
            entity.setStatus(TaskStatusEnum.RUNNING.code());
            taskMapper.insert(entity);
            reminderWriteService.plan(entity.getId(), plan);
            created.add(entity);
        }
        created.forEach(taskNotifier::dispatch);
        return new TaskWriteView(queryService.view(created));
    }

    /** 编辑: 只有发起人, 只有进行中; 目标人不可改 (发错人 = 撤回重发) */
    @Transactional
    public TaskWriteView edit(TaskEditRequest req) {
        LoginPrincipal actor = ActorUtils.require();
        long id = TaskFactory.taskId(req.id());
        TaskMainEntity current = TaskErrorCode.NOT_FOUND.require(taskMapper.selectById(id));
        if (!Objects.equals(current.getInitiatorId(), actor.userId())) {
            throw TaskErrorCode.ONLY_INITIATOR_EDIT.of();
        }
        requireRunning(current);
        String title = TaskFactory.title(req.title());
        String description = TaskFactory.description(req.description());
        int priority = TaskFactory.priority(req.priority());
        LocalDateTime dueAt = TaskFactory.dueAt(req.dueAt());
        boolean dueChanged = !Objects.equals(current.getDueAt(), dueAt);
        taskMapper.update(null, Wrappers.<TaskMainEntity>lambdaUpdate()
                .set(TaskMainEntity::getTitle, title)
                .set(TaskMainEntity::getDescription, description)
                .set(TaskMainEntity::getPriority, priority)
                .set(TaskMainEntity::getDueAt, dueAt)
                .eq(TaskMainEntity::getId, id));
        reminderWriteService.replace(id,
                TaskFactory.reminderPlan(req.reminders(), dueAt, OaTime.now()));
        TaskMainEntity fresh = taskMapper.selectById(id);
        if (dueChanged) {
            taskNotifier.reschedule(fresh);
        }
        return new TaskWriteView(queryService.view(List.of(fresh)));
    }

    /** 完成: 只有目标人, 只有进行中; 备注一次性写入后不可改 */
    @Transactional
    public TaskWriteView complete(TaskCompleteRequest req) {
        LoginPrincipal actor = ActorUtils.require();
        long id = TaskFactory.taskId(req.id());
        TaskMainEntity current = TaskErrorCode.NOT_FOUND.require(taskMapper.selectById(id));
        if (!Objects.equals(current.getAssigneeId(), actor.userId())) {
            throw TaskErrorCode.NOT_ASSIGNEE.of();
        }
        requireRunning(current);
        LocalDateTime now = OaTime.now();
        taskMapper.update(null, Wrappers.<TaskMainEntity>lambdaUpdate()
                .set(TaskMainEntity::getStatus, TaskStatusEnum.DONE.code())
                .set(TaskMainEntity::getCompletedAt, now)
                .set(TaskMainEntity::getCompleteNote, TaskFactory.note(req.note()))
                .eq(TaskMainEntity::getId, id));
        reminderWriteService.voidUnsent(id);
        TaskMainEntity fresh = taskMapper.selectById(id);
        taskNotifier.done(fresh);
        return new TaskWriteView(queryService.view(List.of(fresh)));
    }

    /** 撤回: 单条 (id) 或整批 (batchNo); 只有发起人, 只撤进行中 */
    @Transactional
    public TaskWriteView retract(TaskRetractRequest req) {
        LoginPrincipal actor = ActorUtils.require();
        String batchNo = OaTexts.blankToNull(OaTexts.trim(req.batchNo()));
        return batchNo == null ? retractOne(actor, req) : retractBatch(actor, batchNo, req.reason());
    }

    private TaskWriteView retractOne(LoginPrincipal actor, TaskRetractRequest req) {
        long id = TaskFactory.taskId(req.id());
        TaskMainEntity current = TaskErrorCode.NOT_FOUND.require(taskMapper.selectById(id));
        if (!Objects.equals(current.getInitiatorId(), actor.userId())) {
            throw TaskErrorCode.NOT_INITIATOR.of();
        }
        requireRunning(current);
        String reason = TaskFactory.reason(req.reason());
        retractRow(current, reason);
        reminderWriteService.voidUnsent(current.getId());
        TaskMainEntity fresh = taskMapper.selectById(current.getId());
        taskNotifier.retract(fresh);
        return new TaskWriteView(queryService.view(List.of(fresh)));
    }

    private TaskWriteView retractBatch(LoginPrincipal actor, String batchNo, String rawReason) {
        List<TaskMainEntity> batch = taskMapper.selectList(Wrappers.<TaskMainEntity>lambdaQuery()
                .eq(TaskMainEntity::getBatchNo, batchNo)
                .eq(TaskMainEntity::getInitiatorId, actor.userId())
                .orderByAsc(TaskMainEntity::getId));
        List<TaskMainEntity> running = batch.stream()
                .filter(row -> TaskStatusEnum.ofCode(row.getStatus()) == TaskStatusEnum.RUNNING)
                .toList();
        if (running.isEmpty()) {
            throw TaskErrorCode.BATCH_EMPTY.of();
        }
        String reason = TaskFactory.reason(rawReason);
        for (TaskMainEntity row : running) {
            retractRow(row, reason);
            reminderWriteService.voidUnsent(row.getId());
        }
        Set<Long> justRetracted = running.stream().map(TaskMainEntity::getId).collect(Collectors.toSet());
        List<TaskMainEntity> fresh = taskMapper.selectList(Wrappers.<TaskMainEntity>lambdaQuery()
                .eq(TaskMainEntity::getBatchNo, batchNo)
                .eq(TaskMainEntity::getInitiatorId, actor.userId())
                .orderByAsc(TaskMainEntity::getId));
        fresh.stream()
                .filter(row -> justRetracted.contains(row.getId()))
                .forEach(taskNotifier::retract);
        return new TaskWriteView(queryService.view(fresh));
    }

    private void retractRow(TaskMainEntity task, String reason) {
        taskMapper.update(null, Wrappers.<TaskMainEntity>lambdaUpdate()
                .set(TaskMainEntity::getStatus, TaskStatusEnum.RETRACTED.code())
                .set(TaskMainEntity::getRetractedAt, OaTime.now())
                .set(TaskMainEntity::getRetractReason, reason)
                .eq(TaskMainEntity::getId, task.getId()));
    }

    /** 目标人索引 + 可用性闸: 缺行 (已删) 与停用同拒 TASK-1005, 整单不发半批 */
    private Map<Long, TaskUserRefMapper.PersonRow> peopleOf(List<Long> assigneeIds) {
        Map<Long, TaskUserRefMapper.PersonRow> people = queryService.people(assigneeIds).stream()
                .collect(Collectors.toMap(TaskUserRefMapper.PersonRow::userId, Function.identity()));
        for (Long assigneeId : assigneeIds) {
            TaskUserRefMapper.PersonRow person = people.get(assigneeId);
            if (person == null) {
                throw TaskErrorCode.ASSIGNEE_UNAVAILABLE.of();
            }
            if (!person.enabled()) {
                throw TaskErrorCode.ASSIGNEE_UNAVAILABLE.of();
            }
        }
        return people;
    }

    private static TaskMainEntity requireRunning(TaskMainEntity task) {
        if (TaskStatusEnum.ofCode(task.getStatus()) != TaskStatusEnum.RUNNING) {
            throw TaskErrorCode.NOT_RUNNING.of();
        }
        return task;
    }
}
