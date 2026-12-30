package com.jc.oa.hros.payroll.service.engine;

import com.jc.oa.hros.payroll.PayrollEngineConstants;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.mapper.PayrollAttendanceRefMapper.AttCalcRow;
import com.jc.oa.hros.payroll.service.engine.PayrollItemEngine.Input;
import com.jc.oa.hros.payroll.service.engine.PayrollItemEngine.Result;
import com.jc.oa.hros.payroll.service.support.PayrollV7CalcSupport;
import java.math.BigDecimal;
import org.springframework.stereotype.Component;

/**
 * 加班补助引擎 (计算类型 8, v7 D7): 封账折钱分钟 (已落档月报 overtime_pay_minutes) ÷ 60 ×
 * 加班时薪 (V228 企业设置, 默认 30)。无月报记 0 + 警告 (共识 11)。
 */
@Component
public class PayrollOvertimeEngine implements PayrollItemEngine {

    @Override
    public PayrollItemValueKindEnum kind() {
        return PayrollItemValueKindEnum.OVERTIME;
    }

    @Override
    public Result compute(Input input) {
        AttCalcRow att = input.context().sealedAttOf(input.employeeId());
        if (att == null) {
            return Result.missing(PayrollEngineConstants.WARN_NO_ATT);
        }
        BigDecimal hourly = input.context().configOf(input.column().itemId()).otHourlyWageOrDefault();
        return Result.of(PayrollV7CalcSupport.overtimePay(att.overtimePayMinutes(), hourly),
                String.format(PayrollEngineConstants.BASIS_OVERTIME, att.overtimePayMinutes(),
                        hourly.toPlainString()));
    }
}
