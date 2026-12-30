package com.jc.oa.hros.attendance.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.attendance.AttendanceArchiveConstants;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.entity.AttendanceShiftEntity;
import com.jc.oa.hros.attendance.mapper.AttendanceApprovalRefMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceApprovalRefMapper.ApprovedLeaveRow;
import com.jc.oa.hros.attendance.mapper.AttendanceApprovalRefMapper.ApprovedTripRow;
import com.jc.oa.hros.attendance.util.AttendanceLeaveUtils;
import com.jc.oa.hros.attendance.util.AttendanceShiftMinutesUtils;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 日结网格分钟派生 (V199 工资考勤全链刀② E1/E2, 日结引擎只读分支, 拆分防 DailyWriteService 300 行):
 * ① shift_minutes = 当日班次全天 min (A2 班次派生, 折天分母);
 * ② leave_minutes = 请假日班次派生 全天/上午/下午 min; 单日请假单带 ext.hours 则 hours×60 (小时假, B2/LV05);
 *    leave_type 假种快照随单带入 (网格符号);
 * ③ overtime_minutes = 当日已入账加班 min (读调休转入流水 Σminutes, 入账在审批回写口 C2, 本处只读不写);
 * ④ trip_minutes = 已批出差/外出 (10/11) 覆盖日 → 班次全天 min (E2), 当日按出勤不判异常。
 * 纯读 (@Transactional readOnly), 不回写任何表。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class AttendanceDailyMinutesQueryService {

    private final AttendanceApprovalRefMapper approvalRefMapper;
    private final AttendanceOvertimeCreditQuery overtimeCreditQuery;

    /** 日结分钟面 (tripDay = 整天公差按出勤收口; tripFree = 部分公差窗口 V301, 窗外按卡判, null = 无) */
    public record DailyMinutes(int shiftMinutes, int leaveMinutes, Integer leaveType,
            int overtimeMinutes, int tripMinutes, boolean tripDay,
            AttendanceLeaveUtils.LeaveFree tripFree) {
    }

    /** 归属日分钟面派生 (shift 非空 = 出勤日; leave 空 = 非请假日; sysUserId 空 = 无账号, 审批面全 0) */
    public DailyMinutes resolve(Long employeeId, Long sysUserId, LocalDate date,
            AttendanceShiftEntity shift, ApprovedLeaveRow leave) {
        int shiftMinutes = AttendanceShiftMinutesUtils.fullDayMinutes(shift);
        int leaveMinutes = leave == null ? 0 : leaveMinutesOf(shift, date, leave);
        Integer leaveType = leave == null ? null : leave.leaveType();
        int overtime = sysUserId == null ? 0
                : (int) overtimeCreditQuery.minutesOn(employeeId, date);
        TripInfo trip = tripOf(sysUserId, date, shift, leave, shiftMinutes);
        return new DailyMinutes(shiftMinutes, leaveMinutes, leaveType, overtime,
                trip.minutes(), trip.day(), trip.free());
    }

    /** 公差 (V301): 请假优先互斥 (leave != null → 公差忽略); 满窗/无时刻 = 整天公差, 部分窗 = 窗外按卡判 */
    private TripInfo tripOf(Long sysUserId, LocalDate date, AttendanceShiftEntity shift,
            ApprovedLeaveRow leave, int shiftMinutes) {
        if (sysUserId == null || leave != null || shift == null) {
            return TripInfo.NONE;
        }
        List<ApprovedTripRow> trips = approvalRefMapper.approvedTripsCovering(sysUserId, date);
        if (trips.isEmpty()) {
            return TripInfo.NONE;
        }
        ApprovedTripRow trip = trips.get(0);
        LocalDate end = trip.endDate() == null ? trip.startDate() : trip.endDate();
        AttendanceLeaveUtils.LeaveFree free = AttendanceLeaveUtils.tripFreeOf(
                shift.getWorkStart(), shift.getWorkEnd(), date, trip.startDate(), end, trip.ext());
        if (free.slot() == AttendanceConstants.LEAVE_FREE_TIME) {
            return new TripInfo(AttendanceShiftMinutesUtils.minutesWithin(shift, free.from(), free.to()),
                    false, free);
        }
        return new TripInfo(shiftMinutes, true, null);
    }

    /** 公差面 (minutes 公差分钟 / day 整天公差 / free 部分窗免卡段, null = 无) */
    private record TripInfo(int minutes, boolean day, AttendanceLeaveUtils.LeaveFree free) {
        static final TripInfo NONE = new TripInfo(0, false, null);
    }

    /** 请假日分钟: 单日单据带 ext.hours → hours×60; 否则半日档班次派生 (全天/上午/下午) */
    private int leaveMinutesOf(AttendanceShiftEntity shift, LocalDate date, ApprovedLeaveRow leave) {
        LocalDate end = leave.endDate() == null ? leave.startDate() : leave.endDate();
        BigDecimal hours = hoursOf(leave.ext());
        if (hours != null && leave.startDate().equals(end)) {
            return AttendanceShiftMinutesUtils.hoursToMinutes(hours);
        }
        return AttendanceShiftMinutesUtils.leaveMinutesOf(shift, date, leave.startDate(), end,
                leave.startSlot(), leave.endSlot());
    }

    /** ext.hours 小时数 (可空语义: 无 ext / 无键 / 非数字 → null, 走半日档) */
    static BigDecimal hoursOf(String ext) {
        if (!OaTexts.hasText(ext)) {
            return null;
        }
        Map<String, Object> map = OaJsonb.readMap(ext);
        Object raw = map.get(AttendanceArchiveConstants.EXT_KEY_HOURS);
        if (raw == null) {
            return null;
        }
        return OaTexts.num(String.valueOf(raw));
    }
}
