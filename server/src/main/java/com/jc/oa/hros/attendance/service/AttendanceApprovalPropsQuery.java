package com.jc.oa.hros.attendance.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.approval.consult.ApprovalAttendancePropsQuery;
import com.jc.oa.hros.attendance.AttendancePatchCardConstants;
import com.jc.oa.hros.attendance.AttendanceProps;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupMemberEntity;
import com.jc.oa.hros.attendance.mapper.AttendanceSysConfigRefMapper;
import java.math.BigDecimal;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 考勤口径适配 (2026-11-07 域边界从严刀): 实现 approval 域端口
 * {@link ApprovalAttendancePropsQuery}, 委托 {@link AttendanceProps} —— 口径参数单源
 * 考勤配置, 审批发起链 (时长折算日工时 / 补卡月度上限 APR-1123) 经端口消费,
 * approval 不依赖本域配置类。照 {@code AttendanceApprovalBalanceQuery} 手法:
 * 只读薄适配不牵写服务防 bean 环。
 * G11 (2026-11-14): 补卡上限/可补天数改按组优先 (hros_att_group.patch_card_*), 组未配回落全局参数。
 * 2026-12-15 补卡时限刀: 可补天数补全局默认 (sys_config attendance.patch_card_days, 缺省 7,
 * 组 NULL 从「不限」改「跟全局」); 新增仅限当月开关读口 (经 AttendanceSysConfigRefMapper 窄读)。
 */
@Service
@RequiredArgsConstructor
public class AttendanceApprovalPropsQuery implements ApprovalAttendancePropsQuery {

    private final AttendanceProps props;
    private final AttendanceQueryService queryService;
    private final AttendanceSysConfigRefMapper configRefMapper;

    @Override
    public BigDecimal hoursPerDay() {
        return props.hoursPerDay();
    }

    @Override
    public int patchCardMonthlyLimit() {
        return props.patchCardMonthlyLimit();
    }

    @Override
    public int patchCardMonthlyLimitOf(Long sysUserId) {
        AttendanceGroupEntity group = groupOf(sysUserId);
        if (group == null || group.getPatchCardMonthlyLimit() == null) {
            return props.patchCardMonthlyLimit();
        }
        return group.getPatchCardMonthlyLimit();
    }

    @Override
    public int patchCardDaysOf(Long sysUserId) {
        AttendanceGroupEntity group = groupOf(sysUserId);
        if (group != null && group.getPatchCardDays() != null) {
            return group.getPatchCardDays();
        }
        return globalPatchCardDays();
    }

    @Override
    public boolean patchCardCurrentMonthOnly() {
        return !AttendancePatchCardConstants.CONFIG_VALUE_FALSE.equals(configRefMapper.valueByKey(
                AttendancePatchCardConstants.PATCH_CARD_CURRENT_MONTH_ONLY_KEY));
    }

    /** 全局补卡时限天数 (缺行/非整数/负值回落默认 7, 保守口径不挡补卡) */
    private int globalPatchCardDays() {
        String raw = OaTexts.trim(configRefMapper.valueByKey(AttendancePatchCardConstants.PATCH_CARD_DAYS_KEY));
        if (!OaTexts.hasText(raw)) {
            return AttendancePatchCardConstants.PATCH_CARD_DAYS_DEFAULT;
        }
        try {
            int days = Integer.parseInt(raw);
            return days < 0 ? AttendancePatchCardConstants.PATCH_CARD_DAYS_DEFAULT : days;
        } catch (NumberFormatException e) {
            // swallow-ok: 脏值回落默认 7 (保守口径, 配置脏值不挡补卡发起)
            return AttendancePatchCardConstants.PATCH_CARD_DAYS_DEFAULT;
        }
    }

    /** 员工所在考勤组 (未挂组/组已删 = null, 与日结同判) */
    private AttendanceGroupEntity groupOf(Long sysUserId) {
        if (sysUserId == null) {
            return null;
        }
        AttendanceGroupMemberEntity member = queryService.memberOfSysUser(sysUserId);
        return member == null ? null : queryService.findGroupOrNull(member.getGroupId());
    }
}
