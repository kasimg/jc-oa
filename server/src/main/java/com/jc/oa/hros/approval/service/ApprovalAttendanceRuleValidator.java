package com.jc.oa.hros.approval.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.approval.ApprovalAttendanceRuleTexts;
import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.ApprovalErrorCode;
import com.jc.oa.hros.approval.ApprovalLeaveRuleTexts;
import com.jc.oa.hros.approval.ApprovalProps;
import com.jc.oa.hros.approval.consult.ApprovalLeaveBalanceQuery;
import com.jc.oa.hros.approval.consult.ApprovalLeaveDurationQuery;
import com.jc.oa.hros.approval.consult.ApprovalLeaveDurationQuery.LeaveSpan;
import com.jc.oa.hros.approval.entity.ApprovalFormEntity;
import com.jc.oa.hros.approval.enums.ApprovalTypeEnum;
import com.jc.oa.hros.approval.mapper.ApprovalAttendanceRefMapper;
import com.jc.oa.hros.approval.mapper.ApprovalAttendanceRefMapper.LeaveTypeRuleRow;
import com.jc.oa.hros.approval.util.ApprovalAttendanceMinutesUtils;
import com.jc.oa.hros.approval.util.ApprovalDurationUtils;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 审批发起口考勤规则闸 (工资考勤全链刀② B2/B3/C1/C3; 红线 I-24 多行规则外置 Validator):
 * ① 加班 (12): 单日单据 (APR-1108); ext.startTime/endTime 成对且结束晚于开始 (APR-1107); 须提前申请 ——
 *    带时刻 = 开始时刻晚于现在, 不带 = 开始日期晚于今天 (APR-1106);
 * ② 请假 (9): 区间闸 (刀B B2: 跨度上限 APR-1083 / 未挂考勤组 APR-1127 / 折算 0 APR-1126);
 *    假种资格规则 (配给刀③ {@link ApprovalLeaveEntitlementValidator} 一行委托, APR-1109~1122);
 *    服务端自算分钟落 ext (切片2 D40: 按天 = 考勤日历 leaveCalc 同源, 按小时 = 起止日期+时刻直减);
 *    按小时假种 ext.hours 须与自算小时一致 (APR-1139, 不一致拒);
 *    小时假 (ext.hours) 须为假种 min_minutes 整数倍 (APR-1104, 天/半天档不受此校验);
 *    事假须带 ext.hours (2026-11-05 小时制刀, APR-1124 关半天档旁路); 小时数不超范围容量 (APR-1125,
 *    刀B 起按考勤日历出勤日全天分钟精算); 额度假种不透支 (APR-1105, {@link ApprovalLeaveBalanceValidator}
 *    一行委托, 刀B B3 起考勤日历精算 + 在途占用计入);
 * ③ 事假 (1) 提示链 (只提示不拦): 有调休余额提示调休 (C3/C9); ≥1 出勤日且有年假余额追加年假提示。
 * ④ 调换班 (30) 组类型闸 (G13): 固定班/弹性/不打卡组一律拒 (APR-1130); ext.workDate 可判读闸
 *    (APR-1150, presence 闸在 ApprovalFactory, 班次存在性闸在 attendance 回写侧)。
 * ⑤ 补卡 (13): 卡类型就近推导 / 可补天数窗口 / 月度上限三闸整体外置 {@link ApprovalPatchCardRuleValidator}
 *    一行委托 (2026-11-14 拆出防超 300 行; 刀5 起 punchedAt 收前端手选时刻)。
 * ⑥ 公出 (10): ext.startTime/endTime 选填, 填则成对 HH:mm 且结束晚于开始 (APR-1137, 照加班时刻段同形;
 *    跨夜按起止日期+时刻完整比较 —— 22:00 ~ 次日 02:00 合法; 分钟数由 {@link ApprovalAttendanceMinutesUtils}
 *    在写侧算好落 ext.durationMinutes, 本闸仍只做合法性闸, 不新增时刻必填 —— D38 过渡期)。
 * 时长精算走 approval 域端口 {@link ApprovalLeaveDurationQuery} (attendance 实现, 域间反转照
 * writeback 手法, 与批准回写扣减同一算法); attendance 表投影仍走 ApprovalAttendanceRefMapper
 * (红线 D19b)。补卡侧考勤口径参数与排班端口随补卡三闸迁入 {@link ApprovalPatchCardRuleValidator}。
 */
