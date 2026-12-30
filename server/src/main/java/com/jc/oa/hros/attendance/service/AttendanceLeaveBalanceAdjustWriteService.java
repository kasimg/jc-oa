package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.attendance.AttendanceArchiveConstants;
import com.jc.oa.hros.attendance.AttendanceAutoGrantConstants;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.dto.AttendanceBalanceAdjustRequest;
import com.jc.oa.hros.attendance.dto.AttendanceBalanceBatchAdjustRequest;
import com.jc.oa.hros.attendance.entity.AttendanceLeaveBalanceEntity;
import com.jc.oa.hros.attendance.entity.AttendanceLeaveBalanceLogEntity;
import com.jc.oa.hros.attendance.enums.AttendanceLeaveTypeEnum;
import com.jc.oa.hros.attendance.mapper.AttendanceLeaveBalanceLogMapper;
import java.math.BigDecimal;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 假期余额变动服务 (V146): 手动调整 (发放/扣减/清零/设值) 与审批回写 (请假扣减/加班转入/
 * 销假回滚) 共用的动作语义层, 低层落账件拆 {@link AttendanceBalanceLedgerSupport},
 * 规则闸外置 {@link AttendanceBalanceValidator} (红线 I-24)。口径: append-only 流水 /
 * 授予行惰性建档 (ATT-1042) / 天制扣减不透支 ATT-1071 / 调休分钟账不透支 ATT-1083 /
 * 封账清零归刀②封账链; V349 起年假与普通天制假种同口径只扣 statYear 本年度桶 (取消跨年 FIFO,
 * 上年桶由到期清零任务在次年 1/1 清零); 配给刀② 手动动作加设值与原因必填+附件留痕。
 */
@Service
@RequiredArgsConstructor
public class AttendanceLeaveBalanceAdjustWriteService {

    private final AttendanceLeaveBalanceLogMapper logMapper;
    private final AttendanceLeaveBalanceQueryService balanceQueryService;
    private final AttendanceBalanceValidator validator;
    private final AttendanceBalanceLedgerSupport ledger;

    /** 手动调整入口 (管理端): 1发放/2扣减/3设为指定值/4清零; 原因必填在 DTO 闸 (配给刀②) */
    @Transactional
    public void adjust(AttendanceBalanceAdjustRequest req) {
        Long employeeId = AttendanceErrorCode.EMPLOYEE_NOT_FOUND.require(
                balanceQueryService.parseEmployeeIdOrNull(req.employeeId()));
        validator.requireBalanceTracked(req.leaveType());
        List<AttendanceBalanceAdjustRequest.BalanceAttachment> attachments = req.attachments();
        String remark = OaTexts.blankToNull(req.remark());
        switch (req.action() == null ? 0 : req.action()) {
            case AttendanceConstants.BALANCE_GRANT -> grant(employeeId, req);
            case AttendanceConstants.BALANCE_DEDUCT -> deduct(employeeId, req.leaveType(),
                    req.statYear(), req.days(), null, remark, false, attachments);
            case AttendanceConstants.BALANCE_CLEAR -> clear(employeeId, req.leaveType(),
                    req.statYear(), remark);
            case AttendanceConstants.BALANCE_ACTION_SET -> setValue(employeeId, req);
            default -> throw AttendanceErrorCode.BALANCE_ADJUST_INVALID.of(req.action());
        }
    }

    /** 批量手动调整 (多选员工共用动作/假种/年度/天数/原因; 同一事务, 任一员工失败整批回滚) */
    @Transactional
    public void adjustBatch(AttendanceBalanceBatchAdjustRequest req) {
        List<String> employeeIds = req.employeeIds() == null ? List.of()
                : req.employeeIds().stream().map(OaTexts::trim).filter(OaTexts::hasText)
                        .distinct().toList();
        for (String employeeId : employeeIds) {
            adjust(new AttendanceBalanceAdjustRequest(employeeId, req.leaveType(), req.statYear(),
                    req.action(), req.days(), req.remark(), req.attachments()));
        }
    }

