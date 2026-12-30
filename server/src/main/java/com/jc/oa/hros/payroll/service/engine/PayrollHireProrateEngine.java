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
import org.springframework.stereotype.Component;

/**
 * 入职折算扣款引擎 (计算类型 10, C 刀计划 §7.4): 月中入职折算以扣减行表达 —— 基准固定列全额入单,
 * 扣款 = 固定应发列合计 × (全月应出勤 − 在职应出勤) ÷ 全月应出勤。纯日历口径零参数: 两个应出勤
 * 都由考勤域日历窗口出数 (全月 = 整月区间, 在职 = 入职日 ~ 月末; 薪酬不自算节假日), 不吃月报、
 * 不受落档闸约束。整月在职 (入职不晚于月初) 记 0 不算警告; 缺入职日期 / 缺日历 (未挂考勤组)
 * 记 0 + 警告 (共识 11)。金额按扣项正数出, 聚合时减
 * (与事假/病假等扣减引擎同口径, 主流程零改)。V283 老规则退役后所有组都算入职折算 (反算口径分支已删)。
 */
@Component
public class PayrollHireProrateEngine implements PayrollItemEngine {

    @Override
    public PayrollItemValueKindEnum kind() {
        return PayrollItemValueKindEnum.HIRE_PRORATE;
    }

    @Override
    public Result compute(Input input) {
        CalcContext context = input.context();
        LocalDate hireDate = context.hireDateOf(input.employeeId());
        if (hireDate == null) {
            return Result.missing(PayrollEngineConstants.WARN_NO_HIRE_DATE);
        }
        if (!hireDate.isAfter(LocalDate.of(input.statYear(), input.statMonth(), 1))) {
            return Result.of(BigDecimal.ZERO, PayrollEngineConstants.BASIS_HIRE_PRORATE_FULL_MONTH);
        }
        int fullDays = context.fullShouldDaysOf(input.employeeId());
        if (fullDays <= 0) {
            return Result.missing(PayrollEngineConstants.WARN_NO_FULL_SHOULD_DAYS);
        }
        int inServiceDays = context.inServiceShouldDaysOf(input.employeeId());
        // 未在职应出勤天数 (在职口径不小于全月的异常态折 0, 不倒贴)
        int offDays = Math.max(0, fullDays - inServiceDays);
        BigDecimal fixedTotal = PayrollCalcSupport.money(OaTexts.nvl(input.addTotal()));
        BigDecimal deduct = fixedTotal.multiply(BigDecimal.valueOf(offDays))
                .divide(BigDecimal.valueOf(fullDays), 6, RoundingMode.HALF_UP);
        return Result.of(deduct, String.format(PayrollEngineConstants.BASIS_HIRE_PRORATE, inServiceDays,
                fullDays, fixedTotal.toPlainString(), offDays, fullDays));
    }
}
