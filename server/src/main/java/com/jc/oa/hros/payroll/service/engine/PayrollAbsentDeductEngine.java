package com.jc.oa.hros.payroll.service.engine;

import com.jc.oa.hros.payroll.PayrollEngineConstants;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.mapper.PayrollAttendanceRefMapper.AttCalcRow;
import com.jc.oa.hros.payroll.service.engine.PayrollItemEngine.Input;
import java.math.BigDecimal;
import org.springframework.stereotype.Component;

/**
 * 旷工扣除引擎 (计算类型 14, V284 扣款补项, 方案 D3): 缺勤天数 (已落档月报 absent_days, 整数) × D3 日工资,
 * 共用式见基类 (比例恒 1); 缺勤只认已落档月报 —— 未落档由算薪前的落档闸整批拒, 引擎内缺失处理同事假扣除
 * (未绑基数 / 日工资 0 → 记 0 + 警告)。与日报及迟到早退扣款 (kind 7) 并存: 旷工同时清全勤奖,
 * 两项各算各的 (全勤清零不抵旷工扣款)。
 */
@Component
public class PayrollAbsentDeductEngine extends PayrollLeaveDeductEngine {

    @Override
    public PayrollItemValueKindEnum kind() {
        return PayrollItemValueKindEnum.ABSENT_DEDUCT;
    }

    @Override
    protected BigDecimal leaveDays(AttCalcRow att) {
        return BigDecimal.valueOf(att.absentDays());
    }

    @Override
    protected BigDecimal percent(Input input) {
        return BigDecimal.ONE;
    }

    @Override
    protected String basis(BigDecimal days, BigDecimal dayWage, BigDecimal percent,
            BigDecimal baseSum, int shouldDays) {
        return String.format(PayrollEngineConstants.BASIS_ABSENT_DEDUCT, days.toPlainString(),
                dayWage.toPlainString(), baseSum.toPlainString(), shouldDays);
    }
}