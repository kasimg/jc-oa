package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.OaTime;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 基地项目绩效自动算薪、多任务归集、缺规则/未量结标红、依据变更直封 vs 重算、
 * 以及 A/B 两组跨版本封账独立对账与导出真库集成测试 (V465 ticket 08).
 */
@Tag("data-safety")
class BaseOperatingPayrollPerfCalcAndSealTest extends BaseOperatingPayrollPerfTestSupport {

    @BeforeEach
    void setupPerfCalcFixtures() {
        cleanPerfCalcData();
        toggleOperating(baseA, true);
        LocalDate period = OaTime.today().minusMonths(1);
        year = period.getYear();
        month = period.getMonthValue();
        ym = YearMonth.of(year, month).toString();
        empA3Id = insertEmp(null, "SEED-BOP-A3", "常州丙", DEPT_A_SUB, false);
        insertEmp("bop_task_a", "SEED-BOP-TA", "常州任务组长", DEPT_A, true);
        grantPoints("bop_task_a", "bop_role_task_a", "menu:base-operating",
                "act:baseoperating.task", "act:baseoperating.view");
        cookieTaskA = loginSession("bop_task_a", PASSWORD);
        seedProjectPricing(true);
    }

    @AfterEach
    void cleanPerfCalcData() {
        cleanTables("base_payroll_perf_snapshot", "base_perf_rule_log", "base_perf_rule",
                "base_op_task_settle_daily", "base_op_task_settle",
                "base_task_daily_log", "base_task_daily", "base_task_member", "base_task");
        for (String t : List.of("prj_pricing_base", "prj_pricing", "prj_pricing_line", "prj_customer_pricing")) {
            bopJdbc.update("delete from " + t + " where project_id in (select id from prj_project where code = ?)",
                    PROJECT_CODE);
        }
    }

    @Test
    void multiTaskAggregation_missingRuleUnsettledRedFlags_andStaleBasisDirectSeal() {
        long salGroupId = bindSalGroup(createAndSealAttGroup(List.of(empA1Id, empA2Id)));
        importArchiveXlsx(List.of(
                List.of("SEED-BOP-A1", "常州甲", LocalDate.of(year, month, 1).toString(), "5000"),
                List.of("SEED-BOP-A2", "常州乙", LocalDate.of(year, month, 1).toString(), "4000")));
        saveDailyRule(detail1Id, 100, 20, "0.50");

        LocalDate day1 = LocalDate.of(year, month, 5);
        long t1 = seedScenarioTasks(day1);
        String calcResp = postAs(cookiePayrollA, CALC_URL + baseA,
                Map.of("groupId", String.valueOf(salGroupId), "year", year, "month", month));
        assertThat(code(calcResp)).as(calcResp).isEqualTo("OK");
        assertThat(JsonPath.<List<String>>read(calcResp, "$.data.warnings")).isNotEmpty();

        verifyInitialCalcSnapshot(salGroupId);
        unlockTask(t1, "补录 10 条");
        addMemberAndDaily(t1, empA1Id, day1, 70);
        settleTask(t1);
        assertThat(JsonPath.<Boolean>read(fetchSnapshot(salGroupId), "$.data.rows.basisChanged")).isTrue();
        verifyDirectSealPreservesOriginal(salGroupId);
    }

    @Test
    void groupAAndGroupB_independentSealSnapshots_andRecalcAdoptsNewVersion() {
        long salGroupA = bindSalGroup(createAndSealAttGroup(List.of(empA1Id)));
        long salGroupB = bindSalGroup(createAndSealAttGroup(List.of(empA3Id)));
        importArchiveXlsx(List.of(
                List.of("SEED-BOP-A1", "常州甲", LocalDate.of(year, month, 1).toString(), "5000"),
                List.of("SEED-BOP-A3", "常州丙", LocalDate.of(year, month, 1).toString(), "5000")));
        saveDailyRule(detail1Id, 100, 20, "0.50");

        long t1 = createTask(detail1Id, "AB共享任务", true);
        LocalDate day1 = LocalDate.of(year, month, 10);
        addMemberAndDaily(t1, empA1Id, day1, 150);
        addMemberAndDaily(t1, empA3Id, day1, 150);
        settleTask(t1);
        calcAndConfirmGroup(salGroupA, true);
        calcAndConfirmGroup(salGroupB, false);

        unlockTask(t1, "修正产量至 160");
        addMemberAndDaily(t1, empA1Id, day1, 160);
        addMemberAndDaily(t1, empA3Id, day1, 160);
        settleTask(t1);
        assertThat(JsonPath.<Boolean>read(fetchSnapshot(salGroupB), "$.data.rows.basisChanged")).isTrue();
        calcAndConfirmGroup(salGroupB, true);
        verifyGroupAAndBExports(salGroupA, salGroupB);
    }

    private void saveDailyRule(long detailId, int floor, int basePerf, String overPrice) {
        assertThat(code(postAs(cookiePayrollA, RULE_SAVE + baseA, Map.of(
                "pricingDetailId", String.valueOf(detailId), "cycleType", "DAILY",
                "floorQty", floor, "basePerf", basePerf, "overUnitPrice", overPrice)))).isEqualTo("OK");
    }

