package com.jc.oa.project.service;

import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.project.entity.DailyReportLogEntity;
import com.jc.oa.project.entity.PrjChangeLogEntity;
import com.jc.oa.project.entity.PrjStatusLogEntity;
import com.jc.oa.project.mapper.DailyReportLogMapper;
import com.jc.oa.project.mapper.PrjChangeLogMapper;
import com.jc.oa.project.mapper.PrjStatusLogMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.project.enums.ProjectLogActionEnum;

/**
 * 项目域留痕统一出口: change_log (logs/pricingLogs/urges 三投影同表) + status_log (状态机权威)
 * + daily_report_log。act 文案与契约 §2 逐字一致; 操作人 = 会话 nickname (A4, 禁前端传)。
 */
@Component
@Transactional
@RequiredArgsConstructor
public class ProjectLogWriter {

    private final PrjChangeLogMapper changeLogMapper;
    private final PrjStatusLogMapper statusLogMapper;
    private final DailyReportLogMapper dailyLogMapper;
    private final ProjectDeleteValidator deleteValidator;

    /** 操作留痕一行 (action 值域单点 {@link ProjectLogActionEnum}; target 供 pricingLogs/urges 分流) */
    public void change(long projectId, ProjectLogActionEnum action, String target, String from, String to, String detail) {
        deleteValidator.assertNotPendingDelete(projectId);
        PrjChangeLogEntity row = new PrjChangeLogEntity();
        row.setProjectId(projectId);
        row.setAction(action.code());
        row.setTarget(target);
        row.setOldValue(from);
        row.setNewValue(to);
        row.setDetail(detail);
        changeLogMapper.insert(row);
    }

    /** 状态机留痕一行 (推进/终止双写之一, append-only) */
    public void status(long projectId, Integer oldStatus, Integer newStatus, String reason) {
        deleteValidator.assertNotPendingDelete(projectId);
        PrjStatusLogEntity row = new PrjStatusLogEntity();
        row.setProjectId(projectId);
        row.setOldStatus(oldStatus);
        row.setNewStatus(newStatus);
        row.setReason(reason);
        statusLogMapper.insert(row);
    }

    /** 日报留痕一行 (operator 列直存显示名; action 值域单点 {@link ProjectLogActionEnum}) */
    public void daily(long reportId, ProjectLogActionEnum action, String detail, String operator) {
        DailyReportLogEntity row = new DailyReportLogEntity();
        row.setReportId(reportId);
        row.setAction(action.code());
        row.setDetail(detail);
        row.setOperatorName(operator);
        dailyLogMapper.insert(row);
    }

    /** 会话操作人显示名 (日报 by / operator 用); 提取单源 {@link ActorUtils}, 无会话兜底「系统」 */
    public static String currentName() {
        return ActorUtils.nicknameOrSystem();
    }
}
