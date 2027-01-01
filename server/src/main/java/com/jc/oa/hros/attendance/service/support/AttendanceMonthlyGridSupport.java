package com.jc.oa.hros.attendance.service.support;

import com.jc.oa.hros.attendance.AttendanceArchiveConstants;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyView;
import com.jc.oa.hros.attendance.entity.AttendanceDailyEntity;
import com.jc.oa.hros.attendance.enums.AttendanceDailyStatusEnum;
import com.jc.oa.hros.attendance.enums.AttendanceLeaveTypeEnum;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 月报网格纯函数 (V199 E1/E4: 人×日格文案 + 行汇总 + 备注明细; xlsx 导出与单人月明细共用单源)。
 * 日格文案 (2026-11-09 符号换文字): √ 正常 / 旷工 / 缺卡 / 迟到 / 早退 / 迟退 (同日都有) / 公差 / 假种两字简称
 * (年假·事假·病假·调休…) 请假; 非出勤日或未重算日空格。备注 = 假勤明细文本 (「07.03事假1.0小时、07.26迟到1min、07.08缺卡」)。
 * 纯静态拆分件 (红线 16b 住 service/support/), 不进库。
 */
public final class AttendanceMonthlyGridSupport {

    private static final BigDecimal SIXTY = BigDecimal.valueOf(60);

    /** 一人一行网格 (cells 按 1..月末天 下标 0 起; overtime 同长; 汇总取月报行) */
    public record GridRow(Long employeeId, String employeeName, List<String> cells,
            List<Integer> overtimeCells, AttendanceMonthlyView monthly, String remark) {
    }

    private AttendanceMonthlyGridSupport() {
    }

    /** 周期日期轴网格行 (dates = 导出列日期轴, 如 上月21~本月20): 按 LocalDate 对齐, 窗外日期留空 */
    public static GridRow row(Long employeeId, String employeeName, YearMonth ym,
            List<LocalDate> dates, List<AttendanceDailyEntity> days,
            Map<LocalDate, Integer> overtimeByDate, AttendanceMonthlyView monthly) {
        Map<LocalDate, AttendanceDailyEntity> byDate = days.stream().collect(Collectors.toMap(
                AttendanceDailyEntity::getWorkDate, Function.identity(), (a, b) -> a));
        List<String> cells = new ArrayList<>();
        List<Integer> overtime = new ArrayList<>();
        for (LocalDate date : dates) {
            cells.add(dayMark(byDate.get(date)));
            overtime.add(overtimeByDate.getOrDefault(date, 0));
        }
        return new GridRow(employeeId, employeeName, cells, overtime, monthly, remark(days));
    }

    /** 装配一人网格行 (days = 该员工当月日结行, 任意序; overtimeByDay = 入账加班 min 按日 (含休息日), 键 = 几号) */
    public static GridRow row(Long employeeId, String employeeName, YearMonth ym,
            List<AttendanceDailyEntity> days, Map<Integer, Integer> overtimeByDay, AttendanceMonthlyView monthly) {
        Map<Integer, AttendanceDailyEntity> byDay = days.stream().collect(Collectors.toMap(
                d -> d.getWorkDate().getDayOfMonth(), Function.identity(), (a, b) -> a));
        List<String> cells = new ArrayList<>();
        List<Integer> overtime = new ArrayList<>();
        for (int day = 1; day <= ym.lengthOfMonth(); day++) {
            cells.add(dayMark(byDay.get(day)));
            overtime.add(overtimeByDay.getOrDefault(day, 0));
        }
        return new GridRow(employeeId, employeeName, cells, overtime, monthly, remark(days));
    }

