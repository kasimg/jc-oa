package com.jc.oa.hros.payroll.service.engine;

import com.jc.oa.hros.payroll.PayrollEngineConstants;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.mapper.PayrollAttendanceRefMapper.AttCalcRow;
import com.jc.oa.hros.payroll.service.engine.PayrollItemEngine.Input;
import java.math.BigDecimal;
import org.springframework.stereotype.Component;

/** 事假扣除引擎 (计算类型 5, v7 D4): 事假折天 × D3 日工资 (比例 1), 共用式见基类。 */
@Component
public class PayrollPersonalLeaveEngine extends PayrollLeaveDeductEngine {

    @Override
    public PayrollItemValueKindEnum kind() {
        return PayrollItemValueKindEnum.PERSONAL_LEAVE;
    }

    @Override
    protected BigDecimal leaveDays(AttCalcRow att) {
        return att.personalLeaveDays();
    }

    @Override
    protected BigDecimal percent(Input input) {
        return BigDecimal.ONE;
    }

    @Override
    protected String basis(BigDecimal days, BigDecimal dayWage, BigDecimal percent,
            BigDecimal baseSum, int shouldDays) {
        return String.format(PayrollEngineConstants.BASIS_PERSONAL_LEAVE, days.toPlainString(),
                dayWage.toPlainString(), baseSum.toPlainString(), shouldDays);
    }
}
