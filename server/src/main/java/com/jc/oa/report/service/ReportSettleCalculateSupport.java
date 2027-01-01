package com.jc.oa.report.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.attendance.service.AttendanceReportCalendarQuery;
import com.jc.oa.hros.attendance.service.AttendanceReportCalendarQuery.MemberRow;
import com.jc.oa.hros.attendance.service.AttendanceReportCalendarQuery.SettlePeriod;
import com.jc.oa.hros.personnel.service.PersonnelLeaveDateQuery;
import com.jc.oa.hros.personnel.service.PersonnelLeaveDateQuery.LastWorkDayRow;
import com.jc.oa.report.ReportConstants;
import com.jc.oa.report.entity.ReportSettleRowEntity;
import com.jc.oa.report.entity.WorkReportWhitelistEntity;
import com.jc.oa.report.mapper.WorkReportMapper;
import com.jc.oa.report.mapper.WorkReportWhitelistMapper;
import com.jc.oa.report.service.support.ReportSettleAmountSupport;
import com.jc.oa.report.service.support.ReportSettleFactsSupport;
import com.jc.oa.report.service.support.ReportSettleJudgeSupport;
import com.jc.oa.report.service.support.ReportSettleJudgeSupport.DateEntry;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 日报结算计算编排 (纯编排, 判定在 ReportSettleJudgeSupport): 考勤组成员 × 结算月 →
 * 装载工作汇报首交事实 + 日历事实 → 逐人判定 → 人月行 (系统次数与系统金额, 调整次数由写服务合并)。
 * 成员圈定 = 考勤组成员且在职窗口与结算月相交 (D12/D13); 未挂组不进结算。
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ReportSettleCalculateSupport {

    /** 计算结果 (行集 + 将记漏交的人名, 确认前列示用) */
    public record CalcResult(List<ReportSettleRowEntity> rows, List<String> leaveMissNames) {
    }

    private final AttendanceReportCalendarQuery calendarQuery;
    private final PersonnelLeaveDateQuery leaveDateQuery;
    private final WorkReportMapper workReportMapper;
    private final WorkReportWhitelistMapper whitelistMapper;

    /** 算一个考勤组的周期月 (now / windowStart 由调用方给, 便于提醒/测试复用; 特殊组按 21~20 窗口) */
    public CalcResult calculate(long groupId, YearMonth month, LocalDateTime now, LocalTime windowStart) {
        SettlePeriod period = calendarQuery.settlePeriod(groupId, month);
        if (period == null) {
            return new CalcResult(List.of(), List.of());
        }
        LocalTime onTimeLine = LocalTime.parse(ReportConstants.ON_TIME_LINE);
        Map<Long, LocalDate> leaveDates = new LinkedHashMap<>();
        for (LastWorkDayRow row : leaveDateQuery.confirmedLastWorkDays()) {
            leaveDates.put(row.employeeId(), row.leaveDate());
        }
        Set<Long> whitelisted = whitelistEmployeeIds();
        List<ReportSettleRowEntity> rows = new ArrayList<>();
        List<String> leaveMissNames = new ArrayList<>();
        for (MemberRow member : calendarQuery.membersOfGroup(groupId)) {
            if (whitelisted.contains(member.employeeId())) {
                continue;
            }
            LocalDate lastWorkDay = leaveDates.get(member.employeeId());
            if (!inService(member.hireDate(), lastWorkDay, period.start(), period.end())) {
                continue;
            }
            ReportSettleJudgeSupport.MonthResult result = ReportSettleJudgeSupport.judgeWindow(
                    period.start(), period.end(), now, windowStart, onTimeLine, member.hireDate(),
                    lastWorkDay, member.scheduledGroup(),
                    ReportSettleFactsSupport.dayFacts(calendarQuery, member.employeeId()),
                    ReportSettleFactsSupport.submitsOf(workReportMapper, member.sysUserId(),
                            period.start(), period.end().plusDays(ReportConstants.DEADLINE_SCAN_DAYS)));
            rows.add(rowOf(member, result));
            if (result.leaveMiss()) {
                leaveMissNames.add(member.empName());
            }
        }
        return new CalcResult(rows, leaveMissNames);
    }

    /** 当前白名单员工 id 集 (整行不出现在结算名单; 加入/移出即时影响未确认月重算) */
    private Set<Long> whitelistEmployeeIds() {
        Set<Long> ids = new HashSet<>();
        for (WorkReportWhitelistEntity row : whitelistMapper.selectList(
                Wrappers.<WorkReportWhitelistEntity>lambdaQuery())) {
            ids.add(row.getEmployeeId());
        }
        return ids;
    }

    /** 在职窗口与结算月相交才进结算 (入职日空 = 不截断) */
    private static boolean inService(LocalDate hireDate, LocalDate lastWorkDay, LocalDate monthStart,
            LocalDate monthEnd) {
        if (hireDate != null && hireDate.isAfter(monthEnd)) {
            return false;
        }
        return lastWorkDay == null || !lastWorkDay.isBefore(monthStart);
    }

    /** 判定结果 → 人月行 (调整次数默认 0, 写服务合并旧行时保留) */
    private static ReportSettleRowEntity rowOf(MemberRow member, ReportSettleJudgeSupport.MonthResult result) {
        ReportSettleRowEntity row = new ReportSettleRowEntity();
        row.setEmployeeId(member.employeeId());
        row.setEmployeeName(member.empName());
        row.setShouldDays(result.shouldDays());
        row.setOnTimeDays(result.onTimeDays());
        row.setLateCount(result.lateCount());
        row.setMissCount(result.missCount());
        row.setPendingCount(result.pendingCount());
        row.setUnscheduledCount(result.unscheduledCount());
        row.setAdjLate(0);
        row.setAdjMiss(0);
        row.setLateAmount(ReportSettleAmountSupport.late(result.lateCount()));
        row.setMissAmount(ReportSettleAmountSupport.miss(result.missCount()));
        row.setTotalAmount(ReportSettleAmountSupport.late(result.lateCount())
                .add(ReportSettleAmountSupport.miss(result.missCount())));
        row.setLateDates(datesJson(result.lateEntries()));
        row.setMissDates(datesJson(result.missEntries()));
        row.setPendingDates(datesJson(result.pendingEntries()));
        row.setUnscheduledDates(datesJson(result.unscheduledEntries()));
        return row;
    }

    /** 日期清单 JSON (YYYY-MM-DD + HH:mm; 无时刻的空串) */
    private static String datesJson(List<DateEntry> entries) {
        List<SettleDateValue> values = new ArrayList<>();
        for (DateEntry entry : entries) {
            String date = OaTime.DATE.format(entry.date());
            String time = entry.time() == null ? OaConstants.EMPTY : OaTime.MINUTE.format(entry.time());
            values.add(new SettleDateValue(date, time));
        }
        return OaJsonb.write(values);
    }

    /** JSONB 存储形状 [{date,time}] */
    private record SettleDateValue(String date, String time) {
    }
}