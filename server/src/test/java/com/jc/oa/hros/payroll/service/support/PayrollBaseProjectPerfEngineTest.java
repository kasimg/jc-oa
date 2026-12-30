package com.jc.oa.hros.payroll.service.support;

import com.jc.oa.hros.payroll.dto.BasePayrollPerfSnapshotView.RuleSnapshot;
import com.jc.oa.hros.payroll.mapper.PayrollBasePerfRefMapper.ActiveSettleRow;
import com.jc.oa.hros.payroll.mapper.PayrollBasePerfRefMapper.OperatingPerfTaskRow;
import com.jc.oa.hros.payroll.mapper.PayrollBasePerfRefMapper.PricingDetailRow;
import com.jc.oa.hros.payroll.mapper.PayrollBasePerfRefMapper.SettleDailyRow;
import com.jc.oa.hros.payroll.mapper.PayrollBasePerfRefMapper.TaskDailyRow;
import com.jc.oa.hros.payroll.service.support.BasePayrollPerfCalcSupport.EmpPerfResult;
import com.jc.oa.hros.payroll.service.support.BasePayrollPerfFactsSupport;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 基地项目绩效分段公式、按日/按月高精度归集、多任务合并与零原因单元测试 (V465 ticket 08).
 */
class PayrollBaseProjectPerfEngineTest {

    private static final long BASE_ID = 1L;
    private static final long DETAIL_ID = 101L;
    private static final long DETAIL_2_ID = 102L;
    private static final long EMP_0 = 1000L;
    private static final long EMP_50 = 1001L;
    private static final long EMP_100 = 1002L;
    private static final long EMP_150 = 1003L;

    @Test
    void formulaStepBoundaries_andZeroBasePerf() {
        // t=100, b=20, x=0.50 -> 0/50/100/150 => 0/20/20/45
        assertThat(BasePayrollPerfCalcSupport.applyFormula(
                BigDecimal.ZERO, new BigDecimal("100"), new BigDecimal("20"), new BigDecimal("0.50")))
                .isEqualByComparingTo("0");
        assertThat(BasePayrollPerfCalcSupport.applyFormula(
                new BigDecimal("50"), new BigDecimal("100"), new BigDecimal("20"), new BigDecimal("0.50")))
                .isEqualByComparingTo("20");
        assertThat(BasePayrollPerfCalcSupport.applyFormula(
                new BigDecimal("100"), new BigDecimal("100"), new BigDecimal("20"), new BigDecimal("0.50")))
                .isEqualByComparingTo("20");
        assertThat(BasePayrollPerfCalcSupport.applyFormula(
                new BigDecimal("150"), new BigDecimal("100"), new BigDecimal("20"), new BigDecimal("0.50")))
                .isEqualByComparingTo("45");

        // b=0, n=150 => 25
        assertThat(BasePayrollPerfCalcSupport.applyFormula(
                new BigDecimal("150"), new BigDecimal("100"), BigDecimal.ZERO, new BigDecimal("0.50")))
                .isEqualByComparingTo("25");
        assertThat(BasePayrollPerfCalcSupport.applyFormula(
                new BigDecimal("50"), new BigDecimal("100"), BigDecimal.ZERO, new BigDecimal("0.50")))
                .isEqualByComparingTo("0");
    }

    @Test
    void dailyVsMonthly_twoDaysOfSixty_andFullPrecisionAccumulation() {
        RuleSnapshot dailyRule = new RuleSnapshot(1L, DETAIL_ID, "DAILY",
                new BigDecimal("100"), new BigDecimal("20"), new BigDecimal("0.50"), 1, "");
        RuleSnapshot monthlyRule = new RuleSnapshot(1L, DETAIL_ID, "MONTHLY",
                new BigDecimal("100"), new BigDecimal("20"), new BigDecimal("0.50"), 1, "");

        List<SettleDailyRow> dailies = List.of(
                new SettleDailyRow(10L, 1L, DETAIL_ID, EMP_50, "张三", LocalDate.of(2026, 11, 1), new BigDecimal("60")),
                new SettleDailyRow(10L, 1L, DETAIL_ID, EMP_50, "张三", LocalDate.of(2026, 11, 2), new BigDecimal("60")));

        EmpPerfResult dailyRes = BasePayrollPerfCalcSupport.computeEmployee(EMP_50, facts(dailyRule, dailies, List.of()));
        assertThat(dailyRes.perfAmount()).isEqualByComparingTo("40.00");

        EmpPerfResult monthlyRes = BasePayrollPerfCalcSupport.computeEmployee(EMP_50, facts(monthlyRule, dailies, List.of()));
        assertThat(monthlyRes.perfAmount()).isEqualByComparingTo("30.00");

        // 高精度按日全精度累加后再取分: t=10, b=0, x=0.005, 两天各 11 -> 0.005 + 0.005 = 0.01 (非两天各自进位成 0.02)
        RuleSnapshot highPrecRule = new RuleSnapshot(2L, DETAIL_ID, "DAILY",
                new BigDecimal("10"), BigDecimal.ZERO, new BigDecimal("0.005"), 1, "");
        List<SettleDailyRow> highPrecDailies = List.of(
                new SettleDailyRow(10L, 1L, DETAIL_ID, EMP_50, "张三", LocalDate.of(2026, 11, 1), new BigDecimal("11")),
                new SettleDailyRow(10L, 1L, DETAIL_ID, EMP_50, "张三", LocalDate.of(2026, 11, 2), new BigDecimal("11")));
        EmpPerfResult highPrecRes = BasePayrollPerfCalcSupport.computeEmployee(
                EMP_50, facts(highPrecRule, highPrecDailies, List.of()));
        assertThat(highPrecRes.perfAmount()).isEqualByComparingTo("0.01");
    }

