package com.jc.oa.hros.attendance.service.support;

import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.AttendanceProps;
import com.jc.oa.hros.attendance.entity.AttendanceDailyEntity;
import com.jc.oa.hros.attendance.enums.AttendanceDailyStatusEnum;
import com.jc.oa.hros.attendance.enums.AttendanceLeaveTypeEnum;
import com.jc.oa.hros.attendance.util.AttendanceLeaveUtils;
import com.jc.oa.hros.attendance.util.AttendanceShiftMinutesUtils;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 月报聚合纯函数 (V199 工资考勤全链刀②, 取代 V113 SQL monthlyAgg): 输入某员工当月全部日结行,
 * 输出各档计数与 min 契约列。口径 (总计划 §3 + 11-01 规则 B/D + 11-13 月报增强刀 A):
 * ① G1 计次 (普通区迟到早退同一状态机): 当日 ≥ 门槛分钟记 1 次并算断; 低于门槛连续 N 个
 *    工作日记 1 次后清零重数; 准时 / 请假 / 缺对应侧卡 (该侧分钟 0) 算断; 休息日无日结行天然
 *    跳过不断; 月初从零起 (按月聚合); 保密区迟到改累计规则: 低于门槛的迟到累计满 N 次记 1 次
 *    并清零, 准时 / 请假 / 缺卡 / ≥门槛迟到均不清累计 (早退两区均维持连续规则);
 * ② G2 同日多异常都记: 迟到与早退各持一个计数, 缺卡日携带的迟到照计 (DJ11/LS09);
 * ③ 实出勤按实际到岗折天: 正常/迟到/早退/缺卡日 1 天; 半天假 (portion=2) 当天上的另半天计 0.5 天
 *    (另半天缺卡/迟到/早退照计 0.5, 判罚照记); 小时假 (portion=3) 计 1 − 请假折天 (三位小数);
 *    整天假 (status=6) 计 0 天; 年假 (code 5) 不计入 leave_days / leave_minutes (D3) 但进
 *    leave_breakdown; V222 起半天假行迟到早退缺卡照计;
 * ④ 事假/病假折天 = Σ(当日 min ÷ 当日班次全天 min) 三位小数 (A3/A4), 分母取日结 shift_minutes 快照;
 * ⑤ 全假种聚合 (leave_breakdown) = 逐假种 {type, minutes, days}, days 走半天 0.5/整天 1 口径
 *    (与 leave_days 同源), 未出现假种不出键; 年假只进本档 (tip 展示) 不进算薪契约列。
 * 纯静态拆分件 (红线 16b 住 service/support/), 可裸测。
 */
public final class AttendanceMonthlyAggSupport {

    /** 单假种聚合行 (type = AttendanceLeaveTypeEnum.code; days 半天 0.5/整天 1) */
    public record LeaveBreakdownRow(int type, int minutes, BigDecimal days) {
    }

    /** 聚合结果 (全部档位; 加班次数仍由 approval 只读计数带入, 不在此) */
    public record MonthlyAgg(int shouldDays, BigDecimal attendDays, int lateCount, int lateMinutes,
            int earlyCount, int earlyMinutes, int missCardCount, int absentDays,
            BigDecimal leaveDays, int personalLeaveMinutes, BigDecimal personalLeaveDays,
            int sickLeaveMinutes, BigDecimal sickLeaveDays, int leaveMinutes,
            int overtimeMinutes, int tripMinutes, List<LeaveBreakdownRow> leaveBreakdown) {
    }

    private AttendanceMonthlyAggSupport() {
    }

    /** 聚合 (普通区连续规则; 行按归属日升序排序后逐行累计; 空表 = 无行, 调用方清月行) */
    public static MonthlyAgg aggregate(List<AttendanceDailyEntity> days, AttendanceProps props) {
        return aggregate(days, props, false);
    }

