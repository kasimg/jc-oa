package com.jc.oa.hros.payroll.service.engine;

import com.jc.oa.hros.payroll.PayrollEngineConstants;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.service.engine.PayrollItemEngine.Input;
import com.jc.oa.hros.payroll.service.engine.PayrollItemEngine.Result;
import com.jc.oa.hros.payroll.service.support.PayrollV7CalcSupport;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.springframework.stereotype.Component;

/**
 * 工龄工资引擎 (计算类型 4, v7 D1): 入职年限 (至计薪月向下取整) × 工龄系数 (V228 企业设置, 默认 50)。
 * 不吃考勤 (无月报照算); 缺入职日期记 0 + 警告 (共识 11)。
 * V150 两开关 (seniority/work_years) 不再消费: 模板挂了工龄工资项 = 要算 (计划 §四-3 划界)。
 */
@Component
public class PayrollSeniorityEngine implements PayrollItemEngine {

    @Override
    public PayrollItemValueKindEnum kind() {
        return PayrollItemValueKindEnum.SENIORITY;
    }

    @Override
    public Result compute(Input input) {
        LocalDate hireDate = input.context().hireDateOf(input.employeeId());
        if (hireDate == null) {
            return Result.missing(PayrollEngineConstants.WARN_NO_HIRE_DATE);
        }
        BigDecimal perYear = input.context().configOf(input.column().itemId()).seniorityPerYearOrDefault();
        int years = PayrollV7CalcSupport.seniorityYears(hireDate, input.statYear(), input.statMonth());
        return Result.of(perYear.multiply(BigDecimal.valueOf(years)),
                String.format(PayrollEngineConstants.BASIS_SENIORITY, hireDate, years, perYear.toPlainString()));
    }
}
