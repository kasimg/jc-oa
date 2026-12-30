package com.jc.oa.hros.approval.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.approval.ApprovalErrorCode;
import com.jc.oa.hros.approval.ApprovalLeaveRuleTexts;
import com.jc.oa.hros.approval.consult.ApprovalLeaveDurationQuery;
import com.jc.oa.hros.approval.entity.ApprovalFormEntity;
import com.jc.oa.hros.approval.mapper.ApprovalAttendanceRefMapper;
import com.jc.oa.hros.approval.mapper.ApprovalAttendanceRefMapper.EmployeeBaseRow;
import com.jc.oa.hros.approval.mapper.ApprovalAttendanceRefMapper.LeaveTypeRuleRow;
import com.jc.oa.hros.approval.util.ApprovalLeaveRuleUtils;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Period;
import java.time.temporal.ChronoUnit;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 假种资格规则闸 (配给刀③; 红线 I-24 多行规则外置 Validator, 发起口一行委托):
 * 参数化规则落 hros_leave_type.ext (V208), 本类按假种消费——
 * 婚假(3): 登记日期必填 + 在职结婚 + 注册日起 1 年内 + 仅一笔 + 一笔休满资格天数 (早 3/晚 13/再婚 3);
 * 产假(7): 子类型+多胞胎数 → 天数自动核算 (128+难产15+15n / 流产 15·42·72) 且休满;
 * 陪产假(8): 休满 15 天; 丧假(4): 亲属关系+去世日期 + 去世 1 个月内 + ≤6 天 + 同一去世日期一笔;
 * 产检假(13): 自然月内已批+在途 <1 天; 必填附件闸: attachLabel + attachMinDays (本单折天 ≥ 阈值)。
 * 只读考勤/人事表投影走 {@link ApprovalAttendanceRefMapper} (红线 D19b)。
 */
@Component
@RequiredArgsConstructor
public class ApprovalLeaveEntitlementValidator {

    /** 假种码 (AttendanceLeaveTypeEnum 词面快照, 本域按数值消费): 3婚假/4丧假/7产假/8陪产假/13产检假 */
    private static final int LEAVE_MARRIAGE = 3;
    private static final int LEAVE_BEREAVEMENT = 4;
    private static final int LEAVE_MATERNITY = 7;
    private static final int LEAVE_PATERNITY = 8;
    private static final int LEAVE_PRENATAL = 13;
    /** 性别码 (PersonnelSexEnum): 0女 1男 */
    private static final int SEX_FEMALE = 0;
    private static final int SEX_MALE = 1;
    /** 晚婚年龄界 (女≥23 / 男≥25, 按结婚登记日当天足岁) */
    private static final int MARRIAGE_AGE_FEMALE_LATE = 23;
    private static final int MARRIAGE_AGE_MALE_LATE = 25;
    private static final int MARRIAGE_DAYS_NORMAL = 3;
    private static final int MARRIAGE_DAYS_LATE = 13;
    private static final int MARRIAGE_DAYS_RE = 3;
    /** 产假核算 (政策): 基数 128, 难产 +15, 多胞胎每多一婴 +15; 流产 未满4月 15 / 满4月 42 / 满7月 72 */
    private static final int MATERNITY_BASE = 128;
    private static final int MATERNITY_DIFFICULT_BONUS = 15;
    private static final int MATERNITY_MULTIPLEX_BONUS = 15;
    private static final int MATERNITY_MISCARRIAGE_LT4 = 15;
    private static final int MATERNITY_MISCARRIAGE_4TO7 = 42;
    private static final int MATERNITY_MISCARRIAGE_GE7 = 72;
    private static final int PATERNITY_DAYS = 15;
    /** 产假子类型 (ext.maternityKind) */
    private static final int MATERNITY_KIND_NORMAL = 1;
    private static final int MATERNITY_KIND_DIFFICULT = 2;
    private static final int MATERNITY_KIND_MISC_LT4 = 3;
    private static final int MATERNITY_KIND_MISC_4TO7 = 4;
    private static final int MATERNITY_KIND_MISC_GE7 = 5;
    /** 丧假亲属关系值域 (ext.relativeType) 与天数上限 */
    private static final int BEREAVEMENT_RELATIVE_MIN = 1;
    private static final int BEREAVEMENT_RELATIVE_MAX = 4;
    private static final int BEREAVEMENT_MAX_DAYS = 6;
    private final ApprovalAttendanceRefMapper refMapper;
    private final ApprovalLeaveDurationQuery leaveDurationQuery;

    /** 发起口闸 (规则行/假种非空才查); 阻断抛 APR-1109~1122, 无返回值 */
    public void check(ApprovalFormEntity form, Long applicant, LeaveTypeRuleRow rule) {
        if (form.getLeaveType() == null) {
            return;
        }
        switch (form.getLeaveType()) {
            case LEAVE_MARRIAGE -> checkMarriage(form, applicant);
            case LEAVE_BEREAVEMENT -> checkBereavement(form, applicant, rule);
            case LEAVE_MATERNITY -> checkMaternity(form);
            case LEAVE_PATERNITY -> checkPaternity(form);
            case LEAVE_PRENATAL -> checkPrenatal(form, applicant, rule);
            default -> {
            }
        }
        checkAttachment(form, applicant, rule);
    }

