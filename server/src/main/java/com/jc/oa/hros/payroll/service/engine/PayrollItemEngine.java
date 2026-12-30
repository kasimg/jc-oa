package com.jc.oa.hros.payroll.service.engine;

import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.service.PayrollCalcContextService.CalcContext;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport.Column;
import java.math.BigDecimal;
import java.util.List;

/**
 * 薪酬项目计算引擎 SPI (2026-11-09 组件化刀): 一个计算类型 (PayrollItemValueKindEnum) 一个实现,
 * {@link PayrollEngineCatalog} 构造期收成注册表; 计算主流程只按快照列 valueKind 分派、只认能力表,
 * 不含任何具体算法 (共识 3「主流程与计算逻辑解耦」)。
 * 引擎只管算法: 手填位已随类型 7 收口退役 (V287), Catalog 不再做手填相加;
 * 引擎只读入参与上下文 (个税引擎例外读本年此前单与级距表, 只读不写)。
 * 新增一种计算类型 = 能力表加码 + 新增一个实现类, 漏登记被 PayrollEngineRegistryGuardTest 红。
 */
public interface PayrollItemEngine {

    /** 本引擎承接的计算类型 (能力表码位) */
    PayrollItemValueKindEnum kind();

    /** 算本列 (金额 = 引擎部分, 不含手填; 缺数据记 0 + warning, 不抛异常) */
    Result compute(Input input);

    /**
     * 引擎入参: 本列 + 本单全部快照列 (阶段 1 引擎只读固定值列, 互不依赖) + 本单身份 +
     * 当月应发固定值合计 (旧口径日工资折算基数) + 应税合计 (仅阶段 2 引擎有值, 阶段 1 为 null) + 批上下文。
     */
    record Input(Column column, List<Column> columns, long employeeId, int statYear, int statMonth,
            BigDecimal addTotal, BigDecimal taxable, CalcContext context) {
    }

    /** 引擎出参: 金额 (未规整, Catalog 统一分位) + 计算依据 + 缺数据警告 (可空) + 结构化依据明细 (可空, D 刀 §2.8) */
    record Result(BigDecimal amount, String basis, String warning, List<PayrollCalcSupport.Breakdown> breakdown) {

        /** 正常结论 (无明细) */
        public static Result of(BigDecimal amount, String basis) {
            return new Result(amount, basis, null, null);
        }

        /** 正常结论带结构化明细 (kind 9 超量绩效; 明细随 Catalog 统一写进列快照) */
        public static Result of(BigDecimal amount, String basis, List<PayrollCalcSupport.Breakdown> breakdown) {
            return new Result(amount, basis, null, breakdown);
        }

        /** 缺数据记 0 (进结果警告清单) */
        public static Result missing(String warning) {
            return new Result(BigDecimal.ZERO, null, warning, null);
        }
    }
}
