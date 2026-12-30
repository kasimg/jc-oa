package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.entity.AttendanceLeaveTypeEntity;
import com.jc.oa.hros.attendance.mapper.AttendanceLeaveTypeMapper;
import java.math.BigDecimal;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 假期余额规则闸 (V146/V201; 红线 I-24 多行规则外置 Validator, AdjustWriteService 一行委托):
 * ① 额度假种闸 (has_balance 且启用, ATT-1064); ② 天制扣减不透支 (ATT-1071, allowOverdraw 口径由调用方给);
 * ③ 调休分钟不透支 (ATT-1083); ④ 调整量须为正 (ATT-1070); ⑤ 清零须有余额 (ATT-1070 文案「已为零」)。
 */
@Component
@RequiredArgsConstructor
public class AttendanceBalanceValidator {

    private final AttendanceLeaveTypeMapper leaveTypeMapper;

    /** 额度假种闸 (查无/停用/非额度 → ATT-1064) */
    public void requireBalanceTracked(Integer leaveType) {
        AttendanceLeaveTypeEntity type = leaveTypeRow(leaveType);
        if (type == null || !Boolean.TRUE.equals(type.getHasBalance()) || !Boolean.TRUE.equals(type.getEnabled())) {
            throw AttendanceErrorCode.LEAVE_TYPE_NOT_FOUND.of(leaveType);
        }
    }

    /** 假种是否额度假种 (软查: 查无/停用/非额度 = false) */
    public boolean isBalanceTracked(Integer leaveType) {
        AttendanceLeaveTypeEntity type = leaveTypeRow(leaveType);
        return type != null && Boolean.TRUE.equals(type.getHasBalance()) && Boolean.TRUE.equals(type.getEnabled());
    }

    /** 天制扣减闸: 不许透支时余额 < 扣减量 → ATT-1071 */
    public void requireDaysEnough(BigDecimal remaining, BigDecimal amount, boolean allowOverdraw) {
        if (!allowOverdraw && remaining.compareTo(amount) < 0) {
            throw AttendanceErrorCode.BALANCE_INSUFFICIENT.of(remaining);
        }
    }

    /** 调休分钟扣减闸 (B3/C8 不透支): 余额 < 申请分钟 → ATT-1083 */
    public void requireMinutesEnough(int remaining, int minutes) {
        if (remaining < minutes) {
            throw AttendanceErrorCode.BALANCE_MINUTES_INSUFFICIENT.of(remaining);
        }
    }

    /** 调整量须为正 (ATT-1070) */
    public BigDecimal requirePositive(BigDecimal days) {
        if (days == null || days.signum() <= 0) {
            throw AttendanceErrorCode.BALANCE_ADJUST_INVALID.of(days);
        }
        return days;
    }

    /** 清零须有余额 (已为零 → ATT-1070 文案) */
    public void requireNotZero(boolean zero) {
        if (zero) {
            throw AttendanceErrorCode.BALANCE_ADJUST_INVALID.of(AttendanceConstants.TEXT_BALANCE_ALREADY_ZERO);
        }
    }

    /** 设值须有变化 (目标与现余额一致 → ATT-1070 文案, 配给刀②) */
    public void requireSetDiff(boolean noDiff) {
        if (noDiff) {
            throw AttendanceErrorCode.BALANCE_ADJUST_INVALID.of(AttendanceConstants.TEXT_BALANCE_SET_NO_DIFF);
        }
    }

    private AttendanceLeaveTypeEntity leaveTypeRow(Integer leaveType) {
        return leaveTypeMapper.selectOne(Wrappers.<AttendanceLeaveTypeEntity>lambdaQuery()
                .eq(AttendanceLeaveTypeEntity::getCode, leaveType)
                .last(OaConstants.SQL_LIMIT_ONE));
    }
}
