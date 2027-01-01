package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupMemberEntity;
import com.jc.oa.hros.attendance.mapper.AttendanceGroupMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceGroupMemberMapper;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 应出勤天数日历读窗口 (2026-11-10 薪酬折算扣款刀, K 型窗口: 无迁移、无历史回填):
 * 「员工×区间应出勤天数」按本域工作日历逐日判定 (与日结生成同锚
 * {@link AttendanceCalendarService#workShiftFor}: 排班制 = 当天排班, 固定制 = 特殊日期 &gt;
 * 节假日 &gt; 位图 + 挂接班次, 休息班/非出勤日不计), 不做 G7 在职区间截断、不看今天 ——
 * 月报 should_days 是「已发生的在职日结行数」, 本窗口给纯日历应然口径: 整月区间 = 全月应出勤,
 * [入职日, 月末] 区间 = 在职应出勤, 两者之差 = 中途入职折算扣款的未在职应出勤天数。
 * 消费域 payroll 算薪上下文 (PayrollCalcContextService.loadContext) 经本窗口取数, 跨域注入登记
 * DomainFacadeTest.FACADE_ALLOWLIST (评审注释点名); 一人至多一组由 partial unique 兜底 (ATT-1011)。
 * 只读, 禁写。
 */
@Service
@RequiredArgsConstructor
public class AttendanceShouldDaysQuery {

    /** 员工×区间应出勤天数行 (员工 id × 天数; 未挂考勤组不出行 = 消费侧折 0 + 警告) */
    public record ShouldDaysRow(long employeeId, int shouldDays) {
    }

    private final AttendanceGroupMemberMapper memberMapper;
    private final AttendanceGroupMapper groupMapper;
    private final AttendanceCalendarService calendarService;
    private final AttendancePeriodService periodService;

    /**
     * 全体挂组员工×区间应出勤天数 (整月区间 = 全月应出勤; 未挂组员工不在结果集)。
     * 行为钉见 PayrollV7RulesFlowTest (夹具考勤组特殊日期钉 21 天 → 日工资分母)。
     */
    @Transactional(readOnly = true)
    public List<ShouldDaysRow> shouldDaysOfMonth(LocalDate monthStart, LocalDate monthEnd) {
        List<AttendanceGroupMemberEntity> members = memberMapper.selectList(
                Wrappers.<AttendanceGroupMemberEntity>lambdaQuery());
        Set<Long> groupIds = new LinkedHashSet<>();
        for (AttendanceGroupMemberEntity member : members) {
            if (member.getGroupId() != null) {
                groupIds.add(member.getGroupId());
            }
        }
        Map<Long, AttendanceGroupEntity> groups = new LinkedHashMap<>();
        if (!groupIds.isEmpty()) {
            for (AttendanceGroupEntity group : groupMapper.selectBatchIds(groupIds)) {
                groups.put(group.getId(), group);
            }
        }
        List<ShouldDaysRow> rows = new ArrayList<>();
        for (AttendanceGroupMemberEntity member : members) {
            AttendanceGroupEntity group = groups.get(member.getGroupId());
            if (group != null) {
                rows.add(new ShouldDaysRow(member.getEmployeeId(),
                        shouldDaysOf(group, member.getEmployeeId(), monthStart, monthEnd)));
            }
        }
        return rows;
    }

    /** 单员工区间应出勤天数 (在职应出勤 = [入职日, 月末]; 未挂考勤组 / 空区间折 0) */
    @Transactional(readOnly = true)
    public int shouldDaysBetween(long employeeId, LocalDate start, LocalDate end) {
        AttendanceGroupMemberEntity member = memberMapper.selectOne(
                Wrappers.<AttendanceGroupMemberEntity>lambdaQuery()
                        .eq(AttendanceGroupMemberEntity::getEmployeeId, employeeId)
                        .last(OaConstants.SQL_LIMIT_ONE));
        AttendanceGroupEntity group = member == null ? null : groupMapper.selectById(member.getGroupId());
        return group == null ? 0 : shouldDaysOf(group, employeeId, start, end);
    }

    /** 考勤组×周期标签窗口 (普通组自然月; 保密区排班制组上月21~本月20), 薪酬应出勤取数窗口 */
    @Transactional(readOnly = true)
    public LocalDate[] periodWindow(Long attendanceGroupId, int year, int month) {
        AttendanceGroupEntity group = attendanceGroupId == null ? null
                : groupMapper.selectById(attendanceGroupId);
        AttendancePeriodService.PeriodWindow window = periodService.ofGroup(group,
                YearMonth.of(year, month));
        return new LocalDate[]{window.start(), window.end()};
    }

    /** 区间逐日有出勤班次即 1 天 (与日结行生成同判定, 无班次锚/休息班/非出勤日不计) */
    private int shouldDaysOf(AttendanceGroupEntity group, long employeeId, LocalDate start, LocalDate end) {
        int days = 0;
        for (LocalDate date = start; !date.isAfter(end); date = date.plusDays(1)) {
            if (calendarService.workShiftFor(group, employeeId, date) != null) {
                days++;
            }
        }
        return days;
    }
}
