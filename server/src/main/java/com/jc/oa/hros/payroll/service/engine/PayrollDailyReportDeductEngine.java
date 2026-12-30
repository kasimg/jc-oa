package com.jc.oa.hros.payroll.service.engine;

import com.jc.oa.hros.payroll.PayrollEngineConstants;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport.DailySettleRow;
import java.math.BigDecimal;
import java.time.YearMonth;
import org.springframework.stereotype.Component;

/**
 * 日报扣款引擎 (计算类型 16, V287 D24/D25): 金额 = 该员工当月已确认日报结算合计
 * (迟交/漏交阶梯 + 人事微调, 次数已折 max(0, 系统 + 调整))。
 * 早于起算月记 0 不警告 (D14: 不追算); 起算月及以后没进结算 (未挂考勤组) 记 0 + 警告 (D13)。
 * 结算未确认由算薪闸 SAL-1128 先拒, 引擎只读已确认行。
 */
@Component
public class PayrollDailyReportDeductEngine implements PayrollItemEngine {

    @Override
    public PayrollItemValueKindEnum kind() {
        return PayrollItemValueKindEnum.DAILY_REPORT_DEDUCT;
    }

    @Override
    public Result compute(Input input) {
        YearMonth ym = YearMonth.of(input.statYear(), input.statMonth());
        YearMonth start = input.context().dailySettleStart();
        if (start != null && ym.isBefore(start)) {
            return Result.of(BigDecimal.ZERO, null);
        }
        DailySettleRow settle = input.context().dailySettleOf(input.employeeId());
        if (settle == null) {
            return Result.missing(PayrollEngineConstants.WARN_DAILY_SETTLE_ABSENT);
        }
        return Result.of(settle.totalAmount(), String.format(PayrollEngineConstants.BASIS_DAILY_SETTLE,
                ym.getYear(), ym.getMonthValue(), settle.lateTimes(), settle.missTimes()));
    }
}