@Component
@RequiredArgsConstructor
public class ApprovalAttendanceRuleValidator {

    private static final BigDecimal MINUTES_PER_HOUR = BigDecimal.valueOf(60);
    /** 事假码 / 年假码 (hros_leave_type.code, 值域单源 attendance 域, 本域只按数值消费) */
    private static final int LEAVE_PERSONAL = 1;
    private static final int LEAVE_ANNUAL = 5;
    /** 假种单位「小时」(hros_leave_type.unit, 1 天/2 小时); 小时档 = 该单位 或 事假码
     *  (2026-11-05 拍板事假库值单位留「天」仍按分钟制申请, 与 web isHourLeaveType 同值双源) */
    private static final int LEAVE_UNIT_HOUR = 2;
    /** 排班制组类型码 (hros_att_group.attendance_type; 值域单源 AttendanceGroupTypeEnum, 本域只按数值消费) */
    private static final int GROUP_TYPE_SCHEDULED = 2;
    private final ApprovalAttendanceRefMapper refMapper;
    private final ApprovalLeaveBalanceQuery leaveBalanceQuery;
    private final ApprovalLeaveEntitlementValidator entitlementValidator;
    private final ApprovalLeaveBalanceValidator balanceValidator;
    private final ApprovalLeaveDurationQuery leaveDurationQuery;
    private final ApprovalPatchCardRuleValidator patchCardValidator;
    private final ApprovalProps approvalProps;

    /** 发起口闸 (durationHours 已折算后调用); 返回提示文案 (null = 无提示)。
     *  时间三段式三型的分钟数在此先算好落 ext (D3/D39; duration_hours 链路不动, 补卡侧同样就地改 ext 有先例) */
    public String check(ApprovalFormEntity form, Long applicant) {
        ApprovalAttendanceMinutesUtils.attach(form);
        ApprovalTypeEnum type = ApprovalTypeEnum.ofCode(form.getFormType());
        if (type == ApprovalTypeEnum.OVERTIME) {
            checkOvertime(form);
            return null;
        }
        if (type == ApprovalTypeEnum.TRIP || type == ApprovalTypeEnum.BUSINESS_TRIP) {
            checkOuting(form);
            return null;
        }
        if (type == ApprovalTypeEnum.PATCH_CARD) {
            patchCardValidator.check(form, applicant);
            return null;
        }
        if (type == ApprovalTypeEnum.LEAVE) {
            return checkLeave(form, applicant, checkLeaveSpan(form, applicant));
        }
        if (type == ApprovalTypeEnum.SHIFT_EXCHANGE) {
            checkShiftExchange(form, applicant);
            return null;
        }
        return null;
    }

    /**
     * 调换班 (30) 申请闸 (G13 2026-11-14): 固定班/弹性/不打卡组一律拒 —— 只有排班制 (2) 的日结
     * 读排班矩阵, 其余组批了不生效 (AttendanceCalendarService.shiftFor 仅 SCHEDULED 读排班);
     * 未挂组 (类型查无) 走回写侧既有留痕跳过口径, 本闸不另判。
     * workDate 可判读闸 (调班断链修复刀): 回写侧 LocalDate.parse 严格 ISO, 非法值留到回写才炸
     * 不如发起口折 APR-1150 带字段名 (照 ApprovalPatchCardRuleValidator.requireWorkDate 同形)。
     */
    private void checkShiftExchange(ApprovalFormEntity form, Long applicant) {
        Integer groupType = refMapper.attendanceTypeOf(applicant);
        if (groupType != null && groupType != GROUP_TYPE_SCHEDULED) {
            throw ApprovalErrorCode.SHIFT_EXCHANGE_FIXED_GROUP.of();
        }
        Map<String, Object> ext = OaTexts.hasText(form.getExt()) ? OaJsonb.readMap(form.getExt()) : Map.of();
        try {
            LocalDate.parse(OaTexts.trim(String.valueOf(ext.get(ApprovalConstants.NODE_KEY_WORK_DATE))));
        } catch (DateTimeParseException e) {
            throw ApprovalErrorCode.SHIFT_EXCHANGE_EXT_INVALID.of(ApprovalConstants.NODE_KEY_WORK_DATE);
        }
    }

