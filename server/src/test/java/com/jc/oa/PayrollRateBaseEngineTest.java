package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.hros.payroll.entity.PayrollGroupEntity;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.service.PayrollCalcContextService.CalcContext;
import com.jc.oa.hros.payroll.service.PayrollCalcContextService.ItemConfigRow;
import com.jc.oa.hros.payroll.service.engine.PayrollEngineCatalog;
import com.jc.oa.hros.payroll.service.engine.PayrollItemEngine;
import com.jc.oa.hros.payroll.service.engine.PayrollRateBaseEngine;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport.Column;
import com.jc.oa.hros.payroll.service.support.PayrollItemCalcConfig;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 比例×基数引擎单测 (kind 11, 1a 刀 V248 五险并入薪资项目; 纯 JVM 不起 Spring/库)。
 * 走注册表 {@link PayrollEngineCatalog#evaluate}, 断言金额/依据/警告:
 * 金额 = 基数项目列值 × 比例, 组覆写优先于默认, 空基数 = 未参保记 0。
 */
class PayrollRateBaseEngineTest {

    private static final long EMP = 7L;
    private static final long SI_BASE = 20;
    private static final long PENSION = 21;
    private static final long GROUP_ID = 1L;

    private final PayrollEngineCatalog catalog = new PayrollEngineCatalog(List.of(new PayrollRateBaseEngine()));

    @Test
    @DisplayName("5025 × 8% = 402, 依据写基数×比例")
    void personalRate() {
        Column c = eval(config("0.08", List.of()), new BigDecimal("5025"));
        assertThat(c.amount()).isEqualByComparingTo("402.00");
        assertThat(c.basis()).contains("5025").contains("0.08");
    }

    @Test
    @DisplayName("按组覆写: 本组 9% 覆盖默认 8% → 452.25")
    void groupOverride() {
        Column c = eval(config("0.08",
                List.of(new PayrollItemCalcConfig.GroupRate(GROUP_ID, new BigDecimal("0.09")))),
                new BigDecimal("5025"));
        assertThat(c.amount()).isEqualByComparingTo("452.25");
    }

    @Test
    @DisplayName("空基数 = 未参保: 记 0, 依据写未参保")
    void noEnroll() {
        Column c = eval(config("0.08", List.of()), BigDecimal.ZERO);
        assertThat(c.amount()).isEqualByComparingTo("0");
        assertThat(c.basis()).contains("未参保");
    }

    @Test
    @DisplayName("没绑基数项: 记 0 + 警告")
    void noBinding() {
        PayrollItemCalcConfig noBase = new PayrollItemCalcConfig(List.of(), null, null, null, null,
                null, null, List.of(), List.of(), null, new BigDecimal("0.08"), List.of(), null, null, null);
        Column c = eval(noBase);
        assertThat(c.amount()).isEqualByComparingTo("0");
        assertThat(c.warning()).isNotNull();
    }

    @Test
    @DisplayName("没填比例: 记 0 + 警告")
    void noRate() {
        PayrollItemCalcConfig noRate = new PayrollItemCalcConfig(List.of(), null, null, null, null,
                null, null, List.of(), List.of(), SI_BASE, null, List.of(), null, null, null);
        Column c = eval(noRate);
        assertThat(c.amount()).isEqualByComparingTo("0");
        assertThat(c.warning()).isNotNull();
    }

    /** 求值 (基数列 = 社保基数, 值显式入参) */
    private Column eval(PayrollItemCalcConfig config) {
        return eval(config, new BigDecimal("5025"));
    }

    private Column eval(PayrollItemCalcConfig config, BigDecimal baseAmount) {
        Column base = Column.of(SI_BASE, "社保基数", 1, baseAmount);
        Column target = Column.of(PENSION, "养老", PayrollItemValueKindEnum.RATE_BASE.code(), BigDecimal.ZERO);
        List<Column> columns = new ArrayList<>();
        columns.add(base);
        columns.add(target);
        return catalog.evaluate(PayrollItemValueKindEnum.RATE_BASE,
                new PayrollItemEngine.Input(target, columns, EMP, 2026, 10, BigDecimal.ZERO, null,
                        context(config)));
    }

    private static CalcContext context(PayrollItemCalcConfig config) {
        PayrollGroupEntity group = new PayrollGroupEntity();
        group.setId(GROUP_ID);
        return new CalcContext(group, List.of(), List.of(), List.of(),
                List.of(new ItemConfigRow(PENSION, config)), List.of(), new BigDecimal("174.00"), List.of(),
                null, List.of());
    }

    /** 配置 (基数项固定绑 SI_BASE; 基数金额由 eval 的 baseAmount 入参) */
    private static PayrollItemCalcConfig config(String rate, List<PayrollItemCalcConfig.GroupRate> overrides) {
        return new PayrollItemCalcConfig(List.of(), null, null, null, null, null, null, List.of(), List.of(),
                SI_BASE, new BigDecimal(rate), overrides, null, null, null);
    }
}
