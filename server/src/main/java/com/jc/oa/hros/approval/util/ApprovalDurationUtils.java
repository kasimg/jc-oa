package com.jc.oa.hros.approval.util;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.approval.ApprovalAttendanceRuleTexts;
import com.jc.oa.hros.approval.enums.ApprovalDurationOpEnum;
import com.jc.oa.hros.approval.enums.ApprovalLeaveSlotEnum;
import com.jc.oa.hros.approval.enums.ApprovalTypeEnum;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * 审批时长折算与路由条件判定单源 (V145, 纯静态住 util/)。
 * 折算口径〔沙箱定案, 表单只收日期+半天档〕: 天数 × 班次工时 (小时),
 * 半天档边界日折班次工时之半; 班次缺失兜默认日工时 (oa.attendance.hours-per-day,
 * 上限 oa.approval.max-duration-days 经参传入);
 * 补卡/调班 (13/30) 不折, 恒 null。
 * 工资考勤全链刀② 扩: ext.hours 小时假直取 (hoursFromExt)。
 * 刀B (2026-11-06): 请假时长与预检折天统一考勤精算口 (端口 ApprovalLeaveDurationQuery →
 * attendance 考勤日历), 工作日估算 weekdayDays 退役 (原为「节假日/排班不在 approval 域可见」
 * 的保守估算, 假日折 0 后口径失真被 11-06 实测坐实)。
 */
public final class ApprovalDurationUtils {

    /** 半天折算系数 (0.5) */
    private static final BigDecimal HALF = BigDecimal.valueOf(5, 1);

    private ApprovalDurationUtils() {
    }

    /** 该类型是否折时长 (补卡/调班/人事四型不折) */
    public static boolean durationApplies(Integer formType) {
        ApprovalTypeEnum type = ApprovalTypeEnum.ofCode(formType);
        if (type == null) {
            return false;
        }
        return switch (type) {
            case LEAVE, TRIP, BUSINESS_TRIP, OVERTIME, CANCEL_LEAVE -> true;
            default -> false;
        };
    }

    /**
     * 时长折算 (小时, 一位小数): 跨度天 × 每日基准, 首尾半天档各折半。
     * startDate 必填, endDate 空 = 单日; endSlot 仅当止日=起日或独立日时消费半日折减。
     * defaultHoursPerDay/maxDurationDays 经 props 传入 (oa.attendance.hours-per-day /
     * oa.approval.max-duration-days; 调用方注入, 保持本件纯静态可裸测)。
     */
    public static BigDecimal hours(Integer formType, LocalDate startDate, LocalDate endDate,
            Integer startSlot, Integer endSlot, BigDecimal shiftHours,
            BigDecimal defaultHoursPerDay, int maxDurationDays) {
        if (!durationApplies(formType) || startDate == null) {
            return null;
        }
        LocalDate end = endDate == null ? startDate : endDate;
        long days = ChronoUnit.DAYS.between(startDate, end) + 1;
        if (days < 1 || days > maxDurationDays) {
            return null;
        }
        BigDecimal perDay = shiftHours == null || shiftHours.signum() <= 0
                ? defaultHoursPerDay : shiftHours;
        BigDecimal hours = perDay.multiply(BigDecimal.valueOf(days));
        if (ApprovalLeaveSlotEnum.PM.code() == slotOrFull(startSlot)) {
            hours = hours.subtract(perDay.multiply(HALF));
        }
        if (ApprovalLeaveSlotEnum.AM.code() == slotOrFull(endSlot)) {
            hours = hours.subtract(perDay.multiply(HALF));
        }
        if (hours.signum() < 0) {
            hours = BigDecimal.ZERO;
        }
        return hours.setScale(1, RoundingMode.HALF_UP);
    }

    /** 路由条件时长判定 (op 空 = 不限; 介于含双边界; duration 空 = 只匹配「不限时长」语义) */
    public static boolean matches(Integer opCode, BigDecimal bound, BigDecimal bound2,
            BigDecimal duration) {
        ApprovalDurationOpEnum op = ApprovalDurationOpEnum.ofCode(opCode);
        if (op == null) {
            return true;
        }
        if (duration == null) {
            return false;
        }
        int cmp = duration.compareTo(bound);
        return switch (op) {
            case GT -> cmp > 0;
            case GE -> cmp >= 0;
            case EQ -> cmp == 0;
            case LT -> cmp < 0;
            case LE -> cmp <= 0;
            case BETWEEN -> cmp >= 0 && bound2 != null && duration.compareTo(bound2) <= 0;
        };
    }

    /** 半日档归一 (空 = 全天档, 不折减) */
    private static int slotOrFull(Integer slot) {
        return slot == null ? -1 : slot;
    }

    /**
     * 日期跨度天 (起止含, 结束空 = 单日; 半天档不折) —— 路由「时长(天)」维 (配给刀③):
     * 小时阈值跨班次失真 (7.5h 班 3 天=22.5h vs 6h 班 4 天=24h), 天数维政策分支 [1,3] 天用。
     */
    public static BigDecimal spanDays(LocalDate startDate, LocalDate endDate) {
        if (startDate == null) {
            return null;
        }
        LocalDate end = endDate == null ? startDate : endDate;
        return BigDecimal.valueOf(ChronoUnit.DAYS.between(startDate, end) + 1);
    }

    /**
     * ext.hours 小时假 (工资考勤全链刀② B2/LV05/LV07: 请假单单日按小时请; 可空语义: 无 ext / 无键 /
     * 非正数 → null 走天数折算)。一位小数 HALF_UP 与 hours() 同宽。
     */
    public static BigDecimal hoursFromExt(String ext) {
        if (!OaTexts.hasText(ext)) {
            return null;
        }
        Object raw = OaJsonb.readMap(ext).get(ApprovalAttendanceRuleTexts.EXT_KEY_HOURS);
        if (raw == null) {
            return null;
        }
        BigDecimal hours = OaTexts.num(raw);
        if (hours == null) {
            return null;
        }
        return hours.signum() > 0 ? hours.setScale(1, RoundingMode.HALF_UP) : null;
    }
}
