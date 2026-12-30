package com.jc.oa.hros.payroll.service.engine;

import com.jc.oa.hros.payroll.PayrollEngineConstants;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.mapper.PayrollAttendanceRefMapper.AttCalcRow;
import com.jc.oa.hros.payroll.service.engine.PayrollItemEngine.Input;
import java.math.BigDecimal;
import org.springframework.stereotype.Component;

/** 病假扣除引擎 (计算类型 6, v7 D5): 病假折天 × D3 日工资 × 病假比例 (V228 企业设置, 默认 40%)。 */
@Component
public class PayrollSickLeaveEngine extends PayrollLeaveDeductEngine {

    @Override
    public PayrollItemValueKindEnum kind() {
        return PayrollItemValueKindEnum.SICK_LEAVE;
    }

    @Override
    protected BigDecimal leaveDays(AttCalcRow att) {
        return att.sickLeaveDays();
    }

    @Override
    protected BigDecimal percent(Input input) {
        return input.context().configOf(input.column().itemId()).sickPercentOrDefault();
    }

    @Override
    protected String basis(BigDecimal days, BigDecimal dayWage, BigDecimal percent,
            BigDecimal baseSum, int shouldDays) {
        return String.format(PayrollEngineConstants.BASIS_SICK_LEAVE, days.toPlainString(),
                dayWage.toPlainString(), percent.toPlainString(), baseSum.toPlainString(), shouldDays);
    }
}
