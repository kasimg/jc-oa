package com.jc.oa.report.service;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.attendance.service.AttendanceReportCalendarQuery;
import com.jc.oa.hros.attendance.service.AttendanceReportCalendarQuery.MemberRow;
import com.jc.oa.hros.personnel.service.PersonnelLeaveDateQuery;
import com.jc.oa.report.ReportConstants;
import com.jc.oa.report.mapper.ReportSysConfigRefMapper;
import com.jc.oa.report.mapper.WorkReportMapper;
import com.jc.oa.report.service.support.ReportPeriodSupport;
import com.jc.oa.report.service.support.ReportSettleFactsSupport;
import com.jc.oa.report.service.support.ReportSettleJudgeSupport;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 填报页「窗口当前开着的那一篇」单源 (Q8): 应交日 X = 最近一个上班且非整天请假、
 * 起点 (17:50) 已过的日子; 状态 = 已交 / 进行中 (X 就是今天) / 补交中; 截止时间 = X 的截止日 09:30。
 * 顺延期间显示的仍是被顺延的那一篇 (周六/周日打开显示周五那篇)。
 * 提醒 (截止日是今天) 同消费本类, 口径不两写。
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ReportComposeWindowQuery {

    /** 窗口状态 (date 字段供提醒判定, 文案字段供填报页) */
    public record WindowState(LocalDate dueDate, LocalDate deadline, String dueDateText,
            String deadlineText, String windowState, boolean submitted) {
    }

    private final AttendanceReportCalendarQuery calendarQuery;
    private final PersonnelLeaveDateQuery leaveDateQuery;
    private final WorkReportMapper workReportMapper;
    private final ReportSysConfigRefMapper sysConfigRefMapper;

    /** 无窗口 (未挂考勤组/未绑员工/超长无应交日) */
    public WindowState none() {
        return new WindowState(null, null, OaConstants.EMPTY, OaConstants.EMPTY,
                ReportConstants.WINDOW_NONE, false);
    }

    /** 当前窗口状态 (sysUserId 空 = 非应交日) */
    public WindowState stateOf(Long sysUserId, LocalDateTime now) {
        if (sysUserId == null) {
            return none();
        }
        MemberRow member = calendarQuery.memberOfSysUser(sysUserId);
        if (member == null) {
            return none();
        }
        LocalDate lastWorkDay = leaveDateQuery.confirmedLastWorkDayOf(member.employeeId());
        ReportSettleJudgeSupport.DayFacts facts = ReportSettleFactsSupport.dayFacts(calendarQuery,
                member.employeeId());
        LocalDate dueDate = openDueDate(member, lastWorkDay, facts, now, periodStart());
        if (dueDate == null) {
            return none();
        }
        return windowOf(dueDate, member, lastWorkDay, facts, member.sysUserId(), now);
    }

    /** 组装窗口 (截止日空 = 待排班/再无上班日) */
    private WindowState windowOf(LocalDate dueDate, MemberRow member, LocalDate lastWorkDay,
            ReportSettleJudgeSupport.DayFacts facts, Long sysUserId, LocalDateTime now) {
        List<ReportSettleJudgeSupport.SubmitRow> submits = ReportSettleFactsSupport.submitsOf(
                workReportMapper, sysUserId, dueDate,
                dueDate.plusDays(ReportConstants.DEADLINE_SCAN_DAYS));
        ReportSettleJudgeSupport.DeadlineResult deadline = ReportSettleJudgeSupport.deadlineOf(dueDate, lastWorkDay,
                member.scheduledGroup(), facts);
        boolean submitted = submittedIn(submits, dueDate, deadline.date());
        String state = stateOf(submitted, dueDate, deadline, now.toLocalDate());
        String deadlineText = deadline.date() == null ? OaConstants.EMPTY
                : String.format(ReportConstants.FMT_DEADLINE_TEXT,
                        OaTime.DATE.format(deadline.date()).substring(5), ReportConstants.ON_TIME_LINE);
        return new WindowState(dueDate, deadline.date(), dueDate.toString(), deadlineText, state,
                submitted);
    }

    /** 状态: 已交 > (截止日不定且再无上班日) 非应交日 > 进行中/补交中 */
    private static String stateOf(boolean submitted, LocalDate dueDate,
            ReportSettleJudgeSupport.DeadlineResult deadline, LocalDate today) {
        if (submitted) {
            return ReportConstants.WINDOW_SUBMITTED;
        }
        if (deadline.date() == null && !deadline.unscheduled()) {
            return ReportConstants.WINDOW_NONE;
        }
        return dueDate.equals(today) ? ReportConstants.WINDOW_ONGOING : ReportConstants.WINDOW_MAKEUP;
    }

    /** 最近一个「窗口开着」的应交日 (向前 62 天; 起点未到继续向前) */
    private LocalDate openDueDate(MemberRow member, LocalDate lastWorkDay,
            ReportSettleJudgeSupport.DayFacts facts, LocalDateTime now, LocalTime start) {
        LocalDate today = now.toLocalDate();
        for (int i = 0; i <= ReportConstants.WINDOW_LOOKBACK_DAYS; i++) {
            LocalDate date = today.minusDays(i);
            if (member.hireDate() != null && date.isBefore(member.hireDate())) {
                return null;
            }
            if (lastWorkDay != null && date.isAfter(lastWorkDay)) {
                continue;
            }
            if (!facts.workday(date) || facts.fullLeave(date)) {
                continue;
            }
            if (date.atTime(start).isAfter(now)) {
                continue;
            }
            return date;
        }
        return null;
    }

    /** [X, D) 内有行即已交 (D 空 = 不限上界) */
    private static boolean submittedIn(List<ReportSettleJudgeSupport.SubmitRow> submits,
            LocalDate dueDate, LocalDate deadline) {
        for (ReportSettleJudgeSupport.SubmitRow row : submits) {
            if (!row.periodDate().isBefore(dueDate)
                    && (deadline == null || row.periodDate().isBefore(deadline))) {
                return true;
            }
        }
        return false;
    }

    private LocalTime periodStart() {
        return ReportPeriodSupport.startTime(
                sysConfigRefMapper.valueByKey(ReportConstants.PERIOD_START_KEY));
    }
}