package com.jc.oa.hros.payroll.service.engine;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.payroll.PayrollEngineConstants;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.service.PayrollCalcContextService.CalcContext;
import com.jc.oa.hros.payroll.service.engine.PayrollItemEngine.Input;
import com.jc.oa.hros.payroll.service.engine.PayrollItemEngine.Result;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import org.springframework.stereotype.Component;

/**
 * 离职折算扣款引擎 (计算类型 15, V284 扣款补项; 方案 D4/D16):
 * 扣款 = 固定应发列合计 × (入职后到月末应出勤 − 实际在职应出勤) ÷ 全月应出勤, 与入职折算对称不重叠 ——
 * 入职折算只管入职前的应出勤, 本项只管最后工作日之后的应出勤, 同月入职又离职两项合计
 * = 固定应发 × (全月应出勤 − 实际在职应出勤) ÷ 全月应出勤。纯日历口径不吃月报、不受落档闸约束,
 * 零参数 (应出勤由考勤域日历窗口出数)。
 * 判定顺序 (命中即止, D16): 已确认离职单最后工作日不早于月末 → 0 不警告; 无已确认单但工作状态
 * 「待离职」(离职单未确认) → 0 + 警告; 无离职单 → 整月在职 0; 缺入职日期 / 入职日晚于最后工作日 /
 * 最后工作日早于月初(窗口为空) / 全月应出勤 0 → 0 + 警告。金额按扣项正数出, 聚合时减。
 */
@Component
public class PayrollLeaveProrateEngine implements PayrollItemEngine {

    @Override
    public PayrollItemValueKindEnum kind() {
        return PayrollItemValueKindEnum.LEAVE_PRORATE;
    }

    @Override
    public Result compute(Input input) {
        CalcContext context = input.context();
        long employeeId = input.employeeId();
        LocalDate leaveDate = context.leaveDateOf(employeeId);
        if (leaveDate == null) {
            if (context.leavePendingOf(employeeId)) {
                return Result.missing(PayrollEngineConstants.WARN_LEAVE_UNCONFIRMED);
            }
            return Result.of(BigDecimal.ZERO, PayrollEngineConstants.BASIS_LEAVE_PRORATE_FULL_MONTH);
        }
        YearMonth ym = YearMonth.of(input.statYear(), input.statMonth());
        LocalDate monthStart = ym.atDay(1);
        LocalDate monthEnd = ym.atEndOfMonth();
        if (!leaveDate.isBefore(monthEnd)) {
            return Result.of(BigDecimal.ZERO, PayrollEngineConstants.BASIS_LEAVE_PRORATE_AFTER_MONTH);
        }
        LocalDate hireDate = context.hireDateOf(employeeId);
        if (hireDate == null) {
            return Result.missing(PayrollEngineConstants.WARN_NO_HIRE_DATE);
        }
        if (hireDate.isAfter(leaveDate)) {
            return Result.missing(PayrollEngineConstants.WARN_HIRE_AFTER_LEAVE);
        }
        if (leaveDate.isBefore(monthStart)) {
            return Result.missing(PayrollEngineConstants.WARN_LEAVE_WINDOW_EMPTY);
        }
        int fullDays = context.fullShouldDaysOf(employeeId);
        if (fullDays <= 0) {
            return Result.missing(PayrollEngineConstants.WARN_NO_FULL_SHOULD_DAYS);
        }
        int inServiceDays = context.inServiceShouldDaysOf(employeeId);
        int actualDays = context.actualInServiceShouldDaysOf(employeeId);
        int offDays = Math.max(0, inServiceDays - actualDays);
        BigDecimal fixedTotal = PayrollCalcSupport.money(OaTexts.nvl(input.addTotal()));
        BigDecimal deduct = fixedTotal.multiply(BigDecimal.valueOf(offDays))
                .divide(BigDecimal.valueOf(fullDays), 6, RoundingMode.HALF_UP);
        return Result.of(deduct, String.format(PayrollEngineConstants.BASIS_LEAVE_PRORATE,
                actualDays, inServiceDays, fixedTotal.toPlainString(), offDays, fullDays));
    }
}