    /**
     * 聚合 (行按归属日升序排序后逐行累计; 空表 = 无行, 调用方清月行; 计次阈值经 props)。
     * confidentialLateAccumulate = true (保密区): 迟到 1~门槛-1 分钟累计满 lateStreakDays 次记 1 次,
     * 准时 / 请假 / 缺卡 / ≥门槛迟到不清累计; 早退两区仍按连续规则。
     */
    public static MonthlyAgg aggregate(List<AttendanceDailyEntity> days, AttendanceProps props,
            boolean confidentialLateAccumulate) {
        List<AttendanceDailyEntity> sorted = days.stream()
                .sorted(Comparator.comparing(AttendanceDailyEntity::getWorkDate)).toList();
        Acc acc = new Acc(props, confidentialLateAccumulate);
        for (AttendanceDailyEntity d : sorted) {
            acc.accept(d);
        }
        return acc.toAgg(sorted.size());
    }

    /** 迟到计次门槛判定 (G1): ≥ 门槛当日记 1 次; 迟到/早退共用同一门槛与连击档 */
    static boolean countsLate(int lateMinutes, AttendanceProps props) {
        return lateMinutes >= props.lateCountMinutes();
    }

    /** G1 计次状态机 (迟到/早退各持一个实例): accumulative=true 时按累计规则, 否则按连续规则 */
    private static final class G1Counter {
        private final AttendanceProps props;
        private final boolean accumulative;
        private int count;
        private int streak;

        private G1Counter(AttendanceProps props, boolean accumulative) {
            this.props = props;
            this.accumulative = accumulative;
        }

        void accept(int minutes) {
            if (minutes <= 0) {
                breakStreak();
                return;
            }
            if (countsLate(minutes, props)) {
                count++;
                if (!accumulative) {
                    streak = 0;
                }
                return;
            }
            streak++;
            if (streak >= props.lateStreakDays()) {
                count++;
                streak = 0;
            }
        }

        void breakStreak() {
            if (!accumulative) {
                streak = 0;
            }
        }
    }

    /** 累加器 (逐行状态; 迟到/早退连击 streak 各自跨行携带) */
    private static final class Acc {
        private final G1Counter late;
        private final G1Counter early;
        private BigDecimal attend = BigDecimal.ZERO;
        private int lateMinutes;
        private int earlyMinutes;
        private int miss;
        private int absent;
        private BigDecimal leaveDays = BigDecimal.ZERO;
        private int personalMin;
        private BigDecimal personalDays = BigDecimal.ZERO;
        private int sickMin;
        private BigDecimal sickDays = BigDecimal.ZERO;
        private int leaveMin;
        private int overtime;
        private int trip;
        private final Map<Integer, LeaveBreakdownRow> breakdown = new LinkedHashMap<>();

        private Acc(AttendanceProps props, boolean confidentialLateAccumulate) {
            this.late = new G1Counter(props, confidentialLateAccumulate);
            this.early = new G1Counter(props, false);
        }

        void accept(AttendanceDailyEntity d) {
            int status = d.getStatus() == null ? 0 : d.getStatus();
            // 整天假 (V222 起恒 status=6, 迟到早退分钟已清零) 独走请假档并算断两档 G1 连计 (累计区迟到不断)
            if (status == AttendanceDailyStatusEnum.LEAVE.code()) {
                late.breakStreak();
                early.breakStreak();
                acceptLeave(d);
                return;
            }
            boolean halfLeave = Integer.valueOf(AttendanceConstants.DAILY_PORTION_HALF)
                    .equals(d.getLeavePortion());
            boolean hourLeave = Integer.valueOf(AttendanceConstants.DAILY_PORTION_HOUR)
                    .equals(d.getLeavePortion());
            countStatus(d, status, halfLeave, hourLeave);
            overtime += intOf(d.getOvertimeMinutes());
            trip += intOf(d.getTripMinutes());
            if (halfLeave || hourLeave) {
                acceptLeave(d);
            }
            acceptLateEarly(intOf(d.getLateMinutes()), intOf(d.getEarlyMinutes()));
        }

        /** 出勤/缺卡/旷工计数: 半天假计 0.5 天, 小时假计 1 − 请假折天; 异常日 (含半天假) 判罚照记 */
        private void countStatus(AttendanceDailyEntity d, int status, boolean halfLeave,
                boolean hourLeave) {
            if (status >= AttendanceDailyStatusEnum.NORMAL.code()
                    && status <= AttendanceDailyStatusEnum.MISS_CARD.code()) {
                attend = attend.add(attendFractionOf(d, halfLeave, hourLeave));
            }
            if (status == AttendanceDailyStatusEnum.MISS_CARD.code()) {
                miss++;
            }
            if (status == AttendanceDailyStatusEnum.ABSENT.code()) {
                absent++;
            }
        }

