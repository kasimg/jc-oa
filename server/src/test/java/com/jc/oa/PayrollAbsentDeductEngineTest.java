package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.service.PayrollCalcContextService.CalcContext;
import com.jc.oa.hros.payroll.service.PayrollCalcContextService.ItemConfigRow;
import com.jc.oa.hros.payroll.service.PayrollCalcContextService.ShouldDaysRow;
import com.jc.oa.hros.payroll.service.engine.PayrollAbsentDeductEngine;
import com.jc.oa.hros.payroll.service.engine.PayrollEngineCatalog;
import com.jc.oa.hros.payroll.service.engine.PayrollItemEngine;
import com.jc.oa.hros.payroll.service.engine.PayrollLateEarlyEngine;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport.Column;
import com.jc.oa.hros.payroll.service.support.PayrollItemCalcConfig;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 旷工扣除引擎单测 (V284 扣款补项 D3; 纯 JVM 走注册表): 缺勤天数 (封账月月报 absent_days) × 日工资,
 * 与全勤奖清零并存 (两列各算各的); 无月报行 / 未绑日工资基数 / 日工资 0 → 记 0 + 警告。
 * 夹具基数 4400 / 全月应出勤 22 → 日工资 200。
 */
class PayrollAbsentDeductEngineTest extends PayrollEngineFixtureSupport {

    private static final long ABSENT_ITEM = 14L;
    private static final BigDecimal FIXED_SUM = new BigDecimal("4400");
    private static final BigDecimal FULL_AMOUNT = new BigDecimal("300");
    private static final int FULL_DAYS = 22;

    private final PayrollEngineCatalog catalog = new PayrollEngineCatalog(List.of(
            new PayrollAbsentDeductEngine(), new PayrollLateEarlyEngine()));

    @Test
    @DisplayName("缺勤 3 天 × 日工资 200 (4400÷22) = 600; 同上下文全勤奖仍全扣 300 (两列并存)")
    void absentDeductCoexistsWithFullAttendanceCut() {
        CalcContext ctx = context(att(FULL_DAYS, 0, 0, 3, "0", "0", 0),
                List.of(new ShouldDaysRow(EMP, FULL_DAYS, FULL_DAYS, FULL_DAYS)), absentConfigs(), 1L);
        Column absent = eval(PayrollItemValueKindEnum.ABSENT_DEDUCT, ABSENT_ITEM, ctx, FIXED_SUM);
        assertThat(absent.amount()).isEqualByComparingTo("600");
        assertThat(absent.basis()).contains("缺勤 3 天").contains("日工资 200.00");
        assertThat(absent.warning()).isNull();

        Column late = eval(PayrollItemValueKindEnum.LATE_EARLY, LATE, ctx, FIXED_SUM);
        assertThat(late.amount()).as("旷工同时全勤奖全扣").isEqualByComparingTo("300");
        assertThat(late.basis()).contains("全扣");
    }

    @Test
    @DisplayName("没有考勤月报 → 记 0 + 警告「没有已落档」")
    void noMonthlyRowWarns() {
        CalcContext ctx = new CalcContext(group(), List.of(), hires(),
                List.of(new ShouldDaysRow(EMP, FULL_DAYS, FULL_DAYS, FULL_DAYS)),
                absentConfigs(), List.of(), MONTH_HOURS, List.of(), null, List.of());
        Column out = eval(PayrollItemValueKindEnum.ABSENT_DEDUCT, ABSENT_ITEM, ctx, FIXED_SUM);
        assertThat(out.amount()).isEqualByComparingTo("0");
        assertThat(out.warning()).contains("没有已落档");
    }

    @Test
    @DisplayName("未绑日工资基数项 → 记 0 + 警告")
    void noDayWageBaseWarns() {
        CalcContext ctx = context(att(FULL_DAYS, 0, 0, 3, "0", "0", 0),
                List.of(new ShouldDaysRow(EMP, FULL_DAYS, FULL_DAYS, FULL_DAYS)), List.of(), 1L);
        Column out = eval(PayrollItemValueKindEnum.ABSENT_DEDUCT, ABSENT_ITEM, ctx, FIXED_SUM);
        assertThat(out.amount()).isEqualByComparingTo("0");
        assertThat(out.warning()).contains("没绑日工资基数项");
    }

    @Test
    @DisplayName("日工资 0 (基数 0) → 记 0 + 警告")
    void zeroDayWageWarns() {
        CalcContext ctx = context(att(FULL_DAYS, 0, 0, 3, "0", "0", 0),
                List.of(new ShouldDaysRow(EMP, FULL_DAYS, FULL_DAYS, FULL_DAYS)), absentConfigs(), 1L);
        Column out = eval(PayrollItemValueKindEnum.ABSENT_DEDUCT, ABSENT_ITEM, ctx, BigDecimal.ZERO);
        assertThat(out.amount()).isEqualByComparingTo("0");
        assertThat(out.warning()).contains("日工资基数或全月应出勤天数是 0");
    }

    /** 旷工扣除绑日工资基数 (BASE) / 全勤扣款绑全勤奖 (FULL) */
    private static List<ItemConfigRow> absentConfigs() {
        return List.of(new ItemConfigRow(ABSENT_ITEM,
                        new PayrollItemCalcConfig(List.of(BASE), null)),
                new ItemConfigRow(LATE, new PayrollItemCalcConfig(List.of(), FULL)));
    }

    private Column eval(PayrollItemValueKindEnum kind, long itemId, CalcContext ctx, BigDecimal baseAmount) {
        Column target = column(itemId, kind);
        List<Column> columns = new ArrayList<>();
        columns.add(Column.of(BASE, "基本工资", PayrollItemValueKindEnum.FIXED_VALUE.code(), baseAmount));
        columns.add(Column.of(FULL, "全勤奖", PayrollItemValueKindEnum.FIXED_VALUE.code(), FULL_AMOUNT));
        columns.add(target);
        return catalog.evaluate(kind, new PayrollItemEngine.Input(target, columns, EMP, 2026, 10,
                BigDecimal.ZERO, null, ctx));
    }
}