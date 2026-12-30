package com.jc.oa.hros.approval.service;

import com.jc.oa.hros.approval.ApprovalAttendanceRuleTexts;
import com.jc.oa.hros.approval.ApprovalErrorCode;
import com.jc.oa.hros.approval.consult.ApprovalLeaveBalanceQuery;
import com.jc.oa.hros.approval.consult.ApprovalLeaveDurationQuery;
import com.jc.oa.hros.approval.consult.ApprovalLeaveDurationQuery.LeaveSpan;
import com.jc.oa.hros.approval.entity.ApprovalFormEntity;
import com.jc.oa.hros.approval.mapper.ApprovalAttendanceRefMapper.LeaveTypeRuleRow;
import com.jc.oa.hros.approval.mapper.ApprovalFormMapper;
import com.jc.oa.hros.approval.util.ApprovalDurationUtils;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 额度假种不透支闸 (刀B B3 2026-11-06, 自 ApprovalAttendanceRuleValidator 拆出; 红线 I-24): 申请折算走
 * 考勤日历精算, 可用 = 流水余额 − 在途占用 (同假种审批中 status=1 单逐笔同口径折算, 不落预占流水;
 * status=2 已扣减不计, 3/4 驳回撤销即释放), 超出 APR-1105。年假按跨年窗口合并两桶
 * (本年 + 上年 FIFO, 回写扣减同口径)。两笔预检同刻通过的并发窗口由回写闸 ATT-1071/1083 兜底。
 */
@Component
@RequiredArgsConstructor
public class ApprovalLeaveBalanceValidator {

    /** 调休假码 / 年假码 (hros_leave_type.code, 值域单源 attendance 域, 本域只按数值消费) */
    private static final int LEAVE_COMPENSATORY = 6;
    private static final int LEAVE_ANNUAL = 5;

    private final ApprovalLeaveBalanceQuery leaveBalanceQuery;
    private final ApprovalFormMapper formMapper;
    private final ApprovalLeaveDurationQuery leaveDurationQuery;

    /** 发起口闸: 调休按分钟, 其余按天; span = 本单精算结果 (规则闸已算, 不重复查) */
    public void check(ApprovalFormEntity form, Long applicant, LeaveTypeRuleRow rule,
            BigDecimal extHours, LeaveSpan span) {
        int year = form.getStartDate().getYear();
        if (form.getLeaveType() == LEAVE_COMPENSATORY) {
            checkMinutes(form, applicant, rule, extHours, year);
            return;
        }
        BigDecimal remaining = leaveBalanceQuery.balanceDaysOf(applicant, form.getLeaveType(), year);
        BigDecimal left = remaining == null ? BigDecimal.ZERO : remaining;
        if (form.getLeaveType() == LEAVE_ANNUAL) {
            BigDecimal prev = leaveBalanceQuery.balanceDaysOf(applicant, LEAVE_ANNUAL, year - 1);
            left = left.add(prev == null ? BigDecimal.ZERO : prev);
        }
        left = left.subtract(inflightDays(form, applicant)).max(BigDecimal.ZERO);
        if (span.days().compareTo(left) > 0) {
            throw ApprovalErrorCode.LEAVE_BALANCE_INSUFFICIENT.of(rule.name(),
                    String.format(ApprovalAttendanceRuleTexts.TEXT_DAYS_TEMPLATE,
                            left.stripTrailingZeros().toPlainString()),
                    String.format(ApprovalAttendanceRuleTexts.TEXT_DAYS_TEMPLATE,
                            span.days().stripTrailingZeros().toPlainString()));
        }
    }

    private void checkMinutes(ApprovalFormEntity form, Long applicant, LeaveTypeRuleRow rule,
            BigDecimal extHours, int year) {
        long remaining = leaveBalanceQuery.compensatoryMinutesOf(applicant, year);
        int requested = leaveDurationQuery.formMinutesOf(applicant, form.getStartDate(),
                endDateOf(form), form.getStartSlot(), form.getEndSlot(), extHours);
        long available = remaining - inflightMinutes(form, applicant, year);
        if (requested > available) {
            throw ApprovalErrorCode.LEAVE_BALANCE_INSUFFICIENT.of(rule.name(),
                    String.format(ApprovalAttendanceRuleTexts.TEXT_MINUTES_TEMPLATE, Math.max(available, 0)),
                    String.format(ApprovalAttendanceRuleTexts.TEXT_MINUTES_TEMPLATE, requested));
        }
    }

    /** 在途占天: 同假种审批中单逐笔按统一精算口折天 (排除本单) */
    private BigDecimal inflightDays(ApprovalFormEntity form, Long applicant) {
        BigDecimal total = BigDecimal.ZERO;
        for (ApprovalFormMapper.InflightLeaveRow row : formMapper.inflightLeaveRowsOf(applicant,
                form.getLeaveType(), form.getId())) {
            total = total.add(leaveDurationQuery.spanOf(applicant, row.startDate(), row.endDate(),
                    row.startSlot(), row.endSlot()).days());
        }
        return total;
    }

    /** 在途占分钟 (调休): 审批中单逐笔 (单日 ext.hours×60 / 多日日历派生), 只计申请同年度账本 */
    private long inflightMinutes(ApprovalFormEntity form, Long applicant, int year) {
        long total = 0;
        for (ApprovalFormMapper.InflightLeaveRow row : formMapper.inflightLeaveRowsOf(applicant,
                LEAVE_COMPENSATORY, form.getId())) {
            if (row.startDate().getYear() == year) {
                total += leaveDurationQuery.formMinutesOf(applicant, row.startDate(),
                        row.endDate() == null ? row.startDate() : row.endDate(),
                        row.startSlot(), row.endSlot(), ApprovalDurationUtils.hoursFromExt(row.ext()));
            }
        }
        return total;
    }

    private static LocalDate endDateOf(ApprovalFormEntity form) {
        return form.getEndDate() == null ? form.getStartDate() : form.getEndDate();
    }
}
