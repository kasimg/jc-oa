package com.jc.oa.hros.attendance.service.support;

import com.jc.oa.hros.attendance.AttendanceArchiveConstants;
import com.jc.oa.hros.attendance.entity.AttendanceMonthlyEntity;
import com.jc.oa.hros.attendance.util.AttendanceShiftMinutesUtils;
import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 月报封账纯函数 (V292 整组封账): ① 摘要串 = 封账干跑比对单源 (原 11 列 + personal/sick 折天 /
 * overtimeCount / tripMinutes 四列 payroll 引擎消费列; 字段序与 SEAL_DIGEST_FORMAT 一一对应);
 * ② 未结清款项判定 = 该月月报存在任一非零数值 (D26 落地口径)。
 * 干跑聚合由 AttendanceMonthlyAggregateQueryService 出内存实体, 本类只做纯计算。
 */
public final class AttendanceMonthlySealSupport {

    private AttendanceMonthlySealSupport() {
    }

    /** 摘要串 (月行 11+4 列快照; 改字段序必须同步 SEAL_DIGEST_FORMAT) */
    public static String digest(AttendanceMonthlyEntity m, int remainingCompMinutes) {
        return String.format(AttendanceArchiveConstants.SEAL_DIGEST_FORMAT,
                intOf(m.getShouldDays()), daysOf(m.getAttendDays()), intOf(m.getLateCount()),
                intOf(m.getLateMinutes()), intOf(m.getEarlyCount()), intOf(m.getEarlyMinutes()),
                intOf(m.getMissCardCount()), intOf(m.getAbsentDays()),
                intOf(m.getLeaveMinutes()), intOf(m.getOvertimeMinutes()), remainingCompMinutes,
                daysOf(m.getPersonalLeaveDays()), daysOf(m.getSickLeaveDays()),
                intOf(m.getOvertimeCount()), intOf(m.getTripMinutes()));
    }

    /** 折天三位小数定宽 (库列 NUMERIC(6,3); 干跑内存值与库内行同刻度再比) */
    private static String daysOf(BigDecimal value) {
        return (value == null ? BigDecimal.ZERO : value)
                .setScale(AttendanceShiftMinutesUtils.DAY_SCALE, RoundingMode.HALF_UP)
                .toPlainString();
    }

    /** 当月月报是否存在任一非零数值 (D26 未结清款项: 该月月报有非零即算, 当年调休余额另算) */
    public static boolean hasNonZeroValues(AttendanceMonthlyEntity m) {
        return intOf(m.getShouldDays()) != 0 || nonZero(m.getAttendDays())
                || intOf(m.getLateCount()) != 0 || intOf(m.getLateMinutes()) != 0
                || intOf(m.getEarlyCount()) != 0 || intOf(m.getEarlyMinutes()) != 0
                || intOf(m.getMissCardCount()) != 0 || intOf(m.getAbsentDays()) != 0
                || intOf(m.getOvertimeCount()) != 0 || intOf(m.getPersonalLeaveMinutes()) != 0
                || intOf(m.getSickLeaveMinutes()) != 0 || intOf(m.getLeaveMinutes()) != 0
                || intOf(m.getOvertimeMinutes()) != 0 || intOf(m.getOvertimePayMinutes()) != 0
                || intOf(m.getTripMinutes()) != 0 || nonZero(m.getLeaveDays())
                || nonZero(m.getPersonalLeaveDays()) || nonZero(m.getSickLeaveDays());
    }

    private static boolean nonZero(BigDecimal value) {
        return value != null && value.signum() != 0;
    }

    private static int intOf(Integer value) {
        return value == null ? 0 : value;
    }
}