    /**
     * 请假区间闸 (刀B B2, 全部请假单含不归假种): ① 跨度上限 APR-1083 (先判防超长区间逐日查库);
     * ② 未挂考勤组 APR-1127 (2026-11-06 拍板先挂组); ③ 折算 0 APR-1126 —— 全休息日/节假日/当日休息班;
     * 手填小时看区间容量 (不看时段)。返回本单精算结果供后续闸复用。
     */
    private LeaveSpan checkLeaveSpan(ApprovalFormEntity form, Long applicant) {
        BigDecimal days = ApprovalDurationUtils.spanDays(form.getStartDate(), form.getEndDate());
        if (days == null || days.intValue() > approvalProps.maxDurationDays()) {
            throw ApprovalErrorCode.DURATION_INVALID.of(ApprovalConstants.TEXT_DURATION_RANGE);
        }
        LeaveSpan span = leaveDurationQuery.spanOf(applicant, form.getStartDate(), form.getEndDate(),
                form.getStartSlot(), form.getEndSlot());
        if (!span.hasGroup()) {
            throw ApprovalErrorCode.LEAVE_NO_ATTENDANCE_GROUP.of();
        }
        boolean byHours = ApprovalDurationUtils.hoursFromExt(form.getExt()) != null;
        if ((byHours ? span.capacityMinutes() : span.minutes()) <= 0) {
            throw ApprovalErrorCode.LEAVE_ZERO_DURATION.of();
        }
        return span;
    }

    /** 加班: 单日 + 时刻成对合法 + 提前申请 */
    private void checkOvertime(ApprovalFormEntity form) {
        if (form.getEndDate() != null && !form.getEndDate().equals(form.getStartDate())) {
            throw ApprovalErrorCode.OVERTIME_SINGLE_DAY.of();
        }
        Map<String, Object> ext = OaTexts.hasText(form.getExt()) ? OaJsonb.readMap(form.getExt()) : Map.of();
        Object startRaw = ext.get(ApprovalAttendanceRuleTexts.EXT_KEY_START_TIME);
        Object endRaw = ext.get(ApprovalAttendanceRuleTexts.EXT_KEY_END_TIME);
        LocalTime start = timeOf(startRaw);
        LocalTime end = timeOf(endRaw);
        if ((startRaw != null || endRaw != null) && (start == null || end == null || !end.isAfter(start))) {
            throw ApprovalErrorCode.OVERTIME_TIME_INVALID.of();
        }
        LocalDateTime now = OaTime.now();
        if (start != null) {
            if (!form.getStartDate().atTime(start).isAfter(now)) {
                throw ApprovalErrorCode.OVERTIME_NOT_ADVANCE.of(form.getStartDate().atTime(start).format(OaTime.MINUTE));
            }
        } else if (!form.getStartDate().isAfter(now.toLocalDate())) {
            throw ApprovalErrorCode.OVERTIME_NOT_ADVANCE.of(form.getStartDate());
        }
    }

