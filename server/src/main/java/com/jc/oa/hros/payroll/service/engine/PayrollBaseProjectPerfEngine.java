package com.jc.oa.hros.payroll.service.engine;

import com.jc.oa.hros.payroll.PayrollZoneHolder;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.service.engine.PayrollItemEngine.Input;
import com.jc.oa.hros.payroll.service.engine.PayrollItemEngine.Result;
import com.jc.oa.hros.payroll.service.support.BasePayrollPerfCalcSupport;
import com.jc.oa.hros.payroll.service.support.BasePayrollPerfCalcSupport.EmpPerfResult;
import java.math.BigDecimal;
import org.springframework.stereotype.Component;

/**
 * 基地项目绩效引擎 (V463/V465 ticket 08):
 * 仅在 zone=2 基地薪酬下，按「基地 × 员工 × 执行计价明细 × 周期」合并已量结且 calc_perf=true 任务的原始产量计算绩效;
 * 缺规则或有产量未量结时仅相应部分按 0 计并记录原因警告，不阻断整组算薪。
 */
@Component
public class PayrollBaseProjectPerfEngine implements PayrollItemEngine {

    private static final String BASIS_NON_BASE = "非基地薪酬区（按 0 计）";

    @Override
    public PayrollItemValueKindEnum kind() {
        return PayrollItemValueKindEnum.BASE_PROJECT_PERF;
    }

    @Override
    public Result compute(Input input) {
        if (!PayrollZoneHolder.isBase() || input.context().basePerfFacts() == null) {
            return Result.of(BigDecimal.ZERO, BASIS_NON_BASE);
        }
        EmpPerfResult res = BasePayrollPerfCalcSupport.computeEmployee(
                input.employeeId(), input.context().basePerfFacts());
        return new Result(res.perfAmount(), res.basis(), res.warning(), res.breakdowns());
    }
}