    /** 婚假: 登记日期 → 在职 → 一年内 → 仅一笔 → 休满资格天数 (早 3/晚 13/再婚 3) */
    private void checkMarriage(ApprovalFormEntity form, Long applicant) {
        String marriageRaw = ApprovalLeaveRuleUtils.extText(form.getExt(),
                ApprovalLeaveRuleTexts.EXT_KEY_MARRIAGE_DATE);
        if (!OaTexts.hasText(marriageRaw)) {
            throw ApprovalErrorCode.MARRIAGE_DATE_REQUIRED.of();
        }
        LocalDate marriageDate = dateOf(marriageRaw);
        if (marriageDate == null) {
            throw ApprovalErrorCode.MARRIAGE_DATE_REQUIRED.of();
        }
        EmployeeBaseRow base = refMapper.employeeBaseOf(applicant);
        if (base != null && base.hireDate() != null && marriageDate.isBefore(base.hireDate())) {
            throw ApprovalErrorCode.MARRIAGE_BEFORE_HIRE.of(marriageDate, base.hireDate());
        }
        if (form.getStartDate().isAfter(marriageDate.plusYears(1))) {
            throw ApprovalErrorCode.MARRIAGE_WINDOW_INVALID.of(marriageDate);
        }
        if (refMapper.leaveFormCountOf(applicant, LEAVE_MARRIAGE, form.getId()) > 0) {
            throw ApprovalErrorCode.MARRIAGE_USED.of();
        }
        int entitlement = marriageDaysOf(form.getExt(), marriageDate, base);
        if (spanDays(form) != entitlement) {
            throw ApprovalErrorCode.MARRIAGE_DAYS_MISMATCH.of(entitlement);
        }
    }

    /** 资格天数: 再婚自报 3 / 晚婚 (女满23 男满25) 13 / 其余 3 (生日缺失按 3 保守) */
    private int marriageDaysOf(String ext, LocalDate marriageDate, EmployeeBaseRow base) {
        if (ApprovalLeaveRuleUtils.extBool(ext, ApprovalLeaveRuleTexts.EXT_KEY_RE_MARRIED)) {
            return MARRIAGE_DAYS_RE;
        }
        if (base == null || base.sex() == null || base.birthday() == null) {
            return MARRIAGE_DAYS_NORMAL;
        }
        int age = Period.between(base.birthday(), marriageDate).getYears();
        boolean late = (base.sex() == SEX_FEMALE && age >= MARRIAGE_AGE_FEMALE_LATE)
                || (base.sex() == SEX_MALE && age >= MARRIAGE_AGE_MALE_LATE);
        return late ? MARRIAGE_DAYS_LATE : MARRIAGE_DAYS_NORMAL;
    }

    /** 产假: 子类型必填 → 天数自动核算并休满 (多胞胎仅正常/难产生效) */
    private void checkMaternity(ApprovalFormEntity form) {
        Integer kind = ApprovalLeaveRuleUtils.extInt(form.getExt(),
                ApprovalLeaveRuleTexts.EXT_KEY_MATERNITY_KIND);
        if (kind == null) {
            throw ApprovalErrorCode.MATERNITY_KIND_REQUIRED.of();
        }
        int babies = intOrZero(ApprovalLeaveRuleUtils.extText(form.getExt(),
                ApprovalLeaveRuleTexts.EXT_KEY_BABIES));
        int entitlement = switch (kind) {
            case MATERNITY_KIND_NORMAL -> MATERNITY_BASE + MATERNITY_MULTIPLEX_BONUS * babies;
            case MATERNITY_KIND_DIFFICULT -> MATERNITY_BASE + MATERNITY_DIFFICULT_BONUS
                    + MATERNITY_MULTIPLEX_BONUS * babies;
            case MATERNITY_KIND_MISC_LT4 -> MATERNITY_MISCARRIAGE_LT4;
            case MATERNITY_KIND_MISC_4TO7 -> MATERNITY_MISCARRIAGE_4TO7;
            case MATERNITY_KIND_MISC_GE7 -> MATERNITY_MISCARRIAGE_GE7;
            default -> MATERNITY_BASE;
        };
        if (spanDays(form) != entitlement) {
            throw ApprovalErrorCode.MATERNITY_DAYS_MISMATCH.of(entitlement);
        }
    }

    /** 陪产假: 休满 15 天 */
    private void checkPaternity(ApprovalFormEntity form) {
        if (spanDays(form) != PATERNITY_DAYS) {
            throw ApprovalErrorCode.PATERNITY_DAYS_MISMATCH.of();
        }
    }