    /** 公出: 开始/结束时刻选填, 填则成对 HH:mm 且结束晚于开始 (照加班时刻段同形; 不判单日/提前);
     *  比较取完整起止日期时间 (止日空 = 起日), 跨夜 22:00 ~ 次日 02:00 照算合法 */
    private void checkOuting(ApprovalFormEntity form) {
        Map<String, Object> ext = OaTexts.hasText(form.getExt()) ? OaJsonb.readMap(form.getExt()) : Map.of();
        Object startRaw = ext.get(ApprovalAttendanceRuleTexts.EXT_KEY_START_TIME);
        Object endRaw = ext.get(ApprovalAttendanceRuleTexts.EXT_KEY_END_TIME);
        LocalTime start = timeOf(startRaw);
        LocalTime end = timeOf(endRaw);
        LocalDate endDate = form.getEndDate() == null ? form.getStartDate() : form.getEndDate();
        if ((startRaw != null || endRaw != null) && (start == null || end == null
                || !endDate.atTime(end).isAfter(form.getStartDate().atTime(start)))) {
            throw ApprovalErrorCode.OUTING_TIME_INVALID.of();
        }
    }

    /** 请假: 服务端自算分钟落 ext (按天日历 / 小时制窗口工时, 未挂组/无时刻回落直减) → 资格规则
     *  → D40 比对 → 粒度 (小时假) → 额度不透支 → 事假提示链 (后半段拆 checkLeaveRule 守 40 行闸) */
    private String checkLeave(ApprovalFormEntity form, Long applicant, LeaveSpan span) {
        LeaveTypeRuleRow rule = form.getLeaveType() == null
                ? null : refMapper.leaveTypeRuleOf(form.getLeaveType());
        // 小时档判据与 web isHourLeaveType 同值双源: 单位=小时, 或事假 (2026-11-05 拍板库值单位留「天」按分钟制申请)
        boolean byHour = rule != null && (Integer.valueOf(LEAVE_UNIT_HOUR).equals(rule.unit())
                || Integer.valueOf(LEAVE_PERSONAL).equals(form.getLeaveType()));
        // 小时制窗口工时精算 (事假工时精算刀 2026-12-07, 全部小时制假种): 时刻齐取窗口∩班次工时 (扣午休/休息日,
        // 整天假 = 班次全天工时), 未挂组/时刻缺 = null 回落完整直减 (锚点 D)
        Integer hourMinutes = null;
        if (byHour) {
            Map<String, Object> leaveExt = OaTexts.hasText(form.getExt())
                    ? OaJsonb.readMap(form.getExt()) : Map.of();
            LocalTime st = timeOf(leaveExt.get(ApprovalAttendanceRuleTexts.EXT_KEY_START_TIME));
            LocalTime et = timeOf(leaveExt.get(ApprovalAttendanceRuleTexts.EXT_KEY_END_TIME));
            if (st != null && et != null) {
                hourMinutes = leaveDurationQuery.windowMinutesOf(applicant, form.getStartDate(), st,
                        form.getEndDate() == null ? form.getStartDate() : form.getEndDate(), et);
            }
        }
        Integer serverMinutes = ApprovalAttendanceMinutesUtils.attachLeave(form, byHour, hourMinutes,
                span.minutes(), span.days());
        if (rule == null) {
            return null;
        }
        return checkLeaveRule(form, applicant, rule, byHour, serverMinutes, span);
    }

    private String checkLeaveRule(ApprovalFormEntity form, Long applicant, LeaveTypeRuleRow rule,
            boolean byHour, Integer serverMinutes, LeaveSpan span) {
        entitlementValidator.check(form, applicant, rule);
        BigDecimal extHours = ApprovalDurationUtils.hoursFromExt(form.getExt());
        if (byHour && extHours != null && serverMinutes != null) {
            checkHoursMatch(extHours, serverMinutes);
        }
        int minMinutes = rule.minMinutes() == null ? 0 : rule.minMinutes();
        if (extHours != null && minMinutes > 0) {
            int minutes = toMinutes(extHours);
            if (minutes % minMinutes != 0) {
                throw ApprovalErrorCode.LEAVE_GRANULARITY_INVALID.of(rule.name(), minMinutes, minutes);
            }
        }
        if (form.getLeaveType() == LEAVE_PERSONAL && extHours == null) {
            throw ApprovalErrorCode.LEAVE_HOURS_REQUIRED.of(rule.name());
        }
        if (extHours != null) {
            checkHoursCapacity(extHours, span);
        }
        if (Boolean.TRUE.equals(rule.hasBalance())) {
            balanceValidator.check(form, applicant, rule, extHours, span);
            return null;
        }
        if (form.getLeaveType() == LEAVE_PERSONAL) {
            return personalHintOf(applicant, form.getStartDate().getYear(), span);
        }
        return null;
    }