    private long seedScenarioTasks(LocalDate day1) {
        long t1 = createTask(detail1Id, "计绩效任务1", true);
        long t2 = createTask(detail1Id, "计绩效任务2", true);
        long tNoPerf = createTask(detail1Id, "不计绩效任务", false);
        long tUnsettled = createTask(detail1Id, "未量结计绩效", true);
        long tMissingRule = createTask(detail2Id, "缺规则任务", true);
        addMemberAndDaily(t1, empA1Id, day1, 60);
        addMemberAndDaily(t2, empA1Id, day1, 90);
        addMemberAndDaily(tNoPerf, empA1Id, day1, 50);
        addMemberAndDaily(tUnsettled, empA1Id, day1, 40);
        addMemberAndDaily(tMissingRule, empA1Id, day1, 80);
        addMemberAndDaily(t1, empA2Id, day1, 50);
        settleTask(t1);
        settleTask(t2);
        settleTask(tNoPerf);
        settleTask(tMissingRule);
        return t1;
    }

    private void verifyInitialCalcSnapshot(long salGroupId) {
        String snap1 = fetchSnapshot(salGroupId);
        assertThat(JsonPath.<Boolean>read(snap1, "$.data.rows.basisChanged")).isFalse();
        List<Map<String, Object>> emps = JsonPath.read(snap1, "$.data.rows.employees");
        Map<String, Object> snapA1 = emps.stream()
                .filter(e -> String.valueOf(empA1Id).equals(String.valueOf(e.get("employeeId"))))
                .findFirst().orElseThrow();
        Map<String, Object> snapA2 = emps.stream()
                .filter(e -> String.valueOf(empA2Id).equals(String.valueOf(e.get("employeeId"))))
                .findFirst().orElseThrow();
        assertThat(new BigDecimal(String.valueOf(snapA1.get("perfAmount")))).isEqualByComparingTo("45.00");
        assertThat(new BigDecimal(String.valueOf(snapA2.get("perfAmount")))).isEqualByComparingTo("20.00");
        assertThat(JsonPath.<List<String>>read(snapA1, "$.zeroReasons[*].code"))
                .containsExactlyInAnyOrder("TASK_UNSETTLED", "MISSING_RULE");
    }

    private void verifyDirectSealPreservesOriginal(long salGroupId) {
        assertThat(code(postAs(cookiePayrollA, CONFIRM_URL + baseA,
                Map.of("groupId", String.valueOf(salGroupId), "year", year, "month", month)))).isEqualTo("OK");
        String sealedSnap = fetchSnapshot(salGroupId);
        assertThat(JsonPath.<String>read(sealedSnap, "$.data.rows.status")).isEqualTo("SEALED");
        assertThat(JsonPath.<Integer>read(sealedSnap, "$.data.rows.sealVersion")).isEqualTo(1);
        assertThat(JsonPath.<Boolean>read(sealedSnap, "$.data.rows.basisChanged")).isFalse();
        assertThat(new BigDecimal(String.valueOf(JsonPath.<Object>read(
                sealedSnap, "$.data.rows.employees[0].perfAmount")))).isEqualByComparingTo("45.00");
        List<List<String>> reconRows = exportAndReadRows(RECON_EXPORT_URL + baseA, salGroupId);
        assertThat(reconRows.stream().anyMatch(r -> r.contains("常州甲") && r.contains("45.00"))).isTrue();
        List<List<String>> monthlyRows = exportAndReadRows(MONTHLY_EXPORT_URL + baseA, salGroupId);
        assertThat(monthlyRows.stream().anyMatch(r -> r.contains("常州甲") && r.contains("5045.00"))).isTrue();
    }

    private void calcAndConfirmGroup(long salGroupId, boolean confirm) {
        assertThat(code(postAs(cookiePayrollA, CALC_URL + baseA,
                Map.of("groupId", String.valueOf(salGroupId), "year", year, "month", month)))).isEqualTo("OK");
        if (confirm) {
            assertThat(code(postAs(cookiePayrollA, CONFIRM_URL + baseA,
                    Map.of("groupId", String.valueOf(salGroupId), "year", year, "month", month)))).isEqualTo("OK");
        }
    }

    private void verifyGroupAAndBExports(long salGroupA, long salGroupB) {
        String snapA = fetchSnapshot(salGroupA);
        String snapB = fetchSnapshot(salGroupB);
        assertThat(JsonPath.<Integer>read(snapA, "$.data.rows.tasks[0].versionNo")).isEqualTo(1);
        assertThat(new BigDecimal(String.valueOf(JsonPath.<Object>read(
                snapA, "$.data.rows.employees[0].perfAmount")))).isEqualByComparingTo("45.00");
        assertThat(JsonPath.<Integer>read(snapB, "$.data.rows.tasks[0].versionNo")).isEqualTo(2);
        assertThat(new BigDecimal(String.valueOf(JsonPath.<Object>read(
                snapB, "$.data.rows.employees[0].perfAmount")))).isEqualByComparingTo("50.00");
        assertThat(exportAndReadRows(RECON_EXPORT_URL + baseA, salGroupA).stream()
                .anyMatch(r -> r.contains("常州甲") && r.contains("45.00"))).isTrue();
        assertThat(exportAndReadRows(RECON_EXPORT_URL + baseA, salGroupB).stream()
                .anyMatch(r -> r.contains("常州丙") && r.contains("50.00"))).isTrue();
    }
}