    /** 发放 (手动): days 须为正; 调休假走分钟账 (days 恒 0, minutes = 天 × 班次全天 min) */
    private void grant(Long employeeId, AttendanceBalanceAdjustRequest req) {
        grantDays(employeeId, req.leaveType(), req.statYear(),
                validator.requirePositive(req.days()), OaTexts.blankToNull(req.remark()), req.attachments());
    }

    /** 年假自动配给发放 (Runner 专用): 正数天数 → 额度行建档 + 发放流水 (备注单源常量) */
    public void autoGrantAnnual(Long employeeId, int statYear, BigDecimal days) {
        validator.requireBalanceTracked(AttendanceLeaveTypeEnum.ANNUAL.code());
        grantDays(employeeId, AttendanceLeaveTypeEnum.ANNUAL.code(), statYear,
                validator.requirePositive(days), AttendanceAutoGrantConstants.REMARK_ANNUAL_AUTO_GRANT, null);
    }

    /** 设为指定值 (配给刀②): 目标−现余额折发放/扣减, 零差拒; 天制设本年度桶 */
    private void setValue(Long employeeId, AttendanceBalanceAdjustRequest req) {
        BigDecimal target = validator.requirePositive(req.days());
        var attachments = req.attachments();
        String remark = OaTexts.blankToNull(req.remark());
        if (isCompensatory(req.leaveType())) {
            int delta = ledger.minutesOfDays(employeeId, target) - remainingMinutes(employeeId, req.statYear());
            validator.requireSetDiff(delta == 0);
            if (delta > 0) {
                ledger.appendLog(employeeId, req.leaveType(), req.statYear(), AttendanceConstants.BALANCE_GRANT,
                        BigDecimal.ZERO, null, null, remark, delta, attachments);
                return;
            }
            deductMinutes(employeeId, req.statYear(), -delta, null, remark, attachments);
            return;
        }
        BigDecimal remaining = ledger.balanceAfter(employeeId, req.leaveType(), req.statYear());
        BigDecimal delta = target.subtract(remaining);
        validator.requireSetDiff(delta.signum() == 0);
        if (delta.signum() > 0) {
            grantDays(employeeId, req.leaveType(), req.statYear(), delta, remark, attachments);
            return;
        }
        validator.requireDaysEnough(remaining, delta.abs(), false);
        ledger.appendLog(employeeId, req.leaveType(), req.statYear(), AttendanceConstants.BALANCE_DEDUCT,
                delta, remaining.add(delta), null, remark, 0, attachments);
    }

    /** 发放落账: 额度行建档 + 流水 */
    private void grantDays(Long employeeId, Integer leaveType, Integer statYear, BigDecimal days,
            String remark, List<AttendanceBalanceAdjustRequest.BalanceAttachment> attachments) {
        ledger.ensureBalanceRow(employeeId, leaveType, statYear);
        if (isCompensatory(leaveType)) {
            ledger.appendLog(employeeId, leaveType, statYear, AttendanceConstants.BALANCE_GRANT,
                    BigDecimal.ZERO, null, null, remark, ledger.minutesOfDays(employeeId, days), attachments);
            return;
        }
        ledger.appendLog(employeeId, leaveType, statYear, AttendanceConstants.BALANCE_GRANT,
                days, ledger.balanceAfter(employeeId, leaveType, statYear), null, remark, 0, attachments);
    }

