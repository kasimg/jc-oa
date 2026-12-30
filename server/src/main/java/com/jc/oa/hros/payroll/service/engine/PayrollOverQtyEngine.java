package com.jc.oa.hros.payroll.service.engine;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.payroll.PayrollEngineConstants;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.mapper.PayrollTaskRefMapper.TaskOverQtyRow;
import com.jc.oa.hros.payroll.service.engine.PayrollItemEngine.Input;
import com.jc.oa.hros.payroll.service.engine.PayrollItemEngine.Result;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport.Breakdown;
import com.jc.oa.hros.payroll.service.support.PayrollItemCalcConfig;
import com.jc.oa.hros.payroll.service.support.PayrollItemCalcConfig.UnitPrice;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 超量绩效引擎 (计算类型 9, D 刀计划 §7.1, 乙类事实引擎): 金额 = Σ(各单位超量值 × 单位单价),
 * 多单位/多任务求和 —— 事实 = 任务域量结投影 (人×任务×单位×超量值, 点结冻结, 经 CalcContext 装载),
 * 单价 = 本项目 calc_config.unitPrices (R4 参数随项目走)。breakdown 逐任务一行 (依据留痕, 计划 §2.8),
 * 依据文本 = 「任务 方：超量40方 × 12元 = 480元」逐行「；」连。缺数据记 0 + 警告不抛 (R2):
 * 无量结行 = 「未量结/当月无量」; 单位没配单价该行跳过并警告 (配置与计价组合漂移的兜底口)。
 * 定稿闸 (SAL-1120) 在批前整批拒未点结, 引擎层本警告是闸后人无当月量的兜底 (§6.4)。
 */
@Component
public class PayrollOverQtyEngine implements PayrollItemEngine {

    @Override
    public PayrollItemValueKindEnum kind() {
        return PayrollItemValueKindEnum.OVER_QTY;
    }

    @Override
    public Result compute(Input input) {
        PayrollItemCalcConfig config = input.context().configOf(input.column().itemId());
        if (config.projectId() == null) {
            return Result.missing(PayrollEngineConstants.WARN_NO_PRJ_BOUND);
        }
        List<TaskOverQtyRow> rows = input.context().taskOverQtyOf(input.employeeId()).stream()
                .filter(r -> r.projectId() == config.projectId())
                .toList();
        if (rows.isEmpty()) {
            return Result.missing(PayrollEngineConstants.WARN_NO_OVER_QTY);
        }
        List<Breakdown> entries = new ArrayList<>();
        List<String> basisLines = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (TaskOverQtyRow row : rows) {
            UnitPrice priced = priceOf(config, row.unit());
            if (priced == null) {
                warnings.add(String.format(PayrollEngineConstants.WARN_UNIT_NO_PRICE, OaTexts.text(row.unit())));
                continue;
            }
            BigDecimal overQty = PayrollCalcSupport.money(OaTexts.nvl(row.overQty()));
            BigDecimal line = PayrollCalcSupport.money(overQty.multiply(priced.price()));
            String refName = PayrollCalcSupport.taskRefName(row.title(), row.projectName(), row.baseName());
            entries.add(Breakdown.over(row.taskId(), refName, OaTexts.text(row.unit()), overQty,
                    priced.price(), line));
            basisLines.add(String.format(PayrollEngineConstants.BASIS_OVER_QTY_LINE, refName,
                    OaTexts.text(row.unit()), plain(overQty), OaTexts.text(row.unit()),
                    plain(priced.price()), plain(line)));
            total = total.add(line);
        }
        if (entries.isEmpty()) {
            return Result.missing(String.join(PayrollEngineConstants.LIST_SEGMENT_JOIN, warnings));
        }
        // 带明细 + 局部缺单价警告 (amount/basis/warning/breakdown 四件同出, 同包直造 record)
        return new Result(total, String.join(PayrollEngineConstants.LIST_SEGMENT_JOIN, basisLines),
                warnings.isEmpty() ? null : String.join(PayrollEngineConstants.LIST_SEGMENT_JOIN, warnings),
                entries);
    }

    /** 本单位单价 (config 单位清单内匹配; 查无 = null 由调用方跳行警告) */
    private static UnitPrice priceOf(PayrollItemCalcConfig config, String unit) {
        for (UnitPrice price : config.unitPrices()) {
            if (OaTexts.text(price.unit()).equals(OaTexts.text(unit))) {
                return price;
            }
        }
        return null;
    }

    /** 量/单价词面去尾零 (量 40.00 → 40, 单价 12.00 → 12, 对照设计走查词形) */
    private static String plain(BigDecimal value) {
        return PayrollCalcSupport.money(value).stripTrailingZeros().toPlainString();
    }
}
