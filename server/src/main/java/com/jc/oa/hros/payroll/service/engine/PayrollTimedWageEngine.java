package com.jc.oa.hros.payroll.service.engine;

import com.jc.oa.hros.payroll.PayrollEngineConstants;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.service.engine.PayrollItemEngine.Input;
import com.jc.oa.hros.payroll.service.engine.PayrollItemEngine.Result;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport;
import java.math.BigDecimal;
import org.springframework.stereotype.Component;

/**
 * 计时工资引擎 (计算类型 12, 1c 刀 V250 原 hros_sal_time_plan 收编):
 * 金额 = 时薪 × 月计薪工时。时薪 = 配置绑定的固定值项目列值 (逐人住薪资档案, 空折 0);
 * 月计薪工时 = 组 custom_days × 日工时 8 (上下文 monthHours, 未配组天数缺省 21.75 × 8)。
 * 组间差异不再另建方案 —— 各组挂各自项目。
 */
@Component
public class PayrollTimedWageEngine implements PayrollItemEngine {

    @Override
    public PayrollItemValueKindEnum kind() {
        return PayrollItemValueKindEnum.TIMED_WAGE;
    }

    @Override
    public Result compute(Input input) {
        Long baseItemId = input.context().configOf(input.column().itemId()).hourWageBaseItemId();
        if (baseItemId == null) {
            return Result.missing(PayrollEngineConstants.WARN_TIMED_NO_BASE);
        }
        BigDecimal hourly = baseOf(input, baseItemId);
        if (hourly == null) {
            return Result.missing(PayrollEngineConstants.WARN_TIMED_BASE_MISSING);
        }
        BigDecimal hours = input.context().monthHours();
        return Result.of(hourly.multiply(hours),
                String.format(PayrollEngineConstants.BASIS_TIMED_WAGE,
                        hourly.toPlainString(), hours.toPlainString()));
    }

    /** 时薪项列值 (列不在本单模板 = null → 缺数据; 列在但空值折 0 = 未定薪) */
    private static BigDecimal baseOf(Input input, long baseItemId) {
        for (PayrollCalcSupport.Column column : input.columns()) {
            if (column.itemId() == baseItemId) {
                return column.amount() == null ? BigDecimal.ZERO : column.amount();
            }
        }
        return null;
    }
}
