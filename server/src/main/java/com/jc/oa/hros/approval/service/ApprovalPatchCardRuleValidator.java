package com.jc.oa.hros.approval.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.ApprovalErrorCode;
import com.jc.oa.hros.approval.consult.ApprovalAttendancePropsQuery;
import com.jc.oa.hros.approval.consult.ApprovalPatchCardShiftQuery;
import com.jc.oa.hros.approval.dto.ApprovalPatchCardUsageView;
import com.jc.oa.hros.approval.entity.ApprovalFormEntity;
import com.jc.oa.hros.approval.mapper.ApprovalAttendanceRefMapper;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 补卡 (formType=13) 申请口规则闸 (红线 I-24 多行规则外置 Validator; 2026-11-14 打卡解禁线刀①
 * 自 {@link ApprovalAttendanceRuleValidator} 抽出防超 300 行):
 * ① 卡类型就近推导 (刀5 补卡改版 2026-11-15) —— punchedAt = 前端手选时刻原样落库,
 * punchType 服务端按「手选时刻与当日排班上/下班时刻就近匹配」单点推导落值不信任前端
 * (上班卡锚 = workStart / 下班卡锚 = workEnd, 与日结判罚同源);
 * 未挂组/休息班/当日未排班 APR-1128 拒。
 * ② 可补天数窗口 (G11 + 2026-12-15 全局默认) —— 组 patch_card_days 优先, 组未配落全局
 * sys_config attendance.patch_card_days (默认 7), 只能补 [今天−N, 今天] 内的卡 (APR-1131)。
 * ③ 仅限当月 (2026-12-15 补卡时限刀) —— 全局开关 attendance.patch_card_current_month_only
 * 开时补卡日期须与今天同自然月 (APR-1151); 闸序在窗口后月限前 (保 e2e B4 窗外码位)。
 * ④ 月度上限 (考勤闭环测试刀 Q14) —— 组 patch_card_monthly_limit 优先, 组未配落全局 attendance
 * 参数; 按补卡日期 (ext.workDate) 所在自然月的已批+在途计数, 达上限整单拒 (APR-1123); 0 = 不限。
 * 人事补录端点 (AttendancePunchWriteService.record) 不过本闸。
 */
@Component
@RequiredArgsConstructor
public class ApprovalPatchCardRuleValidator {

    private final ApprovalAttendanceRefMapper refMapper;
    private final ApprovalAttendancePropsQuery attendancePropsQuery;
    private final ApprovalPatchCardShiftQuery patchCardShiftQuery;

    /** 补卡闸入口: 卡类型就近推导 → 可补天数窗口 → 仅限当月 → 月度上限 */
    public void check(ApprovalFormEntity form, Long applicant) {
        derivePunchType(form, applicant);
        checkLimit(form, applicant);
    }

    /**
     * 卡类型就近推导: 就地落值 ext.punchType (本闸先于 insert 执行, 落值随单落库, 回写 handler 与
     * 详情展示同吃这份 ext; 前端若塞 punchType 一律被推导值覆写)。workDate/punchedAt 解析失败折
     * APR-1082 (推导点须可判读); 无排班 APR-1128 (与旧带出口径同判)。
     */
    private void derivePunchType(ApprovalFormEntity form, Long applicant) {
        Map<String, Object> ext = OaJsonb.readMap(form.getExt());
        LocalDate workDate = requireWorkDate(ext);
        LocalDateTime punchedAt = requirePunchedAt(ext);
        ApprovalPatchCardShiftQuery.ShiftSpan span = patchCardShiftQuery.spanOf(applicant, workDate);
        if (span == null) {
            throw ApprovalErrorCode.PATCH_CARD_NO_SHIFT.of(workDate.format(OaTime.DATE));
        }
        ext.put(ApprovalConstants.NODE_KEY_PUNCH_TYPE,
                nearestPunchType(punchedAt.toLocalTime(), span));
        form.setExt(OaJsonb.write(ext));
    }

    /**
     * 就近匹配单源 (刀5): 手选时刻与班段上/下班时刻时间差绝对值, 近上班 = 1 上班卡,
     * 否则 2 下班卡 (等距归上班卡)。班次跨夜被写侧闸拒 (ATT-1004), 两锚同日直接比。
     */
    private static int nearestPunchType(LocalTime at, ApprovalPatchCardShiftQuery.ShiftSpan span) {
        Duration toStart = Duration.between(at, span.workStart()).abs();
        Duration toEnd = Duration.between(at, span.workEnd()).abs();
        return toStart.compareTo(toEnd) <= 0 ? 1 : 2;
    }

