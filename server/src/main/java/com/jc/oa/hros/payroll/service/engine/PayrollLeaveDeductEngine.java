package com.jc.oa.hros.payroll.service.engine;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.PayrollEngineConstants;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.mapper.PayrollAttendanceRefMapper.AttCalcRow;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport.Column;
import com.jc.oa.hros.payroll.service.support.PayrollV7CalcSupport;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * 请假日折扣引擎基类 (v7 D4 事假 / D5 病假共用式): 折天 (已落档月报派生列) × D3 日工资 × 比例。
 * D3 日工资 = 项目配置绑定的基数项列值合计 ÷ 全月应出勤天数 (C 刀口径修订: 分母由在职截断的月报
 * should_days 改考勤域日历窗口的全月应出勤 —— 月中入职者与整月员工同价, 整月员工数值不变) ——
 * 按绑定的项目 id 取固定值列, 不按列名; 无绑定 / 日工资 0 → 记 0 + 警告 (共识 11)。
 * 子类只给折天、比例与依据词面。
 */
public abstract class PayrollLeaveDeductEngine implements PayrollItemEngine {

    /** 本类型折天 (月报派生列) */
    protected abstract BigDecimal leaveDays(AttCalcRow att);

    /** 本类型比例 (事假 1 / 病假 = 企业设置病假比例) */
    protected abstract BigDecimal percent(Input input);

    /** 本类型依据 (折天 / 日工资 / 比例 / 基数 / 全月应出勤) */
    protected abstract String basis(BigDecimal days, BigDecimal dayWage, BigDecimal percent,
            BigDecimal baseSum, int fullShouldDays);

    @Override
    public Result compute(Input input) {
        AttCalcRow att = input.context().sealedAttOf(input.employeeId());
        if (att == null) {
            return Result.missing(PayrollEngineConstants.WARN_NO_ATT);
        }
        List<Long> baseIds = input.context().configOf(input.column().itemId()).dayWageBaseItemIds();
        if (baseIds.isEmpty()) {
            return Result.missing(PayrollEngineConstants.WARN_NO_DAY_WAGE_BASE);
        }
        BigDecimal baseSum = sumFixedColumns(input.columns(), baseIds);
        int fullShouldDays = input.context().fullShouldDaysOf(input.employeeId());
        BigDecimal dayWage = PayrollV7CalcSupport.dailyWage(baseSum, fullShouldDays);
        if (dayWage.signum() <= 0) {
            return Result.missing(PayrollEngineConstants.WARN_DAY_WAGE_ZERO);
        }
        BigDecimal days = OaTexts.nvl(leaveDays(att));
        BigDecimal rate = percent(input);
        return Result.of(dayWage.multiply(rate).multiply(days),
                basis(days, dayWage.setScale(PayrollConstants.MONEY_SCALE, RoundingMode.HALF_UP), rate,
                        baseSum, fullShouldDays));
    }

    /** 固定值列按绑定 id 合计 (查无列折 0; 只认固定值列, 引擎列不作基数, 保阶段 1 引擎互不依赖) */
    static BigDecimal sumFixedColumns(List<Column> columns, List<Long> itemIds) {
        BigDecimal out = BigDecimal.ZERO;
        for (Column c : columns) {
            if (c.valueKind() == PayrollItemValueKindEnum.FIXED_VALUE.code() && itemIds.contains(c.itemId())) {
                out = out.add(OaTexts.nvl(c.amount()));
            }
        }
        return PayrollCalcSupport.money(out);
    }
}