        /** 单日出勤折天: 半天假 0.5; 小时假 1 − 折天; 普通日 1 (状态 1~4 同计) */
        private static BigDecimal attendFractionOf(AttendanceDailyEntity d, boolean halfLeave,
                boolean hourLeave) {
            if (halfLeave) {
                return AttendanceLeaveUtils.HALF_DAY;
            }
            if (hourLeave) {
                return AttendanceLeaveUtils.FULL_DAY.subtract(dayFractionOf(d,
                        intOf(d.getLeaveMinutes()), intOf(d.getShiftMinutes())));
            }
            return AttendanceLeaveUtils.FULL_DAY;
        }

        /** 迟到/早退 (非请假日): 同一 G1 状态机各计各的档, 同日都异常各记 1 (G2) */
        private void acceptLateEarly(int lateMin, int earlyMin) {
            lateMinutes += lateMin;
            earlyMinutes += earlyMin;
            late.accept(lateMin);
            early.accept(earlyMin);
        }

        /**
         * 请假档 (整天行 + 半天行 + 小时假行): 年假只进 leave_breakdown 不进请假档; 事假/病假分列 + 折天
         * (分母 = 日结班次全天 min 快照); breakdown 覆盖全部假种 (含年假, 未出现假种不出键);
         * 小时假 (V300) dayFraction = 折天 (min÷班次全天 min 三位小数), leave_days 不再记整天。
         */
        private void acceptLeave(AttendanceDailyEntity d) {
            Integer type = d.getLeaveType();
            int minutes = intOf(d.getLeaveMinutes());
            int shiftMinutes = intOf(d.getShiftMinutes());
            BigDecimal dayFraction = dayFractionOf(d, minutes, shiftMinutes);
            if (type != null) {
                breakdown.merge(type, new LeaveBreakdownRow(type, minutes, dayFraction),
                        (a, b) -> new LeaveBreakdownRow(a.type(), a.minutes() + b.minutes(),
                                a.days().add(b.days())));
            }
            if (type != null && type == AttendanceLeaveTypeEnum.ANNUAL.code()) {
                return;
            }
            addLeaveTotals(type, minutes, dayFraction, shiftMinutes);
        }

        /** 请假折天: 小时假 (V300) 按班次全天 min 折三位小数; 半日/整天常量 */
        private static BigDecimal dayFractionOf(AttendanceDailyEntity d, int minutes, int shiftMinutes) {
            Integer portion = d.getLeavePortion();
            if (Integer.valueOf(AttendanceConstants.DAILY_PORTION_HOUR).equals(portion)) {
                return AttendanceShiftMinutesUtils.days(minutes, shiftMinutes);
            }
            return Integer.valueOf(AttendanceConstants.DAILY_PORTION_HALF).equals(portion)
                    ? AttendanceLeaveUtils.HALF_DAY : AttendanceLeaveUtils.FULL_DAY;
        }

        /** 非年假档累计: 事假/病假分列 + 折天 (分母 = 日结班次全天 min 快照) */
        private void addLeaveTotals(Integer type, int minutes, BigDecimal dayFraction, int shiftMinutes) {
            leaveMin += minutes;
            leaveDays = leaveDays.add(dayFraction);
            if (type == null) {
                return;
            }
            if (type == AttendanceLeaveTypeEnum.PERSONAL.code()) {
                personalMin += minutes;
                personalDays = personalDays.add(AttendanceShiftMinutesUtils.days(minutes, shiftMinutes));
            } else if (type == AttendanceLeaveTypeEnum.SICK_SHORT.code()) {
                sickMin += minutes;
                sickDays = sickDays.add(AttendanceShiftMinutesUtils.days(minutes, shiftMinutes));
            }
        }

        MonthlyAgg toAgg(int shouldDays) {
            return new MonthlyAgg(shouldDays, attend, late.count, lateMinutes, early.count,
                    earlyMinutes, miss, absent, leaveDays, personalMin, personalDays, sickMin,
                    sickDays, leaveMin, overtime, trip, List.copyOf(breakdown.values()));
        }

        private static int intOf(Integer value) {
            return value == null ? 0 : value;
        }
    }
}