    @Test
    void multiTaskAggregation_andUnsettledPartialZero() {
        RuleSnapshot rule = new RuleSnapshot(1L, DETAIL_ID, "DAILY",
                new BigDecimal("100"), new BigDecimal("20"), new BigDecimal("0.50"), 1, "");
        List<OperatingPerfTaskRow> tasks = List.of(
                new OperatingPerfTaskRow(1L, 10L, "P1", "项目甲", BASE_ID, DETAIL_ID, "任务一", 1, "语音", "条", "标注", true),
                new OperatingPerfTaskRow(2L, 10L, "P1", "项目甲", BASE_ID, DETAIL_ID, "任务二", 1, "语音", "条", "标注", true),
                new OperatingPerfTaskRow(3L, 10L, "P1", "项目甲", BASE_ID, DETAIL_ID, "任务三(未结)", 1, "语音", "条", "标注", true));
        Map<Long, OperatingPerfTaskRow> taskById = new LinkedHashMap<>();
        tasks.forEach(t -> taskById.put(t.id(), t));
        Map<Long, ActiveSettleRow> settles = Map.of(
                1L, new ActiveSettleRow(11L, 1L, "2026-11", 1, "ACTIVE", new BigDecimal("60"), "组长", LocalDateTime.now()),
                2L, new ActiveSettleRow(12L, 2L, "2026-11", 1, "ACTIVE", new BigDecimal("90"), "组长", LocalDateTime.now()));
        List<SettleDailyRow> settled = List.of(
                new SettleDailyRow(11L, 1L, DETAIL_ID, EMP_150, "李四", LocalDate.of(2026, 11, 3), new BigDecimal("60")),
                new SettleDailyRow(12L, 2L, DETAIL_ID, EMP_150, "李四", LocalDate.of(2026, 11, 3), new BigDecimal("90")));
        List<TaskDailyRow> raw = List.of(
                new TaskDailyRow(3L, DETAIL_ID, EMP_150, "李四", LocalDate.of(2026, 11, 3), new BigDecimal("40")),
                new TaskDailyRow(3L, DETAIL_ID, EMP_0, "零产量员工", LocalDate.of(2026, 11, 3), BigDecimal.ZERO));

        BasePayrollPerfFactsSupport facts = new BasePayrollPerfFactsSupport(
                Map.of(DETAIL_ID, rule),
                Map.of(DETAIL_ID, new PricingDetailRow(DETAIL_ID, 10L, "P1", "项目甲", "标注", "语音", "条", null, false, null),
                        DETAIL_2_ID, new PricingDetailRow(DETAIL_2_ID, 10L, "P1", "项目甲", "质检", "视频", "帧", null, false, null)),
                tasks, taskById, settles, settled, raw);

        // 已结 60+90=150 正常算得 45.00; 未结任务三按 0 计并记 TASK_UNSETTLED 警告
        EmpPerfResult res = BasePayrollPerfCalcSupport.computeEmployee(EMP_150, facts);
        assertThat(res.perfAmount()).isEqualByComparingTo("45.00");
        assertThat(res.zeroReasons()).hasSize(1);
        assertThat(res.zeroReasons().get(0).code()).isEqualTo(BasePayrollPerfCalcSupport.ZERO_TASK_UNSETTLED);

        // 未结但产量为 0 的员工不记 TASK_UNSETTLED 警告
        EmpPerfResult zeroRes = BasePayrollPerfCalcSupport.computeEmployee(EMP_0, facts);
        assertThat(zeroRes.perfAmount()).isEqualByComparingTo("0.00");
        assertThat(zeroRes.zeroReasons()).isEmpty();
    }

    private static BasePayrollPerfFactsSupport facts(RuleSnapshot rule, List<SettleDailyRow> settled, List<TaskDailyRow> raw) {
        OperatingPerfTaskRow t1 = new OperatingPerfTaskRow(1L, 10L, "P1", "项目甲", BASE_ID, DETAIL_ID,
                "任务一", 1, "语音", "条", "标注", true);
        return new BasePayrollPerfFactsSupport(
                Map.of(DETAIL_ID, rule),
                Map.of(DETAIL_ID, new PricingDetailRow(DETAIL_ID, 10L, "P1", "项目甲", "标注", "语音", "条", null, false, null)),
                List.of(t1),
                Map.of(1L, t1),
                Map.of(1L, new ActiveSettleRow(10L, 1L, "2026-11", 1, "ACTIVE", new BigDecimal("120"), "组长", LocalDateTime.now())),
                settled, raw);
    }
}