    /** 丧假: 亲属关系+去世日期 → 一个月内 → ≤上限 (规则 maxDays 兜 6, 路途远审批人把关) → 同一去世日期一笔 */
    private void checkBereavement(ApprovalFormEntity form, Long applicant, LeaveTypeRuleRow rule) {
        String deathRaw = ApprovalLeaveRuleUtils.extText(form.getExt(),
                ApprovalLeaveRuleTexts.EXT_KEY_DEATH_DATE);
        Integer relative = ApprovalLeaveRuleUtils.extInt(form.getExt(),
                ApprovalLeaveRuleTexts.EXT_KEY_RELATIVE_TYPE);
        LocalDate deathDate = OaTexts.hasText(deathRaw) ? dateOf(deathRaw) : null;
        if (deathDate == null || relative == null
                || relative < BEREAVEMENT_RELATIVE_MIN || relative > BEREAVEMENT_RELATIVE_MAX) {
            throw ApprovalErrorCode.BEREAVEMENT_FIELD_REQUIRED.of();
        }
        if (form.getStartDate().isAfter(deathDate.plusMonths(1))) {
            throw ApprovalErrorCode.BEREAVEMENT_WINDOW_INVALID.of(deathDate);
        }
        Integer maxDays = ApprovalLeaveRuleUtils.extInt(rule == null ? null : rule.ext(),
                ApprovalLeaveRuleTexts.RULE_KEY_MAX_DAYS);
        if (spanDays(form) > (maxDays == null ? BEREAVEMENT_MAX_DAYS : maxDays)) {
            throw ApprovalErrorCode.BEREAVEMENT_DAYS_INVALID.of();
        }
        if (refMapper.bereavementCountOf(applicant, LEAVE_BEREAVEMENT, deathRaw, form.getId()) > 0) {
            throw ApprovalErrorCode.BEREAVEMENT_USED.of();
        }
    }

    /** 产检假: 自然月内已批+在途 (排除本单) + 本单 ≤ 月度上限 (规则 monthlyCapDays, 缺省 1) */
    private void checkPrenatal(ApprovalFormEntity form, Long applicant, LeaveTypeRuleRow rule) {
        Integer capRaw = ApprovalLeaveRuleUtils.extInt(rule == null ? null : rule.ext(),
                ApprovalLeaveRuleTexts.RULE_KEY_MONTHLY_CAP);
        int cap = capRaw == null ? 1 : capRaw;
        BigDecimal used = refMapper.leaveDaysOfMonth(applicant, LEAVE_PRENATAL,
                form.getStartDate().withDayOfMonth(1), form.getId());
        if (used.add(BigDecimal.valueOf(spanDays(form)))
                .compareTo(BigDecimal.valueOf(cap)) > 0) {
            throw ApprovalErrorCode.PRENATAL_MONTH_EXCEEDED.of(used.stripTrailingZeros().toPlainString());
        }
    }

    /** 必填附件闸: attachLabel 有值且 (无阈值 或 本单折天 ≥ 阈值) 而附件空 → 拒 APR-1122 */
    private void checkAttachment(ApprovalFormEntity form, Long applicant, LeaveTypeRuleRow rule) {
        ApprovalLeaveRuleUtils.Rule cfg = ApprovalLeaveRuleUtils.parse(rule == null ? null : rule.ext());
        if (!OaTexts.hasText(cfg.attachLabel()) || !attachmentsEmpty(form)) {
            return;
        }
        // 刀B B1: 折天统一考勤日历精算 (自然日口径 naturalDays 保留 —— 资格天数按政策自然日)
        BigDecimal days = cfg.naturalDays() != null && cfg.naturalDays()
                ? BigDecimal.valueOf(spanDays(form))
                : leaveDurationQuery.spanOf(applicant, form.getStartDate(),
                        form.getEndDate() == null ? form.getStartDate() : form.getEndDate(),
                        form.getStartSlot(), form.getEndSlot()).days();
        if (cfg.attachMinDays() == null || days.compareTo(BigDecimal.valueOf(cfg.attachMinDays())) >= 0) {
            throw ApprovalErrorCode.LEAVE_ATTACHMENT_REQUIRED.of(String.format(
                    ApprovalLeaveRuleTexts.TEXT_ATTACHMENT_REQUIRED, cfg.attachLabel()));
        }
    }

    /** 附件空判定 (空串/空数组 = 空; V170 attachments JSONB) */
    private static boolean attachmentsEmpty(ApprovalFormEntity form) {
        String raw = form.getAttachments();
        if (!OaTexts.hasText(raw)) {
            return true;
        }
        List<Object> list = OaJsonb.readAnyList(raw);
        return list.isEmpty();
    }

    /** 本单自然日跨度 (起止含; 结束空 = 单日; 资格型天数口径, 半天档不参与) */
    private static long spanDays(ApprovalFormEntity form) {
        LocalDate end = form.getEndDate() == null ? form.getStartDate() : form.getEndDate();
        return ChronoUnit.DAYS.between(form.getStartDate(), end) + 1;
    }

    private static int intOrZero(String raw) {
        if (!OaTexts.hasText(raw)) {
            return 0;
        }
        return Math.max(0, OaTexts.intOr(OaTexts.trim(raw), 0));
    }

    private static LocalDate dateOf(String raw) {
        return OaTime.parseDate(raw);
    }
}
