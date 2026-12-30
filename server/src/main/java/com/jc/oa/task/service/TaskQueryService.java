package com.jc.oa.task.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.common.security.LoginPrincipal;
import com.jc.oa.task.TaskConstants;
import com.jc.oa.task.TaskErrorCode;
import com.jc.oa.task.TaskProps;
import com.jc.oa.task.dto.TaskCountsView;
import com.jc.oa.task.dto.TaskRowView;
import com.jc.oa.task.entity.TaskMainEntity;
import com.jc.oa.task.entity.TaskReminderEntity;
import com.jc.oa.task.factory.TaskFactory;
import com.jc.oa.task.mapper.TaskMainMapper;
import com.jc.oa.task.mapper.TaskReminderMapper;
import com.jc.oa.task.mapper.TaskUserRefMapper;
import com.jc.oa.task.mapping.TaskMapping;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 任务中心读服务: 三视图行集 + 统计卡 + 行装配 (批内进度/提醒计划随行带出) + 人档反查。
 *
 * <p>三视图 = 同一张表的三个谓词面, 不是三套查询: recv 传 assigneeId, init 传 initiatorId,
 * all 两个都空且<b>必须先过功能点</b> {@link TaskConstants#MANAGE_POINT} (TASK-1015) ——
 * 读键 {@code task} 只管「这个键发不发」, 谁能在页面里点开「全部任务」是功能点的事。</p>
 *
 * <p>行装配只走 {@link TaskMapping} (逾期/临期/批内进度/提醒文案全在映射层算, 本类不碰时间比较)。
 * 详情抽屉不回读第二支端点: 一行的提醒计划随列表下发, 打开即渲染。</p>
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class TaskQueryService {

    private final TaskMainMapper taskMapper;
    private final TaskReminderMapper reminderMapper;
    private final TaskUserRefMapper userRefMapper;
    private final PointGate points;
    private final TaskProps props;

    /** 一屏数据 (行 + 统计卡); 统计卡与行集同视图同关键字, 不随状态筛选 */
    public record TasksPage(List<TaskRowView> rows, TaskCountsView counts) {
    }

    /** 列表: 视图 × 状态 × 关键字 (关键字空 = 不筛) */
    public TasksPage page(String tab, String status, String keyword) {
        LoginPrincipal actor = ActorUtils.require();
        String view = viewOf(tab);
        Long assigneeId = TaskConstants.TAB_RECV.equals(view) ? actor.userId() : null;
        Long initiatorId = TaskConstants.TAB_INIT.equals(view) ? actor.userId() : null;
        if (TaskConstants.TAB_ALL.equals(view) && !points.holds(TaskConstants.MANAGE_POINT)) {
            throw TaskErrorCode.MANAGE_DENIED.of();
        }
        Integer statusCode = TaskFactory.statusCode(status);
        String kw = OaTexts.blankToNull(OaTexts.trim(keyword));
        LocalDateTime now = OaTime.now();
        LocalDateTime soon = now.plusHours(props.dueSoonHours());
        List<TaskMainEntity> rows = taskMapper.search(assigneeId, initiatorId, statusCode, kw);
        TaskMainMapper.CountsRow counts = taskMapper.counts(assigneeId, initiatorId, kw, now, soon);
        return new TasksPage(view(rows, now, soon),
                new TaskCountsView(counts.pending(), counts.dueSoon(), counts.overdue()));
    }

    /** 行装配 (写后回执与详情复用; 时刻取调用时当下) */
    public List<TaskRowView> view(List<TaskMainEntity> rows) {
        LocalDateTime now = OaTime.now();
        return view(rows, now, now.plusHours(props.dueSoonHours()));
    }

    /** 人档反查 (下发校验与姓名/部门快照同源; 缺行 = 已删账号) */
    public List<TaskUserRefMapper.PersonRow> people(List<Long> ids) {
        return ids.isEmpty() ? List.of() : userRefMapper.people(TaskFactory.csv(ids));
    }

    private List<TaskRowView> view(List<TaskMainEntity> rows, LocalDateTime now, LocalDateTime soon) {
        if (rows.isEmpty()) {
            return List.of();
        }
        return TaskMapping.rows(rows, batchStatsOf(rows), remindersOf(rows), now, soon);
    }

    private Map<String, TaskMainMapper.BatchCountRow> batchStatsOf(List<TaskMainEntity> rows) {
        List<String> batches = rows.stream().map(TaskMainEntity::getBatchNo)
                .filter(Objects::nonNull).distinct().toList();
        if (batches.isEmpty()) {
            return Map.of();
        }
        Map<String, TaskMainMapper.BatchCountRow> out = new LinkedHashMap<>();
        for (TaskMainMapper.BatchCountRow row : taskMapper.batchStats(
                String.join(TaskConstants.SEPARATOR_CSV, batches))) {
            out.put(row.batchNo(), row);
        }
        return out;
    }

    private Map<Long, List<TaskReminderEntity>> remindersOf(List<TaskMainEntity> rows) {
        List<Long> ids = rows.stream().map(TaskMainEntity::getId).filter(Objects::nonNull).toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        return reminderMapper.selectList(Wrappers.<TaskReminderEntity>lambdaQuery()
                        .in(TaskReminderEntity::getTaskId, ids)
                        .orderByAsc(TaskReminderEntity::getId))
                .stream()
                .collect(Collectors.groupingBy(TaskReminderEntity::getTaskId));
    }

    /** 视图码归依: 省略 = 我收到的; 不认识的值出 TASK-1019 (不静默回落到某个视图) */
    private static String viewOf(String tab) {
        String value = OaTexts.blankToNull(OaTexts.trim(tab));
        if (value == null) {
            return TaskConstants.TAB_RECV;
        }
        if (TaskConstants.TAB_RECV.equals(value) || TaskConstants.TAB_INIT.equals(value)
                || TaskConstants.TAB_ALL.equals(value)) {
            return value;
        }
        throw TaskErrorCode.FILTER_BAD.of();
    }
}