    /** 日格文案 (优先级 请假 > 公差 > 旷工/缺卡 > 迟到早退 > 正常; 无行空格; 有请假冲抵含半天假, V222) */
    public static String dayMark(AttendanceDailyEntity d) {
        if (d == null) {
            return AttendanceArchiveConstants.GRID_EMPTY;
        }
        if (d.getLeaveFormId() != null) {
            return leaveMark(d.getLeaveType());
        }
        if (intOf(d.getTripMinutes()) > 0) {
            return AttendanceArchiveConstants.GRID_TRIP;
        }
        int status = intOf(d.getStatus());
        if (status == AttendanceDailyStatusEnum.ABSENT.code()) {
            return AttendanceArchiveConstants.GRID_ABSENT;
        }
        if (status == AttendanceDailyStatusEnum.MISS_CARD.code()) {
            return AttendanceArchiveConstants.GRID_MISS_CARD;
        }
        return punchMark(intOf(d.getLateMinutes()) > 0, intOf(d.getEarlyMinutes()) > 0);
    }

    /** 迟到早退文案 (同一天都有 = 迟退; 都没有 = 正常 √) */
    private static String punchMark(boolean late, boolean early) {
        if (late && early) {
            return AttendanceArchiveConstants.GRID_LATE_EARLY;
        }
        if (late) {
            return AttendanceArchiveConstants.GRID_LATE;
        }
        return early ? AttendanceArchiveConstants.GRID_EARLY : AttendanceArchiveConstants.GRID_NORMAL;
    }

    /** 假种两字简称 (年假/事假/病假/调休…; 查无折「请假」) */
    static String leaveMark(Integer leaveType) {
        AttendanceLeaveTypeEnum type = AttendanceLeaveTypeEnum.ofCode(leaveType);
        return type == null ? AttendanceArchiveConstants.GRID_LEAVE_FALLBACK : type.gridText();
    }

    /** 备注明细 (按日升序: 请假 → 迟到 → 早退 → 缺卡/旷工) */
    public static String remark(List<AttendanceDailyEntity> days) {
        List<String> parts = new ArrayList<>();
        days.stream().sorted((a, b) -> a.getWorkDate().compareTo(b.getWorkDate())).forEach(d -> {
            String day = dayText(d.getWorkDate());
            int status = intOf(d.getStatus());
            if (d.getLeaveFormId() != null) {
                parts.add(String.format(AttendanceArchiveConstants.REMARK_LEAVE_TEMPLATE, day,
                        AttendanceLeaveTypeEnum.textOf(d.getLeaveType()), hoursText(d.getLeaveMinutes())));
                if (status == AttendanceDailyStatusEnum.LEAVE.code()) {
                    return;
                }
                // 半天假行 (V222 另半天按卡判): 请假文案后追判罚明细, 整天假 (分钟已清零) 到此为止
            }
            if (intOf(d.getLateMinutes()) > 0) {
                parts.add(String.format(AttendanceArchiveConstants.REMARK_LATE_TEMPLATE, day, d.getLateMinutes()));
            }
            if (intOf(d.getEarlyMinutes()) > 0) {
                parts.add(String.format(AttendanceArchiveConstants.REMARK_EARLY_TEMPLATE, day, d.getEarlyMinutes()));
            }
            if (status == AttendanceDailyStatusEnum.MISS_CARD.code()) {
                parts.add(String.format(AttendanceArchiveConstants.REMARK_MISS_TEMPLATE, day));
            } else if (status == AttendanceDailyStatusEnum.ABSENT.code()) {
                parts.add(String.format(AttendanceArchiveConstants.REMARK_ABSENT_TEMPLATE, day));
            }
        });
        return String.join(AttendanceArchiveConstants.REMARK_SEP, parts);
    }

    /** 分钟 → 小时一位小数词面 (备注用) */
    static String hoursText(Integer minutes) {
        return BigDecimal.valueOf(intOf(minutes)).divide(SIXTY, 1, RoundingMode.HALF_UP).toPlainString();
    }

    static String dayText(LocalDate date) {
        return String.format(AttendanceArchiveConstants.REMARK_DAY_FORMAT, date.getMonthValue(), date.getDayOfMonth());
    }

    /** 周几单字 (周一..周日) */
    public static String weekdayText(LocalDate date) {
        return AttendanceArchiveConstants.XLSX_WEEKDAYS[date.getDayOfWeek().getValue() - 1];
    }

    static int intOf(Integer value) {
        return value == null ? 0 : value;
    }
}
