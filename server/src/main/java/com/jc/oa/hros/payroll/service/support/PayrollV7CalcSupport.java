package com.jc.oa.hros.payroll.service.support;

import com.jc.oa.hros.payroll.PayrollV7Constants;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;

/**
 * 甲方 v7 细则公式纯函数件 (总计划 §3-D 口径正本; 对照 oa-src/web/src/biz/payroll.js salaryCalc
 * 逐项核过): D1 工龄年限 / D2 全勤判定 / D3 日工资 / D7 加班折钱。
 * 2026-11-09 组件化刀起本类只留纯算式 —— 「哪一列吃哪条式」由各计算类型引擎 (service/engine/)
 * 按项目计算类型 + 项目配置绑定决定, 旧分支「按模板列名命中覆写」整段退役 (改名即静默失效)。
 * 时长输入全部取自已落档月报 (BR-ATT-12, 落档闸在计算主流程前), 派生天数与封账分钟由考勤侧写入,
 * 本件只消费不折算。
 */
public final class PayrollV7CalcSupport {

    /** D2 全勤判定原因 (按优先序: 事假超线 → 缺勤 → 迟到早退超线 → 迟到早退 1 次 → 全勤) */
    public enum FullAttendanceReason {
        PERSONAL_LEAVE_OVER,
        ABSENT,
        LATE_MANY,
        LATE_ONCE,
        FULL
    }

    /** D2 全勤判定结论: 应发额 (= 全勤基数 × 系数, 分位规整) + 原因 */
    public record FullAttendance(BigDecimal award, FullAttendanceReason reason) {
    }

    private PayrollV7CalcSupport() {
    }

    /**
     * D3 日工资 = 基数合计 ÷ 全月应出勤天数 (C 刀口径修订: 考勤域日历窗口出数, 薪酬不自算节假日;
     * 整月员工 = 在职应出勤同值, 月中入职者不再按在职截断分母) —— 分母 ≤ 0 或基数 ≤ 0 折 0,
     * 6 位中间精度 (金额规整留给调用方乘完再做, 防二次舍入)。
     */
    public static BigDecimal dailyWage(BigDecimal baseSum, int shouldDays) {
        if (shouldDays <= 0 || nullSafe(baseSum).signum() <= 0) {
            return BigDecimal.ZERO;
        }
        return nullSafe(baseSum).divide(BigDecimal.valueOf(shouldDays), 6, RoundingMode.HALF_UP);
    }

    /**
     * D1 工龄年限 = 入职年限 (至计薪月向下取整): 年号差 − (计薪月早于入职月 ? 1 : 0), 负值折 0
     * (当月入职/未来入职不倒扣)。对照 payroll.js seniorityPay 逐年验证。
     */
    public static int seniorityYears(LocalDate hireDate, int statYear, int statMonth) {
        if (hireDate == null) {
            return 0;
        }
        int years = statYear - hireDate.getYear();
        if (statMonth < hireDate.getMonthValue()) {
            years -= 1;
        }
        return Math.max(0, years);
    }

    /**
     * D2 全勤判定 (v7 BR-SAL-3): 事假折天 > 1 天 → 0; 缺勤 > 0 → 0; 迟到早退合计 > 1 次 → 0;
     * 恰 1 次 → 90%; 其余全额。事假不吃调休抵扣 (总计划 C9 改判: 只提示不自动扣)。
     */
    public static FullAttendance fullAttendance(BigDecimal base, BigDecimal personalLeaveDays,
            int absentDays, int lateTimes) {
        BigDecimal safeBase = nullSafe(base);
        if (nullSafe(personalLeaveDays).compareTo(PayrollV7Constants.FULL_ATTENDANCE_LEAVE_DAYS_LIMIT) > 0) {
            return new FullAttendance(BigDecimal.ZERO, FullAttendanceReason.PERSONAL_LEAVE_OVER);
        }
        if (absentDays > 0) {
            return new FullAttendance(BigDecimal.ZERO, FullAttendanceReason.ABSENT);
        }
        if (lateTimes > PayrollV7Constants.FULL_ATTENDANCE_LATE_LIMIT) {
            return new FullAttendance(BigDecimal.ZERO, FullAttendanceReason.LATE_MANY);
        }
        if (lateTimes == PayrollV7Constants.FULL_ATTENDANCE_LATE_LIMIT) {
            return new FullAttendance(PayrollCalcSupport.money(
                    safeBase.multiply(PayrollV7Constants.FULL_ATTENDANCE_RATE)), FullAttendanceReason.LATE_ONCE);
        }
        return new FullAttendance(PayrollCalcSupport.money(safeBase), FullAttendanceReason.FULL);
    }

    /** D7 加班补助 = 封账折钱分钟 ÷ 60 × 加班时薪 (≤0 分钟折 0) */
    public static BigDecimal overtimePay(int overtimePayMinutes, BigDecimal otHourlyWage) {
        if (overtimePayMinutes <= 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal hours = BigDecimal.valueOf(overtimePayMinutes)
                .divide(BigDecimal.valueOf(60), 6, RoundingMode.HALF_UP);
        return PayrollCalcSupport.money(hours.multiply(nullSafe(otHourlyWage)));
    }

    private static BigDecimal nullSafe(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
