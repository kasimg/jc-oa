package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.hros.payroll.entity.PayrollGroupEntity;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.mapper.PayrollTaskRefMapper.TaskOverQtyRow;
import com.jc.oa.hros.payroll.service.PayrollCalcContextService.CalcContext;
import com.jc.oa.hros.payroll.service.PayrollCalcContextService.ItemConfigRow;
import com.jc.oa.hros.payroll.service.engine.PayrollEngineCatalog;
import com.jc.oa.hros.payroll.service.engine.PayrollItemEngine;
import com.jc.oa.hros.payroll.service.engine.PayrollOverQtyEngine;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport.Breakdown;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport.Column;
import com.jc.oa.hros.payroll.service.support.PayrollItemCalcConfig;
import com.jc.oa.hros.payroll.service.support.PayrollItemCalcConfig.UnitPrice;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 超量绩效引擎单测 (D 刀 V234, 计划 §7.1; 纯 JVM): 独立成文保 PayrollItemEngineTest 300 行线。
 * 按调用方方式走注册表 evaluate —— 多单位/多任务求和、跨项目不串、缺单价警告、无量结警告 (§6.4 兜底)。
 */
class PayrollOverQtyEngineTest {

    private static final long EMP = 7L;
    private static final long OVER = 12;
    private static final long PRJ = 42L, TASK_FANG = 71L, TASK_DUN = 72L;

    private final PayrollEngineCatalog catalog = new PayrollEngineCatalog(List.of(new PayrollOverQtyEngine()));

    @Test
    @DisplayName("kind 9 超量绩效 (§7.1): 多任务多单位求和 40方×12 + 2吨×80 = 640; 依据逐任务一行; breakdown 逐任务一行")
    void overQtyMultiUnitSum() {
        CalcContext ctx = overContext(List.of(
                new TaskOverQtyRow(EMP, TASK_FANG, PRJ, "方", new BigDecimal("40"), "A项目·常州基地", "A项目", "常州基地"),
                new TaskOverQtyRow(EMP, TASK_DUN, PRJ, "吨", new BigDecimal("2"), null, "A项目", "天津基地")));
        Column out = eval(OVER, ctx);
        assertThat(out.amount()).isEqualByComparingTo("640");
        assertThat(out.basis()).contains("A项目·常州基地 方：超量40方 × 12元 = 480元")
                .contains("A项目·天津基地 吨：超量2吨 × 80元 = 160元");
        assertThat(out.warning()).isNull();
        assertThat(out.breakdown()).hasSize(2);
        Breakdown first = out.breakdown().get(0);
        assertThat(first.refType()).isEqualTo("task");
        assertThat(first.refId()).isEqualTo(TASK_FANG);
        assertThat(first.dim()).isEqualTo("方");
        assertThat(first.overQty()).isEqualByComparingTo("40");
        assertThat(first.price()).isEqualByComparingTo("12");
        assertThat(first.overAmount()).isEqualByComparingTo("480");
        assertThat(first.amount()).isEqualByComparingTo("480");
        assertThat(out.breakdown().get(1).refName()).isEqualTo("A项目·天津基地");
    }

    @Test
    @DisplayName("kind 9 引擎级兜底 (§6.4): 无量结行记 0 + 警告「未量结/当月无量」; 他项目量结行不串项目")
    void overQtyNoRows() {
        Column none = eval(OVER, overContext(List.of()));
        assertThat(none.amount()).isEqualByComparingTo("0");
        assertThat(none.warning()).contains("未量结/当月无量");
        // 绑定项目 42 的行不在本列绑定项目 43 的射程
        CalcContext other = overContext(List.of(
                new TaskOverQtyRow(EMP, TASK_FANG, 43L, "方", new BigDecimal("40"), "B项目", "B项目", null)));
        Column cross = eval(OVER, other);
        assertThat(cross.amount()).isEqualByComparingTo("0");
        assertThat(cross.warning()).contains("未量结/当月无量");
    }

    @Test
    @DisplayName("kind 9 单价缺配: 该单位行跳过计 0 + 警告; 有价行照算并带警告")
    void overQtyUnitNoPrice() {
        CalcContext ctx = overContext(List.of(
                new TaskOverQtyRow(EMP, TASK_FANG, PRJ, "米", new BigDecimal("40"), "A项目·常州基地", "A项目", "常州基地")));
        Column only = eval(OVER, ctx);
        assertThat(only.amount()).isEqualByComparingTo("0");
        assertThat(only.warning()).contains("米").contains("没配单价");
        CalcContext mixed = overContext(List.of(
                new TaskOverQtyRow(EMP, TASK_FANG, PRJ, "方", new BigDecimal("40"), "A项目·常州基地", "A项目", "常州基地"),
                new TaskOverQtyRow(EMP, TASK_DUN, PRJ, "米", new BigDecimal("9"), "A项目·天津基地", "A项目", "天津基地")));
        Column partial = eval(OVER, mixed);
        assertThat(partial.amount()).isEqualByComparingTo("480");
        assertThat(partial.warning()).contains("米").contains("没配单价");
        assertThat(partial.basis()).contains("超量40方 × 12元 = 480元");
    }

    // ------------------------------------------------------------ 夹具

    /** kind 9 上下文 (绑定项目 42, 单价 方 12 / 吨 80; 量结事实行按用例给) */
    private static CalcContext overContext(List<TaskOverQtyRow> rows) {
        PayrollItemCalcConfig over = new PayrollItemCalcConfig(List.of(), null, null, null, null,
                PRJ, "project-e2e", List.of(new UnitPrice("方", new BigDecimal("12")),
                        new UnitPrice("吨", new BigDecimal("80"))), List.of());
        return new CalcContext(group(), List.of(), List.of(), List.of(),
                List.of(new ItemConfigRow(OVER, over)), rows, new BigDecimal("174.00"), List.of(), null, List.of());
    }

    private Column eval(long itemId, CalcContext ctx) {
        return catalog.evaluate(PayrollItemValueKindEnum.OVER_QTY,
                new PayrollItemEngine.Input(Column.of(itemId, "超量绩效", PayrollItemValueKindEnum.OVER_QTY.code(),
                        BigDecimal.ZERO), List.of(), EMP, 2026, 10, BigDecimal.ZERO, null, ctx));
    }

    private static PayrollGroupEntity group() {
        PayrollGroupEntity g = new PayrollGroupEntity();
        g.setId(1L);
        return g;
    }
}
