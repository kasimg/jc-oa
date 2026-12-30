package com.jc.oa.hros.payroll.service.engine;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.payroll.PayrollEngineConstants;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.service.engine.PayrollItemEngine.Input;
import com.jc.oa.hros.payroll.service.engine.PayrollItemEngine.Result;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport;
import com.jc.oa.hros.payroll.service.support.PayrollItemCalcConfig;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 统计(合计)引擎 (kind 13, V268): 行级统计列 = Σ 配置指定的源项目在本单快照里的列值;
 * 纯展示列, 四布尔恒 false 不参与任何合计口径; statOp 现只 SUM, 单点 switch 不建策略类族。
 */
@Component
public class PayrollStatSumEngine implements PayrollItemEngine {

    @Override
    public PayrollItemValueKindEnum kind() {
        return PayrollItemValueKindEnum.STAT;
    }

    @Override
    public Result compute(Input input) {
        PayrollItemCalcConfig config = input.context().configOf(input.column().itemId());
        if (config.statSourceItemIds().isEmpty()) {
            return Result.missing(PayrollEngineConstants.WARN_STAT_NO_SOURCE);
        }
        String op = config.statOp() == null ? PayrollEngineConstants.STAT_OP_SUM : config.statOp();
        // statOp 单点分派: 校验闸只放 SUM, 第二算子 (如均价) 在此扩新 case; 兜底同 SUM
        switch (op) {
            case PayrollEngineConstants.STAT_OP_SUM:
            default:
                return sum(input, config.statSourceItemIds());
        }
    }

    /** 求和 (源列不在本单 = 跳过 + 记缺失; 空值折 0; 依据逐源「名称 金额」以 + 连) */
    private static Result sum(Input input, List<Long> sourceIds) {
        BigDecimal total = BigDecimal.ZERO;
        List<String> parts = new ArrayList<>();
        boolean missing = false;
        for (Long sourceId : sourceIds) {
            PayrollCalcSupport.Column column = columnOf(input, sourceId);
            if (column == null) {
                missing = true;
                continue;
            }
            BigDecimal amount = column.amount() == null ? BigDecimal.ZERO : column.amount();
            total = total.add(amount);
            parts.add(String.format(PayrollEngineConstants.BASIS_STAT_PART, OaTexts.text(column.itemName()),
                    amount.toPlainString()));
        }
        String basis = String.format(PayrollEngineConstants.BASIS_STAT,
                String.join(PayrollEngineConstants.STAT_PART_JOIN, parts));
        return missing ? new Result(total, basis, PayrollEngineConstants.WARN_STAT_SOURCE_MISSING, null)
                : Result.of(total, basis);
    }

    /** 源项目列 (列不在本单模板 = null → 记缺失; 同 PayrollRateBaseEngine.baseOf 查法) */
    private static PayrollCalcSupport.Column columnOf(Input input, long itemId) {
        for (PayrollCalcSupport.Column column : input.columns()) {
            if (column.itemId() == itemId) {
                return column;
            }
        }
        return null;
    }
}
