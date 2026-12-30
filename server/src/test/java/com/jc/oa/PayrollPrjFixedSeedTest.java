package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.hros.payroll.entity.PayrollItemEntity;
import com.jc.oa.hros.payroll.mapper.PayrollTaskRefMapper.TaskDailyQtyRow;
import com.jc.oa.hros.payroll.mapper.PayrollTaskRefMapper.TaskMemberRow;
import com.jc.oa.hros.payroll.service.PayrollPrjFixedSeedService;
import com.jc.oa.hros.payroll.service.PayrollPrjFixedSeedService.BringOut;
import com.jc.oa.hros.payroll.service.PayrollPrjFixedSeedService.PrjFixedFacts;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport.Breakdown;
import com.jc.oa.hros.payroll.service.support.PayrollItemCalcConfig;
import com.jc.oa.hros.payroll.service.support.PayrollItemCalcConfig.UnitFixed;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 固定绩效带出单测 (D 刀 V234, 计划 §6.3; 纯 JVM): {@link PayrollPrjFixedSeedService#bringOuts}
 * 是纯函数 (事实包入参), 走调用方方式断言带出金额/依据/明细与口径三拍板 ——
 * 覆盖式不叠加 (多任务只一份) / 定薪优先 / 不在册记 0 不警告 / 在册窗口边界 (join ≤ 月末 ∧ quit 空或 ≥ 月初)。
 */
class PayrollPrjFixedSeedTest {

    private static final long EMP = 7L;
    private static final long ITEM = 91L;
    private static final long PRJ = 42L;
    private static final long TASK_A = 71L;
    private static final long TASK_B = 72L;
    private static final YearMonth YM = YearMonth.of(2026, 10);

    private final PayrollPrjFixedSeedService service = new PayrollPrjFixedSeedService(null);

    private static PayrollItemEntity prjFixedItem() {
        PayrollItemEntity item = new PayrollItemEntity();
        item.setId(ITEM);
        item.setValueKind(1);
        item.setCalcConfig(new PayrollItemCalcConfig(List.of(), null, null, null, null, PRJ, "project-e2e",
                List.of(), List.of(new UnitFixed("方", new BigDecimal("3000")),
                        new UnitFixed("吨", new BigDecimal("2800")))).write());
        return item;
    }

    private static TaskMemberRow member(long taskId, String unit, String join, String quit) {
        return new TaskMemberRow(taskId, EMP, PRJ, unit, LocalDate.parse(join),
                quit == null ? null : LocalDate.parse(quit), "A项目·常州基地", "A项目", "常州基地");
    }

    private static TaskDailyQtyRow daily(long taskId, String qty) {
        return new TaskDailyQtyRow(taskId, EMP, new BigDecimal(qty));
    }

    @Test
    @DisplayName("覆盖式带出不叠加 (§6.3): 一人两任务两单位 → 单位取当月日报量最大的主任务, 只带出一份 + 注明主做方量")
    void coveredNotStacked() {
        PrjFixedFacts facts = new PrjFixedFacts(
                List.of(member(TASK_A, "方", "2026-10-01", null), member(TASK_B, "吨", "2026-10-01", null)),
                List.of(daily(TASK_A, "10"), daily(TASK_A, "8"), daily(TASK_B, "5")));
        BringOut bring = service.bringOuts(EMP, List.of(prjFixedItem()), facts, YM, Map.of()).of(ITEM);
        assertThat(bring.amount()).isEqualByComparingTo("3000");
        assertThat(bring.basis()).contains("按项目带出").contains("方 3000").contains("当月主做方量");
        assertThat(bring.breakdown()).hasSize(1);
        Breakdown row = bring.breakdown().get(0);
        assertThat(row.refType()).isEqualTo("task");
        assertThat(row.refId()).isEqualTo(TASK_A);
        assertThat(row.dim()).isEqualTo("方");
        assertThat(row.fixedAmount()).isEqualByComparingTo("3000");
        assertThat(row.amount()).isEqualByComparingTo("3000");
    }

    @Test
    @DisplayName("定薪优先: 该列已有档案定薪值 = 带出是兜底, 金额取定薪且无依据/明细 (§6.3)")
    void archivedWins() {
        PrjFixedFacts facts = new PrjFixedFacts(List.of(member(TASK_A, "方", "2026-10-01", null)), List.of());
        BringOut bring = service.bringOuts(EMP, List.of(prjFixedItem()), facts, YM,
                Map.of(ITEM, new BigDecimal("3200"))).of(ITEM);
        assertThat(bring.amount()).isEqualByComparingTo("3200");
        assertThat(bring.basis()).isNull();
        assertThat(bring.breakdown()).isNull();
    }

    @Test
    @DisplayName("带不出 (当月不在册) 列记 0 不警告 (无依据无明细; 不是异常)")
    void notInServiceZero() {
        PrjFixedFacts facts = new PrjFixedFacts(
                List.of(member(TASK_A, "方", "2026-11-01", null)), List.of(daily(TASK_A, "99")));
        BringOut bring = service.bringOuts(EMP, List.of(prjFixedItem()), facts, YM, Map.of()).of(ITEM);
        assertThat(bring.amount()).isEqualByComparingTo("0");
        assertThat(bring.basis()).isNull();
        assertThat(bring.breakdown()).isNull();
    }

    @Test
    @DisplayName("单位没配固定值 → 记 0 (写侧单位清单与任务单位同源, 漂移兜底)")
    void unitNotConfiguredZero() {
        PayrollItemEntity item = prjFixedItem();
        item.setCalcConfig(new PayrollItemCalcConfig(List.of(), null, null, null, null, PRJ, "project-e2e",
                List.of(), List.of(new UnitFixed("方", new BigDecimal("3000")))).write());
        PrjFixedFacts facts = new PrjFixedFacts(List.of(member(TASK_B, "吨", "2026-10-01", null)), List.of());
        assertThat(service.bringOuts(EMP, List.of(item), facts, YM, Map.of()).of(ITEM).amount())
                .isEqualByComparingTo("0");
    }

    @Test
    @DisplayName("在册判定边界 (§6.2): join ≤ 月末 ∧ quit 空或 ≥ 月初 —— 月末入职/月初退出都算当月成员")
    void inServiceWindowBoundary() {
        // join = 月末 10-31 在册; join = 月末次日 11-01 不在册; quit = 月初 10-01 在册; quit = 9-30 不在册
        List<String> inCases = List.of("2026-10-31", "2026-10-01");
        for (String join : inCases) {
            assertThat(broughtAmount(member(TASK_A, "方", join, null))).isEqualByComparingTo("3000");
        }
        assertThat(broughtAmount(member(TASK_A, "方", "2026-11-01", null))).isEqualByComparingTo("0");
        assertThat(broughtAmount(member(TASK_A, "方", "2026-01-01", "2026-10-01"))).isEqualByComparingTo("3000");
        assertThat(broughtAmount(member(TASK_A, "方", "2026-01-01", "2026-09-30"))).isEqualByComparingTo("0");
        // 区间跨整月 (join 早 + quit 晚) 在册; 平量取任务 id 小者 (同单位多任务不叠加, ref 只一份)
        assertThat(broughtAmount(member(TASK_A, "方", "2025-01-01", "2026-11-30"))).isEqualByComparingTo("3000");
    }

    private BigDecimal broughtAmount(TaskMemberRow member) {
        PrjFixedFacts facts = new PrjFixedFacts(List.of(member), List.of());
        return service.bringOuts(EMP, List.of(prjFixedItem()), facts, YM, Map.of()).of(ITEM).amount();
    }
}
