package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.hros.payroll.PayrollEngineConstants;
import com.jc.oa.hros.payroll.entity.PayrollGroupEntity;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.service.PayrollCalcContextService.CalcContext;
import com.jc.oa.hros.payroll.service.PayrollCalcContextService.ItemConfigRow;
import com.jc.oa.hros.payroll.service.engine.PayrollEngineCatalog;
import com.jc.oa.hros.payroll.service.engine.PayrollItemEngine;
import com.jc.oa.hros.payroll.service.engine.PayrollStatSumEngine;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport.Column;
import com.jc.oa.hros.payroll.service.support.PayrollItemCalcConfig;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 统计(合计)引擎单测 (kind 13, 薪资统计列刀 V268; 纯 JVM 不起 Spring/库)。
 * 走注册表 {@link PayrollEngineCatalog#evaluate}, 断言金额/依据/警告:
 * 金额 = Σ 源项目列值 (空值折 0, 缺列跳过 + 警告), 纯展示列不改计算类型。
 */
class PayrollStatSumEngineTest {

    private static final long EMP = 7L;
    private static final long BASIC = 30;
    private static final long ALLOWANCE = 31;
    private static final long TOTAL = 40;

    private final PayrollEngineCatalog catalog = new PayrollEngineCatalog(List.of(new PayrollStatSumEngine()));

    @Test
    @DisplayName("源 [基本工资 3000, 岗位补贴 500] → 3500.00, 依据含两者名")
    void sumTwoSources() {
        Column c = eval(List.of(BASIC, ALLOWANCE), PayrollEngineConstants.STAT_OP_SUM,
                List.of(Column.of(BASIC, "基本工资", PayrollItemValueKindEnum.FIXED_VALUE.code(),
                                new BigDecimal("3000")),
                        Column.of(ALLOWANCE, "岗位补贴", PayrollItemValueKindEnum.FIXED_VALUE.code(),
                                new BigDecimal("500"))));
        assertThat(c.amount()).isEqualByComparingTo("3500.00");
        assertThat(c.basis()).contains("基本工资").contains("岗位补贴");
        assertThat(c.warning()).isNull();
    }

    @Test
    @DisplayName("源值 null 按 0: [3000, null] → 3000.00")
    void nullSourceAsZero() {
        Column c = eval(List.of(BASIC, ALLOWANCE), PayrollEngineConstants.STAT_OP_SUM,
                List.of(Column.of(BASIC, "基本工资", PayrollItemValueKindEnum.FIXED_VALUE.code(),
                                new BigDecimal("3000")),
                        Column.of(ALLOWANCE, "岗位补贴", PayrollItemValueKindEnum.FIXED_VALUE.code(), null)));
        assertThat(c.amount()).isEqualByComparingTo("3000.00");
        assertThat(c.warning()).isNull();
    }

    @Test
    @DisplayName("源为空列表: 记 0 + 警告")
    void noSource() {
        Column c = eval(List.of(), PayrollEngineConstants.STAT_OP_SUM, List.of());
        assertThat(c.amount()).isEqualByComparingTo("0");
        assertThat(c.warning()).isNotNull();
    }

    @Test
    @DisplayName("源列不在本单: 记 0 + 警告")
    void sourceColumnMissing() {
        Column c = eval(List.of(BASIC, ALLOWANCE), PayrollEngineConstants.STAT_OP_SUM,
                List.of(Column.of(BASIC, "基本工资", PayrollItemValueKindEnum.FIXED_VALUE.code(),
                        new BigDecimal("3000"))));
        assertThat(c.amount()).isEqualByComparingTo("3000.00");
        assertThat(c.warning()).isEqualTo(PayrollEngineConstants.WARN_STAT_SOURCE_MISSING);
    }

    @Test
    @DisplayName("全部源列都不在本单: 记 0 + 警告")
    void allSourceColumnsMissing() {
        Column c = eval(List.of(ALLOWANCE), PayrollEngineConstants.STAT_OP_SUM,
                List.of(Column.of(BASIC, "基本工资", PayrollItemValueKindEnum.FIXED_VALUE.code(),
                        new BigDecimal("3000"))));
        assertThat(c.amount()).isEqualByComparingTo("0");
        assertThat(c.warning()).isEqualTo(PayrollEngineConstants.WARN_STAT_SOURCE_MISSING);
    }

    @Test
    @DisplayName("statOp 显式 SUM: 同缺省结果")
    void explicitSumOp() {
        Column c = eval(List.of(BASIC, ALLOWANCE), PayrollEngineConstants.STAT_OP_SUM,
                List.of(Column.of(BASIC, "基本工资", PayrollItemValueKindEnum.FIXED_VALUE.code(),
                                new BigDecimal("3000")),
                        Column.of(ALLOWANCE, "岗位补贴", PayrollItemValueKindEnum.FIXED_VALUE.code(),
                                new BigDecimal("500"))));
        assertThat(c.amount()).isEqualByComparingTo("3500.00");
        assertThat(c.basis()).contains("基本工资").contains("岗位补贴");
    }

    @Test
    @DisplayName("求值只改金额/依据, 不动计算类型快照")
    void keepsValueKind() {
        Column c = eval(List.of(BASIC), PayrollEngineConstants.STAT_OP_SUM,
                List.of(Column.of(BASIC, "基本工资", PayrollItemValueKindEnum.FIXED_VALUE.code(),
                        new BigDecimal("3000"))));
        assertThat(c.valueKind()).isEqualTo(PayrollItemValueKindEnum.STAT.code());
    }

    /** 求值 (target = 统计列, 源列显式入参) */
    private Column eval(List<Long> sourceIds, String op, List<Column> sources) {
        Column target = Column.of(TOTAL, "合计", PayrollItemValueKindEnum.STAT.code(), BigDecimal.ZERO);
        List<Column> columns = new ArrayList<>(sources);
        columns.add(target);
        return catalog.evaluate(PayrollItemValueKindEnum.STAT,
                new PayrollItemEngine.Input(target, columns, EMP, 2026, 10, BigDecimal.ZERO, null,
                        context(sourceIds, op)));
    }

    private static CalcContext context(List<Long> sourceIds, String op) {
        PayrollGroupEntity group = new PayrollGroupEntity();
        return new CalcContext(group, List.of(), List.of(), List.of(),
                List.of(new ItemConfigRow(TOTAL, config(sourceIds, op))), List.of(),
                new BigDecimal("174.00"), List.of(), null, List.of());
    }

    /** 统计列配置 (源项目 + 统计方式; 其余段空) */
    private static PayrollItemCalcConfig config(List<Long> sourceIds, String op) {
        return new PayrollItemCalcConfig(List.of(), null, null, null, null, null, null, List.of(), List.of(),
                null, null, List.of(), null, sourceIds, op);
    }
}
