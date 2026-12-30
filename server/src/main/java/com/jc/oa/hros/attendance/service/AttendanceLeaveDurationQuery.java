package com.jc.oa.hros.attendance.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.approval.consult.ApprovalLeaveDurationQuery;
import com.jc.oa.hros.attendance.ApprovalAttendanceTexts;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.AttendanceProps;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveEstimateView;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveInflightView;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.enums.AttendanceLeaveTypeEnum;
import com.jc.oa.hros.attendance.mapper.AttendanceApprovalRefMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper;
import com.jc.oa.hros.attendance.service.support.AttendanceEmployeeSource;
import com.jc.oa.hros.attendance.util.AttendanceLeaveUtils;
import com.jc.oa.hros.attendance.util.AttendanceShiftMinutesUtils;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 请假时长考勤精算单源 (刀B「请假时长与额度统一」2026-11-06): 实现 approval 域端口
 * {@link ApprovalLeaveDurationQuery}, 委托考勤日历 {@link AttendanceCalendarService#leaveCalc} ——
 * 发起折算、额度预检 (含在途)、表单试算端点、批准回写扣减、余额在途展示同一算法。
 * 未挂组无日历可算折全零 + hasGroup=false, 由发起口规则闸 APR-1127 拦; 全非出勤日折 0, APR-1126 拦。
 * 只依赖读侧 bean (approval 发起链会注入本类, 不得反向牵入写服务防 bean 环)。
 */
@Service
@RequiredArgsConstructor
public class AttendanceLeaveDurationQuery implements ApprovalLeaveDurationQuery {

    private static final BigDecimal MINUTES_PER_HOUR = BigDecimal.valueOf(60);

    private final AttendanceQueryService queryService;
    private final AttendanceCalendarService calendarService;
    private final AttendanceEmployeeSource employeeSource;
    private final AttendanceApprovalRefMapper approvalRefMapper;
    private final AttendanceProps props;

    /**
     * 归属日已批假免卡段 (V222 G3; checkin 自助打卡提示消费): 无已批假 = NONE;
     * 起始日下午起 = PM (上午须打卡) / 结束日上午止 = AM (下午须打卡) / 其余 = FULL (整天假)。
     * 桥接账号缺失或无命中 = NONE (与日结引擎同口径, 多条命中取首; 派生单源 AttendanceLeaveUtils)。
     */
    @Transactional(readOnly = true)
    public int leaveFreeSlotOf(Long sysUserId, LocalDate date) {
        if (sysUserId == null) {
            return AttendanceConstants.LEAVE_FREE_NONE;
        }
        List<AttendanceApprovalRefMapper.ApprovedLeaveRow> leaves =
                approvalRefMapper.approvedLeavesCovering(sysUserId, date);
        if (leaves.isEmpty()) {
            return AttendanceConstants.LEAVE_FREE_NONE;
        }
        var leave = leaves.get(0);
        LocalDate end = leave.endDate() == null ? leave.startDate() : leave.endDate();
        return AttendanceLeaveUtils.freeSlotOf(date, leave.startDate(), end,
                leave.startSlot(), leave.endSlot());
    }

    /**
     * 归属日已批假免卡段 + 小时假窗口 (V281 checkin 圆钮返岗卡消费): 带班次锚走 freeOf
     * (班中假返 TIME + 裁剪窗口时刻); 班次锚缺 (休息日/未挂组) 回落半日档 freeSlotOf。
     * 与日结引擎同源, 多条命中取首。
     */
    @Transactional(readOnly = true)
    public AttendanceLeaveUtils.LeaveFree leaveFreeOf(Long sysUserId, LocalDate date,
            LocalTime workStart, LocalTime workEnd) {
        if (sysUserId == null) {
            return AttendanceLeaveUtils.LeaveFree.of(AttendanceConstants.LEAVE_FREE_NONE);
        }
        List<AttendanceApprovalRefMapper.ApprovedLeaveRow> leaves =
                approvalRefMapper.approvedLeavesCovering(sysUserId, date);
        if (leaves.isEmpty()) {
            return AttendanceLeaveUtils.LeaveFree.of(AttendanceConstants.LEAVE_FREE_NONE);
        }
        var leave = leaves.get(0);
        LocalDate end = leave.endDate() == null ? leave.startDate() : leave.endDate();
        if (workStart == null || workEnd == null) {
            return AttendanceLeaveUtils.LeaveFree.of(AttendanceLeaveUtils.freeSlotOf(
                    date, leave.startDate(), end, leave.startSlot(), leave.endSlot()));
        }
        return AttendanceLeaveUtils.freeOf(workStart, workEnd, date, leave.startDate(), end,
                leave.startSlot(), leave.endSlot(), leave.ext());
    }

    @Override
    @Transactional(readOnly = true)
    public LeaveSpan spanOf(Long sysUserId, LocalDate start, LocalDate end, Integer startSlot,
            Integer endSlot) {
        Long employeeId = employeeIdOf(sysUserId);
        LocalDate to = end == null ? start : end;
        return employeeId == null ? noGroupSpan(start, to)
                : spanOfEmployee(employeeId, start, to, startSlot, endSlot);
    }

    @Override
    @Transactional(readOnly = true)
    public int formMinutesOf(Long sysUserId, LocalDate start, LocalDate end, Integer startSlot,
            Integer endSlot, BigDecimal extHours) {
        Long employeeId = employeeIdOf(sysUserId);
        return employeeId == null ? 0
                : formMinutesOfEmployee(employeeId, start, end, startSlot, endSlot, extHours);
    }

    /** 员工区间精算 (余额在途展示/试算端点共用): 未挂组 = 全零 + hasGroup=false */
    @Transactional(readOnly = true)
    public LeaveSpan spanOfEmployee(Long employeeId, LocalDate start, LocalDate end,
            Integer startSlot, Integer endSlot) {
        LocalDate to = end == null ? start : end;
        AttendanceGroupEntity group = groupOf(employeeId);
        if (group == null) {
            return noGroupSpan(start, to);
        }
        AttendanceCalendarService.LeaveCalc calc =
                calendarService.leaveCalc(group, employeeId, start, to, startSlot, endSlot);
        BigDecimal hours = BigDecimal.valueOf(calc.minutes())
                .divide(MINUTES_PER_HOUR, 1, RoundingMode.HALF_UP);
        return new LeaveSpan(hours, calc.days(), calc.minutes(), calc.capacityMinutes(),
                calc.restDays(), naturalDaysOf(start, to), true);
    }

    /**
     * 请假单扣减分钟 (回写扣减单源, AttendanceLeaveHandler 委托): 单日带 ext.hours → hours×60,
     * 否则日历逐出勤日班次派生; 未挂组折 0 (存量单 0 不扣不回滚)。
     */
    @Transactional(readOnly = true)
    public int formMinutesOfEmployee(Long employeeId, LocalDate start, LocalDate end,
            Integer startSlot, Integer endSlot, BigDecimal extHours) {
        if (extHours != null && start.equals(end)) {
            return AttendanceShiftMinutesUtils.hoursToMinutes(extHours);
        }
        return spanOfEmployee(employeeId, start, end, startSlot, endSlot).minutes();
    }

    /**
     * 表单试算 (刀B B4): 起止/半档 → 小时+天数+休息日数 (弹窗字段一变即算; 与发起预检同口径)。
     * 跨度上限镜像审批发起口 APR-1083 (AttendanceProps.estimateMaxNaturalDays, 改值两处对齐),
     * 防读端点被超长区间拖成逐日查库; 本域自持错误码 ATT-1095 (2026-11-07 域边界从严刀)。
     */
    @Transactional(readOnly = true)
    public AttendanceLeaveEstimateView estimateOf(Long employeeId, String start, String end,
            Integer startSlot, Integer endSlot, String startTime, String endTime) {
        LocalDate from = parseDate(start);
        String endRaw = OaTexts.blankToNull(end);
        LocalDate to = endRaw == null ? from : parseDate(endRaw);
        if (to.isBefore(from)) {
            throw AttendanceErrorCode.DATE_RANGE_INVALID.of(endRaw, start);
        }
        if (naturalDaysOf(from, to) > props.estimateMaxNaturalDays()) {
            throw AttendanceErrorCode.ESTIMATE_RANGE_INVALID.of(ApprovalAttendanceTexts.TEXT_DURATION_RANGE);
        }
        // 事假工时精算 (V301): 起止时刻齐 → 窗口∩班次工时 (扣午休/休息日/班外); 缺则原半天档精算守恒
        LocalTime st = parseTime(startTime);
        LocalTime et = parseTime(endTime);
        LeaveSpan span = st != null && et != null
                ? windowSpanOfEmployee(employeeId, from, st, to, et)
                : spanOfEmployee(employeeId, from, to, startSlot, endSlot);
        return new AttendanceLeaveEstimateView(span.hours(), span.days(), span.minutes(),
                span.naturalDays(), span.restDays(), span.hasGroup());
    }

    /**
     * 事假时段工时精算 (V301, 锚点 A/E): 逐出勤日把窗口按日裁剪 (首日 [起时刻,班止] /
     * 末日 [班起,止时刻] / 中间出勤日整班 / 单日 [起时刻,止时刻]) 取 minutesWithin (扣午休/班外),
     * 休息日/节假日/休息班整天跳。未挂组折全零 + hasGroup=false (前端回落 raw 直差)。
     * days 折 0 (事假小时制前端只消费 hours); capacityMinutes = 区间出勤工时 (容量闸同口径)。
     */
    @Transactional(readOnly = true)
    public LeaveSpan windowSpanOfEmployee(Long employeeId, LocalDate start, LocalTime startTime,
            LocalDate end, LocalTime endTime) {
        AttendanceGroupEntity group = groupOf(employeeId);
        if (group == null) {
            return noGroupSpan(start, end);
        }
        int minutes = 0;
        int restDays = 0;
        int capacity = 0;
        for (LocalDate date = start; !date.isAfter(end); date = date.plusDays(1)) {
            var shift = calendarService.workShiftFor(group, employeeId, date);
            if (shift == null) {
                restDays++;
                continue;
            }
            capacity += AttendanceShiftMinutesUtils.fullDayMinutes(shift);
            LocalTime from = date.equals(start) ? startTime : shift.getWorkStart();
            LocalTime to = date.equals(end) ? endTime : shift.getWorkEnd();
            minutes += AttendanceShiftMinutesUtils.minutesWithin(shift, from, to);
        }
        BigDecimal hours = BigDecimal.valueOf(minutes).divide(MINUTES_PER_HOUR, 1, RoundingMode.HALF_UP);
        return new LeaveSpan(hours, BigDecimal.ZERO, minutes, capacity, restDays, naturalDaysOf(start, end), true);
    }

    /** 端口实现: 小时制假种窗口工时 (D40 自算/写侧同源); 未桥接/未挂组/时刻缺 = null 回落直减 */
    @Override
    @Transactional(readOnly = true)
    public Integer windowMinutesOf(Long sysUserId, LocalDate start, LocalTime startTime, LocalDate end,
            LocalTime endTime) {
        Long employeeId = employeeIdOf(sysUserId);
        if (employeeId == null || start == null || startTime == null || endTime == null) {
            return null;
        }
        LeaveSpan span = windowSpanOfEmployee(employeeId, start, startTime,
                end == null ? start : end, endTime);
        return span.hasGroup() ? span.minutes() : null;
    }

    /**
     * 员工在途占用合计 (刀B B3 展示): 审批中 (status=1) 请假单按假种聚合折天/折分钟 ——
     * 与发起预检同口径 (不落预占流水, 驳回/撤销即释放; status=2 已扣减不再计入)。
     */
    @Transactional(readOnly = true)
    public List<AttendanceLeaveInflightView> inflightOfEmployee(Long employeeId) {
        Map<Integer, BigDecimal> days = new LinkedHashMap<>();
        Map<Integer, Integer> minutes = new LinkedHashMap<>();
        for (AttendanceApprovalRefMapper.InflightLeaveRow row
                : approvalRefMapper.inflightLeavesOfEmployee(employeeId)) {
            if (row.leaveType() == null) {
                continue;
            }
            LocalDate to = row.endDate() == null ? row.startDate() : row.endDate();
            if (Integer.valueOf(AttendanceLeaveTypeEnum.COMPENSATORY.code()).equals(row.leaveType())) {
                minutes.merge(row.leaveType(), formMinutesOfEmployee(employeeId, row.startDate(), to,
                        row.startSlot(), row.endSlot(),
                        AttendanceDailyMinutesQueryService.hoursOf(row.ext())), Integer::sum);
            } else {
                days.merge(row.leaveType(), spanOfEmployee(employeeId, row.startDate(), to,
                        row.startSlot(), row.endSlot()).days(), BigDecimal::add);
            }
        }
        List<AttendanceLeaveInflightView> out = new ArrayList<>();
        days.forEach((type, d) -> out.add(new AttendanceLeaveInflightView(type, d, null)));
        minutes.forEach((type, m) -> out.add(new AttendanceLeaveInflightView(type, null, m)));
        return out;
    }

    /** sys_user → 员工 id 桥接 (缺失 null) */
    private Long employeeIdOf(Long sysUserId) {
        AttendanceEmployeeRefMapper.EmployeeRow row =
                sysUserId == null ? null : employeeSource.findBySysUserId(sysUserId);
        return row == null ? null : row.employeeId();
    }

    /** 员工现组 (未挂组 null; 与回写 handler 同手法) */
    private AttendanceGroupEntity groupOf(Long employeeId) {
        var member = queryService.memberOfEmployee(employeeId);
        return member == null ? null : queryService.findGroupOrNull(member.getGroupId());
    }

    private static LeaveSpan noGroupSpan(LocalDate start, LocalDate end) {
        int naturalDays = naturalDaysOf(start, end);
        return new LeaveSpan(BigDecimal.ZERO, BigDecimal.ZERO, 0, 0, naturalDays, naturalDays, false);
    }

    private static int naturalDaysOf(LocalDate start, LocalDate end) {
        return (int) (ChronoUnit.DAYS.between(start, end) + 1);
    }

    private static LocalDate parseDate(String raw) {
        try {
            return LocalDate.parse(OaTexts.trim(raw));
        } catch (DateTimeParseException e) {
            throw AttendanceErrorCode.DATE_INVALID.of(raw);
        }
    }

    /** 时刻 HH:mm 解析 (空/非法折 null → 回退半天档精算, 不挡试算) */
    private static LocalTime parseTime(String raw) {
        if (!OaTexts.hasText(raw)) {
            return null;
        }
        try {
            return LocalTime.parse(OaTexts.trim(raw));
        } catch (DateTimeParseException e) { // swallow-ok: 时刻非法是表单输入, 折 null 回退半天档精算
            return null;
        }
    }
}
