package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupMemberEntity;
import com.jc.oa.hros.attendance.enums.AttendanceGroupTypeEnum;
import com.jc.oa.hros.attendance.mapper.AttendanceApprovalRefMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceGroupMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceGroupMemberMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceScheduleMapper;
import com.jc.oa.hros.attendance.util.AttendanceLeaveUtils;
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
 * 日报结算用考勤只读门面 (report 域消费; 跨域注入登记 DomainFacadeTest.FACADE_ALLOWLIST):
 * 考勤组成员圈定 + 区间日历事实 (上班 / 排班制从未排班 / 整天请假)。
 * 口径全部复用本域单源: 上班 = {@link AttendanceCalendarService#workShiftFor};
 * 待排班信号 = 排班制 ∧ {@link AttendanceScheduleMapper#latestSource} 无行 (F19 先例);
 * 整天假 = {@link AttendanceLeaveUtils#dayFraction} == FULL_DAY (半天假照常要交, D8)。
 * 只读, 禁写; 逐日判定量级 = 成员数 × 区间天数 (月重算为人工动作, 可接受)。
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AttendanceReportCalendarQuery {

    /** 结算成员行 (员工 × 考勤组; sysUserId 空 = 无账号, 报表行为空集) */
    public record MemberRow(long employeeId, String empName, Long sysUserId, LocalDate hireDate,
            long groupId, Integer attendanceType, boolean scheduledGroup) {
    }

    /** 区间日历事实 (逐日判定结果; 固定制组 unscheduledDays 恒空) */
    public record CalendarWindow(Set<LocalDate> workdays, Set<LocalDate> unscheduledDays,
            Set<LocalDate> fullLeaveDays) {
    }

    /** 考勤组结算周期 (label = 结束月标签; special=true 为保密区排班制组 21~20 周期) */
    public record SettlePeriod(long groupId, String groupName, boolean special,
            LocalDate start, LocalDate end) {
    }

    private final AttendanceGroupMemberMapper memberMapper;
    private final AttendanceGroupMapper groupMapper;
    private final AttendanceScheduleMapper scheduleMapper;
    private final AttendanceEmployeeRefMapper employeeRefMapper;
    private final AttendanceApprovalRefMapper approvalRefMapper;
    private final AttendanceCalendarService calendarService;
    private final AttendancePeriodService periodService;

    /** 全部考勤组成员 (员工基础信息 Java 拼; 组缺/员工缺不出行) */
    public List<MemberRow> members() {
        Map<Long, AttendanceEmployeeRefMapper.EmployeeBaseRow> employees = new LinkedHashMap<>();
        for (var row : employeeRefMapper.employeeBaseRows()) {
            employees.put(row.employeeId(), row);
        }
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
        List<MemberRow> out = new ArrayList<>();
        for (AttendanceGroupMemberEntity member : members) {
            AttendanceGroupEntity group = groups.get(member.getGroupId());
            var employee = employees.get(member.getEmployeeId());
            if (group == null || employee == null) {
                continue;
            }
            out.add(memberRow(employee, group));
        }
        return out;
    }

    /** 组×结束月标签 → 结算周期 (组查无 = null); 特殊组为上月21~本月20, 其余自然月 */
    public SettlePeriod settlePeriod(long groupId, YearMonth label) {
        AttendanceGroupEntity group = groupMapper.selectById(groupId);
        if (group == null) {
            return null;
        }
        AttendancePeriodService.PeriodWindow window = periodService.ofGroup(group, label);
        return new SettlePeriod(group.getId(), OaTexts.text(group.getName()), window.special(),
                window.start(), window.end());
    }

    /** 指定考勤组在册成员 (成员圈定口径同 members; 供按组结算) */
    public List<MemberRow> membersOfGroup(long groupId) {
        return members().stream().filter(m -> m.groupId() == groupId).toList();
    }

    /** 按登录账号反查考勤组成员 (未绑员工/未挂组 = null; 状态行用) */
    public MemberRow memberOfSysUser(long sysUserId) {
        AttendanceEmployeeRefMapper.EmployeeBaseRow employee =
                employeeRefMapper.employeeBaseBySysUserId(sysUserId);
        if (employee == null) {
            return null;
        }
        AttendanceGroupMemberEntity member = memberMapper.selectOne(
                Wrappers.<AttendanceGroupMemberEntity>lambdaQuery()
                        .eq(AttendanceGroupMemberEntity::getEmployeeId, employee.employeeId())
                        .last(OaConstants.SQL_LIMIT_ONE));
        AttendanceGroupEntity group = member == null ? null : groupMapper.selectById(member.getGroupId());
        return group == null ? null : memberRow(employee, group);
    }

    /** 员工×区间日历事实 (逐日; 未挂组 = 空表) */
    public CalendarWindow windowOf(long employeeId, LocalDate start, LocalDate end) {
        AttendanceGroupMemberEntity member = memberMapper.selectOne(
                Wrappers.<AttendanceGroupMemberEntity>lambdaQuery()
                        .eq(AttendanceGroupMemberEntity::getEmployeeId, employeeId)
                        .last(OaConstants.SQL_LIMIT_ONE));
        AttendanceGroupEntity group = member == null ? null : groupMapper.selectById(member.getGroupId());
        Set<LocalDate> workdays = new LinkedHashSet<>();
        Set<LocalDate> unscheduled = new LinkedHashSet<>();
        if (group != null) {
            boolean scheduled = isScheduled(group);
            for (LocalDate date = start; !date.isAfter(end); date = date.plusDays(1)) {
                if (calendarService.workShiftFor(group, employeeId, date) != null) {
                    workdays.add(date);
                } else if (scheduled && scheduleMapper.latestSource(employeeId, date) == null) {
                    unscheduled.add(date);
                }
            }
        }
        return new CalendarWindow(workdays, unscheduled, fullLeaveDays(employeeId, start, end));
    }

    /** 区间整天请假日期集 (已批请假单 × 归属日整天档; 半天边界日不计) */
    private Set<LocalDate> fullLeaveDays(long employeeId, LocalDate start, LocalDate end) {
        Set<LocalDate> out = new LinkedHashSet<>();
        for (AttendanceApprovalRefMapper.EmployeeLeaveRangeRow leave
                : approvalRefMapper.approvedLeavesOfEmployee(employeeId, start, end)) {
            LocalDate leaveEnd = leave.endDate() == null ? leave.startDate() : leave.endDate();
            for (LocalDate date = leave.startDate(); !date.isAfter(leaveEnd); date = date.plusDays(1)) {
                if (date.isBefore(start) || date.isAfter(end)) {
                    continue;
                }
                boolean fullDay = AttendanceLeaveUtils.dayFraction(date, leave.startDate(), leaveEnd,
                        leave.startSlot(), leave.endSlot()).compareTo(AttendanceLeaveUtils.FULL_DAY) == 0;
                if (fullDay) {
                    out.add(date);
                }
            }
        }
        return out;
    }

    private static MemberRow memberRow(AttendanceEmployeeRefMapper.EmployeeBaseRow employee,
            AttendanceGroupEntity group) {
        return new MemberRow(employee.employeeId(), employee.empName(), employee.sysUserId(),
                employee.hireDate(), group.getId(), group.getAttendanceType(), isScheduled(group));
    }

    /** 排班制 (attendance_type=2) = 排班即真相; 其余类型按固定班降级 */
    private static boolean isScheduled(AttendanceGroupEntity group) {
        return Integer.valueOf(AttendanceGroupTypeEnum.SCHEDULED.code())
                .equals(group.getAttendanceType());
    }
}