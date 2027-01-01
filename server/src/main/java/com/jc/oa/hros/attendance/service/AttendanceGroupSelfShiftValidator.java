package com.jc.oa.hros.attendance.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.dto.AttendanceGroupSaveRequest;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.entity.AttendanceShiftEntity;
import com.jc.oa.hros.attendance.enums.AttendanceGroupTypeEnum;
import com.jc.oa.hros.attendance.enums.AttendanceShiftTypeEnum;
import com.jc.oa.hros.attendance.factory.AttendanceFactory;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 考勤组可自选班次配置校验 (V486, 红线 I-24 规则外置):
 * 仅排班制组生效; 非排班制强制清空; null = 编辑保留原值; 班次须存在且为工作班.
 */
@Component
@RequiredArgsConstructor
public class AttendanceGroupSelfShiftValidator {

    private final AttendanceCalendarService calendarService;
    private final AttendanceFactory factory;

    /** 解析并校验组可自选班次配置, 返回落库 JSON 串 */
    public String resolveConfig(AttendanceGroupSaveRequest req, AttendanceGroupEntity current,
            AttendanceGroupEntity entity) {
        if (!Integer.valueOf(AttendanceGroupTypeEnum.SCHEDULED.code())
                .equals(entity.getAttendanceType())) {
            return "[]";
        }
        if (req.selfShiftIds() == null) {
            return keptConfig(current);
        }
        for (Long selfShiftId : factory.idSet(req.selfShiftIds())) {
            AttendanceShiftEntity shift = AttendanceErrorCode.SHIFT_NOT_FOUND
                    .require(calendarService.shiftById(selfShiftId));
            if (!Integer.valueOf(AttendanceShiftTypeEnum.WORK.code()).equals(shift.getShiftType())) {
                throw AttendanceErrorCode.SCHEDULE_SELF_SHIFT_INVALID.of();
            }
        }
        return factory.selfShiftIdsJson(req.selfShiftIds());
    }

    private static String keptConfig(AttendanceGroupEntity current) {
        String kept = current == null ? null : current.getSelfShiftIds();
        return OaTexts.hasText(kept) ? kept : "[]";
    }
}