    /**
     * 扣减 (天制): days 折正 → 负向流水。allowOverdraw false = 不透支 (回写链拒即整单回滚, 手动闸
     * ATT-1071), true 仅保留显式超休。调休假转分钟账; 其余假种 (含年假) 只扣 statYear 桶。
     */
    public void deduct(Long employeeId, Integer leaveType, Integer statYear, BigDecimal days,
            Long sourceFormId, String remark, boolean allowOverdraw,
            List<AttendanceBalanceAdjustRequest.BalanceAttachment> attachments) {
        BigDecimal amount = validator.requirePositive(days);
        validator.requireBalanceTracked(leaveType);
        if (isCompensatory(leaveType)) {
            deductMinutes(employeeId, statYear, ledger.minutesOfDays(employeeId, amount),
                    sourceFormId, remark, attachments);
            return;
        }
        BigDecimal remaining = ledger.balanceAfter(employeeId, leaveType, statYear);
        validator.requireDaysEnough(remaining, amount, allowOverdraw);
        ledger.appendLog(employeeId, leaveType, statYear, AttendanceConstants.BALANCE_DEDUCT,
                amount.negate(), remaining.subtract(amount), sourceFormId, remark, 0, attachments);
    }

    /** 调休假扣减 (V201 分钟, C8 不透支): 余额 < 申请分钟拒 ATT-1083 (回写链拒 = 整单回滚审批) */
    public void deductMinutes(Long employeeId, Integer statYear, int minutes, Long sourceFormId,
            String remark, List<AttendanceBalanceAdjustRequest.BalanceAttachment> attachments) {
        int type = AttendanceLeaveTypeEnum.COMPENSATORY.code();
        validator.requireBalanceTracked(type);
        int remaining = remainingMinutes(employeeId, statYear);
        validator.requireMinutesEnough(remaining, minutes);
        ledger.appendLog(employeeId, type, statYear, AttendanceConstants.BALANCE_DEDUCT, BigDecimal.ZERO,
                null, sourceFormId, remark, -minutes, attachments);
    }

    /**
     * 加班转入 (V201 分钟, C2): 按单幂等 (同单已有转入流水 → false 跳过) → 正向 minutes 流水
     * (days 恒 0); minutes ≤ 0 不落账。返回是否新入账。
     */
    public boolean overtimeTransferMinutes(Long employeeId, Integer statYear, int minutes,
            Long sourceFormId) {
        if (minutes <= 0 || hasOvertimeCredit(sourceFormId)) {
            return false;
        }
        int type = AttendanceLeaveTypeEnum.COMPENSATORY.code();
        validator.requireBalanceTracked(type);
        ledger.appendLog(employeeId, type, statYear, AttendanceConstants.BALANCE_OVERTIME_IN, BigDecimal.ZERO,
                null, sourceFormId, AttendanceConstants.REMARK_OVERTIME_TRANSFER, minutes, null);
        return true;
    }

    /** 封账清零 (V201 C4): 调休余额剩余 min → 一笔 change_type=7 负向流水; 返回清零分钟 (≤0 不落账返 0) */
    public int clearMinutesForSeal(Long employeeId, Integer statYear) {
        int remaining = remainingMinutes(employeeId, statYear);
        if (remaining <= 0) {
            return 0;
        }
        ledger.appendLog(employeeId, AttendanceLeaveTypeEnum.COMPENSATORY.code(), statYear,
                AttendanceArchiveConstants.BALANCE_SEAL_CLEAR, BigDecimal.ZERO, null, null,
                AttendanceArchiveConstants.REMARK_SEAL_CLEAR, -remaining, null);
        return remaining;
    }

    /** 调休余额分钟 (最近一笔清零后的流水 Σminutes; 读面同源, 委托 ledger 单源) */
    @Transactional(readOnly = true)
    public int remainingMinutes(Long employeeId, Integer statYear) {
        return ledger.compensatoryMinutesOf(employeeId, statYear);
    }

    /** 该加班单是否已有转入流水 (入账幂等位) */
    @Transactional(readOnly = true)
    public boolean hasOvertimeCredit(Long sourceFormId) {
        return sourceFormId != null && logMapper.selectCount(
                Wrappers.<AttendanceLeaveBalanceLogEntity>lambdaQuery()
                        .eq(AttendanceLeaveBalanceLogEntity::getSourceFormId, sourceFormId)
                        .eq(AttendanceLeaveBalanceLogEntity::getChangeType,
                                AttendanceConstants.BALANCE_OVERTIME_IN)) > 0;
    }