    /** 上班日期必可判读 (推导点须可判读, 折 APR-1082) */
    private LocalDate requireWorkDate(Map<String, Object> ext) {
        LocalDate workDate = OaTime.parseDate(OaTexts.text(ext.get(ApprovalConstants.NODE_KEY_WORK_DATE)));
        if (workDate == null) {
            throw ApprovalErrorCode.PATCH_CARD_EXT_INVALID.of(ApprovalConstants.NODE_KEY_WORK_DATE);
        }
        return workDate;
    }

    /** 手选时刻必可判读 (yyyy-MM-dd HH:mm:ss; 折 APR-1082) */
    private LocalDateTime requirePunchedAt(Map<String, Object> ext) {
        String raw = OaTexts.trim(OaTexts.text(ext.get(ApprovalConstants.NODE_KEY_PUNCHED_AT)));
        LocalDateTime punchedAt = parseDateTime(raw);
        if (punchedAt == null) {
            throw ApprovalErrorCode.PATCH_CARD_EXT_INVALID.of(ApprovalConstants.NODE_KEY_PUNCHED_AT);
        }
        return punchedAt;
    }

    /** 空格分隔时刻解析 (与回写 handler 同款 OaTime.DATE_TIME; OaTime.parseDateTime 是 ISO 'T' 形不适用) */
    private static LocalDateTime parseDateTime(String raw) {
        if (raw.isEmpty()) {
            return null;
        }
        try {
            return LocalDateTime.parse(raw, OaTime.DATE_TIME);
        } catch (DateTimeParseException e) {
            // swallow-ok: 空格分隔时刻容错解析, 非法折 null 由调用点折 APR-1082
            return null;
        }
    }

    /** 补卡上限闸: ① 天数窗口 ② 仅限当月 (APR-1151) ③ 月度上限 (组值优先, 全局兜底; APR-1123) */
    private void checkLimit(ApprovalFormEntity form, Long applicant) {
        Map<String, Object> ext = OaTexts.hasText(form.getExt()) ? OaJsonb.readMap(form.getExt()) : Map.of();
        Object workDate = ext.get(ApprovalConstants.NODE_KEY_WORK_DATE);
        if (workDate == null || !OaTexts.hasText(String.valueOf(workDate))) {
            return;
        }
        String workDateText = OaTexts.trim(String.valueOf(workDate));
        checkWindow(applicant, workDateText);
        checkCurrentMonth(workDateText);
        String yearMonth = workDateText.length() > 7 ? workDateText.substring(0, 7) : workDateText;
        ApprovalPatchCardUsageView usage = usageOf(applicant, yearMonth);
        if (usage.limit() > 0 && usage.used() >= usage.limit()) {
            throw ApprovalErrorCode.PATCH_CARD_MONTH_LIMIT.of(usage.limit(), usage.used());
        }
    }

    /**
     * 补卡月度用量 (本闸与发起页「本月已补 N/M 次」共源): used = 该月审批中 + 已通过单数,
     * limit = 组值优先、未配落全局, 0 = 不限 (闸在 apply 前调用, 本单尚未落库, 无需排除自身)。
     *
     * @param yearMonth yyyy-MM (补卡日期所在自然月)
     */
    public ApprovalPatchCardUsageView usageOf(Long applicant, String yearMonth) {
        int limit = attendancePropsQuery.patchCardMonthlyLimitOf(applicant);
        int used = refMapper.patchCardCountOfMonth(applicant, yearMonth, null);
        return new ApprovalPatchCardUsageView(used, limit);
    }

    /** 可补天数窗口 (G11 + 全局默认): 只许补 [今天−N, 今天] 内的卡 (0 = 仅当天; 组值优先, 未配落全局 7) */
    private void checkWindow(Long applicant, String workDateText) {
        int days = attendancePropsQuery.patchCardDaysOf(applicant);
        LocalDate workDate = OaTime.parseDate(workDateText.length() > 10
                ? workDateText.substring(0, 10) : workDateText);
        if (workDate == null) {
            return;
        }
        LocalDate earliest = OaTime.today().minusDays(days);
        if (workDate.isBefore(earliest)) {
            throw ApprovalErrorCode.PATCH_CARD_DAYS_EXCEEDED.of(days);
        }
    }

    /** 仅限当月闸 (2026-12-15): 开关开时补卡日期须与今天同自然月 (APR-1151); 不可判读日期留推导闸折 1082 */
    private void checkCurrentMonth(String workDateText) {
        if (!attendancePropsQuery.patchCardCurrentMonthOnly()) {
            return;
        }
        LocalDate workDate = OaTime.parseDate(workDateText.length() > 10
                ? workDateText.substring(0, 10) : workDateText);
        if (workDate == null) {
            return;
        }
        if (!YearMonth.from(workDate).equals(YearMonth.from(OaTime.today()))) {
            throw ApprovalErrorCode.PATCH_CARD_CROSS_MONTH.of();
        }
    }
}
