package com.jc.oa.hros.attendance.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.attendance.AttendanceScheduleConstants;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupMemberEntity;
import com.jc.oa.hros.attendance.entity.AttendanceScheduleEntity;
import com.jc.oa.hros.attendance.entity.AttendanceShiftEntity;
import com.jc.oa.hros.attendance.enums.AttendanceGroupTypeEnum;
import com.jc.oa.hros.attendance.enums.AttendanceShiftTypeEnum;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * App 自助选班规则闸 (红线 I-24 规则外置): 仅排班制组、仅工作班、仅空或本人自选格、
 * 当日已产生考勤打卡流水后锁定; 周期封账锁复用 {@link AttendanceScheduleWriteValidator}。
 */
@Component
@RequiredArgsConstructor
public class AttendanceSelfScheduleValidator {

    private final AttendanceCalendarService calendarService;

    /** 员工现组必须是排班制组 (未挂组/非排班制 = 不许自助选班) */
    public AttendanceGroupEntity requireScheduledGroup(AttendanceGroupMemberEntity member,
            Long employeeId, AttendanceQueryService queryService) {
        AttendanceGroupEntity group = member == null ? null
                : queryService.findGroupOrNull(member.getGroupId());
        if (group == null) {
            throw AttendanceErrorCode.EMPLOYEE_NO_GROUP.of(String.valueOf(employeeId));
        }
        if (!Integer.valueOf(AttendanceGroupTypeEnum.SCHEDULED.code())
                .equals(group.getAttendanceType())) {
            throw AttendanceErrorCode.SCHEDULE_SELF_FORBIDDEN.of();
        }
        return group;
    }

    /** 非空 shiftId 必须是已存在工作班, 且落在考勤组可自选班次范围内 (空配置 = 全部工作班) */
    public AttendanceShiftEntity requireWorkShift(String rawShiftId, AttendanceGroupEntity group) {
        if (!OaTexts.hasText(rawShiftId)) {
            return null;
        }
        Long shiftId = OrgIdUtils.parseOrNull(rawShiftId);
        AttendanceShiftEntity shift = shiftId == null ? null : calendarService.shiftById(shiftId);
        if (shift == null) {
            throw AttendanceErrorCode.SHIFT_NOT_FOUND.of(OaTexts.text(rawShiftId));
        }
        if (!Integer.valueOf(AttendanceShiftTypeEnum.WORK.code()).equals(shift.getShiftType())) {
            throw AttendanceErrorCode.SCHEDULE_SELF_SHIFT_INVALID.of();
        }
        if (!withinConfigured(group, shift.getId())) {
            throw AttendanceErrorCode.SCHEDULE_SELF_SHIFT_NOT_ALLOWED.of();
        }
        return shift;
    }

    /** 组配置为空 = 全部工作班可用; 非空则按配置集精确匹配 (失效 id 不放宽口径) */
    private static boolean withinConfigured(AttendanceGroupEntity group, Long shiftId) {
        List<String> raw = OaJsonb.readStrList(OaTexts.text(group.getSelfShiftIds()));
        if (raw.isEmpty()) {
            return true;
        }
        return raw.stream().map(OrgIdUtils::parseOrNull).anyMatch(shiftId::equals);
    }

    /** 已有有效排班行只允许本人自选来源改选/清空; HR/计划/导入/调换班格拒 */
    public void requireSelfOwned(AttendanceScheduleEntity current) {
        if (current != null && !Integer.valueOf(AttendanceScheduleConstants.SOURCE_SELF)
                .equals(current.getSource())) {
            throw AttendanceErrorCode.SCHEDULE_SELF_NOT_EMPTY.of();
        }
    }

    /** 当日已有任一考勤打卡流水后锁定 (不可再改选/清空) */
    public void requireNoPunchToday(long punchCount) {
        if (punchCount > 0) {
            throw AttendanceErrorCode.SCHEDULE_SELF_LOCKED.of();
        }
    }
}