    /** D40 比对: 按小时假种 ext.hours 须等于服务器按起止时刻自算小时 (同 0.1h 舍入宽, 不一致拒) */
    private static void checkHoursMatch(BigDecimal extHours, int serverMinutes) {
        BigDecimal serverHours = ApprovalAttendanceMinutesUtils.hoursOf(serverMinutes);
        if (extHours.compareTo(serverHours) != 0) {
            throw ApprovalErrorCode.LEAVE_HOURS_MISMATCH.of(
                    extHours.stripTrailingZeros().toPlainString(),
                    serverHours.stripTrailingZeros().toPlainString());
        }
    }

    /** 小时容量闸: ext.hours ≤ 区间出勤日全天工时 (刀B B1 起考勤日历口径, APR-1125, 防小时数超出区间物理容量) */
    private void checkHoursCapacity(BigDecimal extHours, LeaveSpan span) {
        BigDecimal capacity = BigDecimal.valueOf(span.capacityMinutes())
                .divide(MINUTES_PER_HOUR, 1, RoundingMode.HALF_UP);
        if (extHours.compareTo(capacity) > 0) {
            throw ApprovalErrorCode.LEAVE_HOURS_OVER_RANGE.of(
                    extHours.stripTrailingZeros().toPlainString(),
                    capacity.stripTrailingZeros().toPlainString());
        }
    }

    /** 事假提示链 (只提示不拦): 有调休余额提示调休 (C3/C9); ≥1 出勤日且有年假余额追加年假提示 */
    private String personalHintOf(Long applicant, int year, LeaveSpan span) {
        List<String> hints = new ArrayList<>();
        long comp = leaveBalanceQuery.compensatoryMinutesOf(applicant, year);
        if (comp > 0) {
            hints.add(String.format(ApprovalAttendanceRuleTexts.HINT_USE_COMPENSATORY_FIRST, comp));
        }
        if (span.days().compareTo(BigDecimal.ONE) >= 0) {
            BigDecimal annual = leaveBalanceQuery.balanceDaysOf(applicant, LEAVE_ANNUAL, year);
            BigDecimal prev = leaveBalanceQuery.balanceDaysOf(applicant, LEAVE_ANNUAL, year - 1);
            BigDecimal left = (annual == null ? BigDecimal.ZERO : annual)
                    .add(prev == null ? BigDecimal.ZERO : prev);
            if (left.signum() > 0) {
                hints.add(String.format(ApprovalLeaveRuleTexts.HINT_USE_ANNUAL_FIRST,
                        left.stripTrailingZeros().toPlainString()));
            }
        }
        return hints.isEmpty() ? null : String.join(ApprovalLeaveRuleTexts.HINT_SEPARATOR, hints);
    }

    private static int toMinutes(BigDecimal hours) {
        return hours.multiply(MINUTES_PER_HOUR).setScale(0, RoundingMode.HALF_UP).intValue();
    }

    /** HH:mm 解析 (空/非法 null) */
    private static LocalTime timeOf(Object raw) {
        if (raw == null || !OaTexts.hasText(String.valueOf(raw))) {
            return null;
        }
        try {
            return LocalTime.parse(OaTexts.trim(String.valueOf(raw)));
        } catch (DateTimeParseException e) {
            // swallow-ok: HH:mm 时刻容错解析, 非法折 null (暂无对应 OaTime 单点)
            return null;
        }
    }
}
