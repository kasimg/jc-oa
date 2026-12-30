package com.jc.oa.hros.payroll.service.engine;

import com.jc.oa.hros.payroll.PayrollEngineConstants;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.service.engine.PayrollItemEngine.Input;
import com.jc.oa.hros.payroll.service.engine.PayrollItemEngine.Result;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport;
import com.jc.oa.hros.payroll.service.support.PayrollItemCalcConfig;
import java.math.BigDecimal;
import org.springframework.stereotype.Component;

/**
 * 比例×基数引擎 (计算类型 11, 1a 刀 V248 五险并入薪资项目): 金额 = 基数 × 比例。
 * 基数 = 配置绑定的固定值基数项在本单快照里的列值 (逐人住薪资档案; 空/0 = 未参保 → 0);
 * 比例 = 项目默认值, 按组覆写命中则用组值 (组 = 总部/各基地)。
 * 个人扣缴项与单位成本项都是一个项目一条比例: 差异只在项目四布尔属性 (是否进工资条/计税/企业成本),
 * 本引擎不看方向, 只看「基数 × 比例」。
 */
@Component
public class PayrollRateBaseEngine implements PayrollItemEngine {

    @Override
    public PayrollItemValueKindEnum kind() {
        return PayrollItemValueKindEnum.RATE_BASE;
    }

    @Override
    public Result compute(Input input) {
        PayrollItemCalcConfig config = input.context().configOf(input.column().itemId());
        if (config.rateBaseItemId() == null) {
            return Result.missing(PayrollEngineConstants.WARN_RATE_NO_BASE);
        }
        BigDecimal base = baseOf(input, config.rateBaseItemId());
        if (base == null) {
            return Result.missing(PayrollEngineConstants.WARN_RATE_BASE_MISSING);
        }
        if (base.signum() <= 0) {
            return Result.of(BigDecimal.ZERO, PayrollEngineConstants.BASIS_RATE_NO_ENROLL);
        }
        BigDecimal rate = config.rateFor(input.context().groupId());
        if (rate == null) {
            return Result.missing(PayrollEngineConstants.WARN_RATE_NO_RATE);
        }
        return Result.of(base.multiply(rate),
                String.format(PayrollEngineConstants.BASIS_RATE, base.toPlainString(), rate.toPlainString()));
    }

    /** 基数项列值 (列不在本单模板 = null → 缺数据; 列在但空值折 0 = 未参保) */
    private static BigDecimal baseOf(Input input, long baseItemId) {
        for (PayrollCalcSupport.Column column : input.columns()) {
            if (column.itemId() == baseItemId) {
                return column.amount() == null ? BigDecimal.ZERO : column.amount();
            }
        }
        return null;
    }
}