    /**
     * 销假回滚: 按原单全部扣减流水逐笔回滚 (days/minutes 取反, change=销假回滚); 返回回滚笔数。
     * 原单扣减流水查无 = 非额度种或区间全非出勤日 → 0 笔, 只恢复考勤 (2026-11-01 F1 口径)。
     */
    public int cancelRollbackByOrigin(Long employeeId, Long originFormId) {
        List<AttendanceLeaveBalanceLogEntity> origins = logMapper.selectList(
                Wrappers.<AttendanceLeaveBalanceLogEntity>lambdaQuery()
                        .eq(AttendanceLeaveBalanceLogEntity::getEmployeeId, employeeId)
                        .eq(AttendanceLeaveBalanceLogEntity::getSourceFormId, originFormId)
                        .eq(AttendanceLeaveBalanceLogEntity::getChangeType, AttendanceConstants.BALANCE_DEDUCT)
                        .orderByAsc(AttendanceLeaveBalanceLogEntity::getId));
        for (AttendanceLeaveBalanceLogEntity origin : origins) {
            BigDecimal rollback = zeroIfNull(origin.getDays()).abs();
            BigDecimal remaining = ledger.balanceAfter(employeeId, origin.getLeaveType(), origin.getStatYear());
            ledger.appendLog(employeeId, origin.getLeaveType(), origin.getStatYear(),
                    AttendanceConstants.BALANCE_CANCEL_ROLLBACK, rollback, remaining.add(rollback),
                    originFormId, AttendanceConstants.REMARK_CANCEL_ROLLBACK,
                    Math.abs(origin.getMinutes() == null ? 0 : origin.getMinutes()), null);
        }
        return origins.size();
    }

    /** 假种是否额度假种 (监听器回写前置判定; 查无/停用/非额度 = false, 调用方跳过) */
    @Transactional(readOnly = true)
    public boolean isBalanceTracked(Integer leaveType) {
        return validator.isBalanceTracked(leaveType);
    }

    /** 清零 (手动): 调休假清分钟账 (change=清零, minutes=-剩余); 天制一笔清 (days=-剩余) + 额度行归零 */
    private void clear(Long employeeId, Integer leaveType, Integer statYear, String remark) {
        if (isCompensatory(leaveType)) {
            int remainingMinutes = remainingMinutes(employeeId, statYear);
            validator.requireNotZero(remainingMinutes == 0);
            ledger.appendLog(employeeId, leaveType, statYear, AttendanceConstants.BALANCE_CLEAR,
                    BigDecimal.ZERO, null, null, remark, -remainingMinutes, null);
            return;
        }
        BigDecimal remaining = ledger.balanceAfter(employeeId, leaveType, statYear);
        validator.requireNotZero(remaining.signum() == 0);
        AttendanceLeaveBalanceEntity balance = ledger.ensureBalanceRow(employeeId, leaveType, statYear);
        balance.setGrantedDaysNew(BigDecimal.ZERO);
        ledger.updateBalanceRow(balance);
        ledger.appendLog(employeeId, leaveType, statYear, AttendanceConstants.BALANCE_CLEAR,
                remaining.negate(), BigDecimal.ZERO, null, remark, 0, null);
    }

    /** 流水派生余额 (天) — 读面/导出共用委托 (入参形保持旧签名兼容) */
    public BigDecimal balanceAfter(Long employeeId, Integer leaveType, Integer statYear,
            BigDecimal excludeLogIdIgnored) {
        return ledger.balanceAfter(employeeId, leaveType, statYear);
    }

    private static boolean isCompensatory(Integer leaveType) {
        return Integer.valueOf(AttendanceLeaveTypeEnum.COMPENSATORY.code()).equals(leaveType);
    }

    private BigDecimal zeroIfNull(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
