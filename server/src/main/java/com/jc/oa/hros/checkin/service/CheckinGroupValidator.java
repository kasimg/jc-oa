package com.jc.oa.hros.checkin.service;

import com.jc.oa.hros.attendance.service.AttendanceCheckinQuery;
import com.jc.oa.hros.checkin.CheckinErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 打卡组闸外置 (2026-11-14 打卡解禁线刀① G5; 红线 I 节 24 多行规则外置 *Validator):
 * 未挂考勤组 = 无班次锚, 判定结论无意义, 故 preview/punch 两口径进判定链前一律拒 (CHK-1008);
 * 组已删视同未挂 (查询侧 grouped 单源)。
 */
@Component
@RequiredArgsConstructor
public class CheckinGroupValidator {

    private final CheckinQueryService queryService;

    /** 未挂考勤组即拒 CHK-1008 (G5 企微口径: 先挂组后打卡) */
    public void requireGrouped(long employeeId) {
        if (!queryService.grouped(employeeId)) {
            throw CheckinErrorCode.NO_ATTENDANCE_GROUP.of();
        }
    }

    /** 排班制组空日必须先自助选班才能打卡 (排班改造刀; 显式休息日/固定制休息日不拦) */
    public void requireShiftSelected(long employeeId) {
        AttendanceCheckinQuery.SelfShiftState state = queryService.selfShiftStateToday(employeeId);
        if (state.scheduledGroup() && state.blank()) {
            throw CheckinErrorCode.SHIFT_NOT_SELECTED.of();
        }
    }
}
