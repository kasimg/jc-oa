package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupMemberEntity;
import com.jc.oa.hros.attendance.mapper.AttendanceGroupMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceGroupMemberMapper;
import com.jc.oa.hros.attendance.enums.AttendanceGroupTypeEnum;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 考勤周期口径单源: 保密区排班制考勤组 (镇江保密区子树成员构成 + attendanceType=2)
 * 按「上月 21 日～本月 20 日」周期 (标签=结束月) 汇总/封账/计薪; 其余考勤组仍按自然月。
 * 周期判定全域共用本服务, 禁止各调用点自行拼 21/20 或重写判区。
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AttendancePeriodService {

    /** 周期窗口: labelYear/labelMonth 为结束月标签; special=true 时为上月 21 ~ 本月 20 */
    public record PeriodWindow(YearMonth label, LocalDate start, LocalDate end, boolean special) {
        public boolean contains(LocalDate date) {
            return date != null && !date.isBefore(start) && !date.isAfter(end);
        }
    }

    private final AttendanceGroupZoneQuery zoneQuery;
    private final AttendanceGroupMemberMapper memberMapper;
    private final AttendanceGroupMapper groupMapper;

    /** 是否特殊周期组: 保密区 + 排班制 (空组/固定制/管理区/基地=false) */
    public boolean isSpecialGroup(AttendanceGroupEntity group) {
        return group != null
                && Integer.valueOf(AttendanceGroupTypeEnum.SCHEDULED.code())
                        .equals(group.getAttendanceType())
                && zoneQuery.isConfidentialGroup(group.getId());
    }

    /** 组×月标签 → 汇总窗口 (普通组=自然月, 保密区排班制=上月 21~本月 20) */
    public PeriodWindow ofGroup(AttendanceGroupEntity group, YearMonth label) {
        boolean special = isSpecialGroup(group);
        return special
                ? new PeriodWindow(label, label.minusMonths(1).atDay(21), label.atDay(20), true)
                : new PeriodWindow(label, label.atDay(1), label.atEndOfMonth(), false);
    }

    public PeriodWindow ofGroup(AttendanceGroupEntity group, int year, int month) {
        return ofGroup(group, YearMonth.of(year, month));
    }

    /** 员工当前考勤组行 (未挂组/组已删 = null) */
    public AttendanceGroupEntity groupOfEmployee(Long employeeId) {
        AttendanceGroupMemberEntity member = employeeId == null ? null
                : memberMapper.selectOne(Wrappers.<AttendanceGroupMemberEntity>lambdaQuery()
                        .eq(AttendanceGroupMemberEntity::getEmployeeId, employeeId)
                        .last(OaConstants.SQL_LIMIT_ONE));
        return member == null ? null : groupMapper.selectById(member.getGroupId());
    }

    /** 员工当前组 × 周期标签窗口 (未挂组按普通自然月) */
    public PeriodWindow ofEmployee(Long employeeId, YearMonth label) {
        return ofGroup(groupOfEmployee(employeeId), label);
    }

    /** 自然日所属周期标签 (普通组=自然月; 特殊组: 21 日后归次月, 20 日及前归本月) */
    public YearMonth labelOfDate(AttendanceGroupEntity group, LocalDate date) {
        if (!isSpecialGroup(group)) {
            return YearMonth.from(date);
        }
        return date.getDayOfMonth() > 20 ? YearMonth.from(date).plusMonths(1) : YearMonth.from(date);
    }

    /** 与 [from, to] 重叠的全部周期 (按时间升序; 普通组=自然月, 特殊组=21~20) */
    public List<PeriodWindow> overlapping(AttendanceGroupEntity group, LocalDate from, LocalDate to) {
        List<PeriodWindow> out = new ArrayList<>();
        if (from == null || to == null || to.isBefore(from)) {
            return out;
        }
        YearMonth label = labelOfDate(group, from);
        YearMonth last = YearMonth.from(to).plusMonths(2);
        while (!label.isAfter(last)) {
            PeriodWindow window = ofGroup(group, label);
            if (window.start().isAfter(to)) {
                break;
            }
            if (!window.end().isBefore(from)) {
                out.add(window);
            }
            label = label.plusMonths(1);
        }
        return out;
    }

    /** 周期是否已结束可封账 (窗口末日早于今天; 普通组=已结束自然月, 特殊组=20 日次日起) */
    public boolean periodEnded(AttendanceGroupEntity group, int year, int month) {
        return ofGroup(group, year, month).end().isBefore(OaTime.today());
    }
}