package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.attendance.AttendanceArchiveConstants;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.entity.AttendanceMonthlyAdjustLogEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.entity.AttendanceMonthlyEntity;
import com.jc.oa.hros.attendance.enums.AttendanceArchiveActionEnum;
import com.jc.oa.hros.attendance.mapper.AttendanceMonthlyAdjustLogMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceMonthlyMapper;
import com.jc.oa.hros.attendance.util.AttendanceShiftMinutesUtils;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 月报封账/改判规则闸 (V199/V202 G8; V292 第二刀收敛; 红线 I-24 多行规则外置 Validator):
 * ① 封账只封已结束自然月 (ATT-1094, 正式月度考勤表口径);
 * ② 解封/改判理由必填 (ATT-1086);
 * ③ 改判列白名单 (ATT-1085) 与非负整数值 (ATT-1087, 实出勤列允许非负数且最多 3 位小数);
 * ④ 刀 B 改判置位闸: 该月有改判时重算默认拒 (ATT-1102), 须显式 overrideAdjust 才覆盖。
 * 封账态流转/前置/解封三闸在 AttendanceGroupMonthSealValidator (V292 起按组维度)。
 */
@Component
@RequiredArgsConstructor
public class AttendanceArchiveValidator {

    private final AttendanceMonthlyAdjustLogMapper logMapper;
    private final AttendanceMonthlyMapper monthlyMapper;
    private final AttendancePeriodService periodService;

    /** 改判可改列 (与月报视图键同名; 单源 AttendanceArchiveConstants.FIELD_*) */
    private static final Set<String> ADJUSTABLE = Set.of(
            AttendanceArchiveConstants.FIELD_LATE_COUNT, AttendanceArchiveConstants.FIELD_LATE_MINUTES,
            AttendanceArchiveConstants.FIELD_EARLY_COUNT, AttendanceArchiveConstants.FIELD_EARLY_MINUTES,
            AttendanceArchiveConstants.FIELD_MISS_CARD_COUNT, AttendanceArchiveConstants.FIELD_ABSENT_DAYS,
            AttendanceArchiveConstants.FIELD_ATTEND_DAYS, AttendanceArchiveConstants.FIELD_SHOULD_DAYS);

    /** 只封已结束周期: 普通组自然月, 保密区排班制组窗口末日 (本月 20 日) 早于今天 (次日起可封) */
    public void requireClosedMonth(AttendanceGroupEntity group, int year, int month) {
        if (!periodService.periodEnded(group, year, month)) {
            throw AttendanceErrorCode.SEAL_MONTH_NOT_CLOSED.of(year, month);
        }
    }

    /** 理由必填 (解封/改判) */
    public String requireRemark(String remark) {
        if (!OaTexts.hasText(remark)) {
            throw AttendanceErrorCode.ADJUST_REMARK_REQUIRED.of();
        }
        return OaTexts.trim(remark);
    }

    /** 改判列白名单 + 值域: 实出勤非负数最多 3 位小数, 其余列非负整数 */
    public void requireAdjustable(String field, BigDecimal value) {
        if (field == null || !ADJUSTABLE.contains(field)) {
            throw AttendanceErrorCode.ADJUST_FIELD_INVALID.of(OaTexts.text(field),
                    AttendanceArchiveConstants.TEXT_ADJUST_FIELDS);
        }
        if (AttendanceArchiveConstants.FIELD_ATTEND_DAYS.equals(field)) {
            requireAttendDaysValue(value);
            return;
        }
        if (!isNonNegativeInteger(value)) {
            throw AttendanceErrorCode.ADJUST_VALUE_INVALID.of(value);
        }
    }

    /** 实出勤改判值: 非负且小数位 (去尾零后) 不超过折天三位小数 */
    private static void requireAttendDaysValue(BigDecimal value) {
        if (value == null || value.signum() < 0
                || scaleOf(value) > AttendanceShiftMinutesUtils.DAY_SCALE) {
            throw AttendanceErrorCode.ADJUST_VALUE_INVALID.of(value);
        }
    }

    /** 非负整数判定 (去尾零后无小数位; 2.00 视同整数 2) */
    private static boolean isNonNegativeInteger(BigDecimal value) {
        return value != null && value.signum() >= 0 && scaleOf(value) <= 0;
    }

    private static int scaleOf(BigDecimal value) {
        return Math.max(0, value.stripTrailingZeros().scale());
    }

    /** 该员工该月改判留痕次数 (action=4; 封账干跑跳过判据与重算置位闸共用) */
    public int adjustCount(Long employeeId, int year, int month) {
        return Math.toIntExact(logMapper.selectCount(Wrappers.<AttendanceMonthlyAdjustLogEntity>lambdaQuery()
                .eq(AttendanceMonthlyAdjustLogEntity::getEmployeeId, employeeId)
                .eq(AttendanceMonthlyAdjustLogEntity::getStatYear, year)
                .eq(AttendanceMonthlyAdjustLogEntity::getStatMonth, month)
                .eq(AttendanceMonthlyAdjustLogEntity::getAction,
                        AttendanceArchiveActionEnum.ARCHIVE_ADJUST.code())));
    }

    /**
     * 批量重算已确认预检 (D15): 组在册成员存在已确认者且未带确认标志 → 拒 ATT-1115 点名
     * (重算会把这些人的月报回未确认并清确认人/时刻, 前端确认后带 acknowledgeConfirmed=true 重提)。
     */
    public void requireRecalcAcknowledged(List<AttendanceMonthlyScopeQuery.ScopeMember> members,
            int year, int month, boolean acknowledged) {
        if (acknowledged || members.isEmpty()) {
            return;
        }
        Map<Long, String> names = new LinkedHashMap<>();
        members.forEach(member -> names.put(member.employeeId(), member.employeeName()));
        List<AttendanceMonthlyEntity> confirmed = monthlyMapper.selectList(
                Wrappers.<AttendanceMonthlyEntity>lambdaQuery()
                        .in(AttendanceMonthlyEntity::getEmployeeId, names.keySet())
                        .eq(AttendanceMonthlyEntity::getStatYear, year)
                        .eq(AttendanceMonthlyEntity::getStatMonth, month)
                        .eq(AttendanceMonthlyEntity::getConfirmStatus,
                                AttendanceConstants.CONFIRM_CONFIRMED));
        if (!confirmed.isEmpty()) {
            throw AttendanceErrorCode.GROUP_RECALC_CONFIRMED.of(confirmed.stream()
                    .map(row -> OaTexts.text(names.get(row.getEmployeeId())))
                    .collect(Collectors.joining(AttendanceConstants.NAME_SEPARATOR)));
        }
    }

    /**
     * 改判置位闸 (刀 B 防错⑫): 该月有改判且未显式要求覆盖 = 拒 ATT-1102。
     * 重算会冲销改判, 默认拒绝避免无声抹掉人工终值; 前端点「重算」命中时提示后再带
     * overrideAdjust=true 重发。封账干跑遇到改判者跳过比对 (改判即终值)。
     */
    public void requireRecalcAllowed(Long employeeId, String employeeName, int year, int month,
            boolean overrideAdjust) {
        if (overrideAdjust) {
            return;
        }
        int count = adjustCount(employeeId, year, month);
        if (count > 0) {
            throw AttendanceErrorCode.RECALC_OVERRIDES_ADJUST.of(OaTexts.text(employeeName), year, month,
                    count);
        }
    }
}