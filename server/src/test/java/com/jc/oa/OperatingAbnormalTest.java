package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 异常四类分开与账期内待办验收 (ticket 08):
 * 亏损/成本超预期/回款逾期/结算缺失分别提示; 约定期限内待收与无约定回款日只记待办不计逾期;
 * 缺失应收不按零元判亏损, 项目结余保持 null 并保留结算缺失提示; 汇总与排行保留未结算警告.
 */
@SuppressWarnings("unchecked")
class OperatingAbnormalTest extends OperatingTestSupport {

    private static final String P_LOSS = "PRJ-AB-LOSS";
    private static final String P_COST = "PRJ-AB-COST";
    private static final String P_OVER = "PRJ-AB-OVER";
    private static final String P_MISS = "PRJ-AB-MISS";
    private static final String AS_OF = "asOf=2026-11-15";

    @BeforeEach
    void seedBase() {
        insertSup(9101, "异常供应商甲", "张三", "4402****9101");
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        ledgerProjectAs(9111, P_LOSS, "亏损项目", PM_NICK, BIZ_NICK, "1", null, null);
        ledgerProjectAs(9112, P_COST, "超预期项目", PM_NICK, BIZ_NICK, "1", null, null);
        ledgerProjectAs(9113, P_OVER, "逾期项目", PM_NICK, BIZ_NICK, "1", null, null);
        ledgerProjectAs(9114, P_MISS, "缺失结算项目", PM_NICK, BIZ_NICK, "1", null, null);
        seedLossProject();
        seedCostOverProject();
        seedOverdueProject();
        seedMissingSettlementProject();
    }

    @Test
    void fourAbnormalCategoriesSeparatedAndWithinTermIsTodoNotOverdue() {
        Map<String, Object> sum = summaryOf(cookie, "month=2026-11&" + AS_OF);
        assertThat(sum).containsEntry("abnormalLossCount", 1)
                .containsEntry("abnormalCostOverCount", 1).containsEntry("abnormalOverdueCount", 1)
                .containsEntry("abnormalSettlementMissingCount", 1)
                .containsEntry("pendingCollectionCount", 2).containsEntry("overdueAmount", "50.00");

        List<Map<String, Object>> rows = analysisRows(cookie, "view=abnormal&month=2026-11&" + AS_OF);
        assertThat(rows).extracting(r -> r.get("abnormalCategory"))
                .contains("loss", "cost_over", "overdue", "settlement_missing");
        assertThat(rows).extracting(r -> r.get("abnormalCategoryText"))
                .contains("亏损", "成本超预期", "回款逾期", "结算缺失");
        assertThat(categoryRow(rows, P_LOSS, "loss")).isNotNull();
        assertThat(categoriesOf(rows, P_LOSS)).containsExactly("loss");
        assertThat(categoriesOf(rows, P_COST)).containsExactly("cost_over");
        assertThat(categoriesOf(rows, P_OVER)).containsExactly("overdue");
        assertThat(categoriesOf(rows, P_MISS)).containsExactly("settlement_missing");
        assertThat(categoriesOf(rows, P_MISS)).doesNotContain("loss");

        // 约定期限内与无约定回款日只计待办, 不计逾期; 逾期金额/天数只算超期单
        Map<String, Object> over = overviewRow(cookie, "month=2026-11&" + AS_OF, P_OVER);
        assertThat(over).containsEntry("overdueCount", 1).containsEntry("overdueDays", 14)
                .containsEntry("pendingCollectionCount", 2)
                .containsEntry("overdueAmount", "50.00")
                .containsEntry("abnormalCategories", List.of("overdue"));
        assertThat(forecastRow(cookie, P_OVER).get("settlementMissing")).isEqualTo(false);
        assertThat(forecastRow(cookie, P_MISS)).containsEntry("settlementMissing", true)
                .containsEntry("resultState", "settlement_missing");
    }

    @Test
    void missingSettlementKeepsWarningInsteadOfZeroLossInRowsAndRankings() {
        Map<String, Object> miss = overviewRow(cookie, "month=2026-11&" + AS_OF, P_MISS);
        assertThat(miss).containsEntry("forecastScope", "full_period")
                .containsEntry("needsVerify", true);
        assertThat((List<String>) miss.get("pendingVerify")).contains("owner", "industry", "tags");
        assertThat(metricsOf(miss, "period")).containsEntry("customerSettled", false)
                .containsEntry("settlementMissing", true).containsEntry("projectReceivable", null)
                .containsEntry("projectBalance", null).containsEntry("supplierPayable", "30000.00");
        assertThat((List<String>) miss.get("abnormalCategories"))
                .containsExactly("settlement_missing");

        List<Map<String, Object>> pnl = analysisRows(cookie,
                "view=projectPnl&dimension=project&month=2026-11&" + AS_OF);
        Map<String, Object> missRow = pnl.stream().filter(r -> P_MISS.equals(r.get("proj")))
                .findFirst().orElseThrow();
        assertThat(metricsOf(missRow, "current")).containsEntry("settlementMissing", true)
                .containsEntry("loss", false).containsEntry("projectBalance", null);
        assertThat(((Number) missRow.get("rank")).intValue()).isGreaterThan(0);
        // 客户维度排行也保留未结算提示
        List<Map<String, Object>> byCustomer = analysisRows(cookie,
                "view=customerContribution&month=2026-11&" + AS_OF);
        assertThat(byCustomer).anySatisfy(r ->
                assertThat((Map<String, Object>) r.get("current")).containsEntry("settlementMissing", true));
    }

    private void seedLossProject() {
        assertOk(savePeriod(cookie, P_LOSS, "2026-11", "2026-11-01", "2026-11-30", lineOf(100)));
        seedSettledApply(9301, "SA-2611-LOSS", 9101, "异常供应商甲", 9111, "2026-11", "200");
        assertOk(confirmItem(P_LOSS, "revenue", "确认收入"));
        assertOk(confirmItem(P_LOSS, "supplier_cost", "确认供应商成本"));
        assertOk(confirmItem(P_LOSS, "other_expense", "无其他费用"));
    }

    private void seedCostOverProject() {
        assertOk(savePeriod(cookie, P_COST, "2026-11", "2026-11-01", "2026-11-30", lineOf(500)));
        seedSettledApply(9302, "SA-2611-COST", 9101, "异常供应商甲", 9112, "2026-11", "100");
        assertOk(setOriginal(P_COST, "revenue", "500", "原收入预算"));
        assertOk(setOriginal(P_COST, "expense", "50", "原成本预算"));
        assertOk(adjustRemaining(P_COST, "revenue", "0", "收入已确认完毕"));
        assertOk(adjustRemaining(P_COST, "expense", "60", "成本上调"));
        assertOk(confirmItem(P_COST, "other_expense", "无其他费用"));
    }

    private void seedOverdueProject() {
        assertOk(savePeriod(cookie, P_OVER, "2026-11", "2026-11-01", "2026-11-30", lineOf(300)));
        insertLegacyReceivable(9801, "AR-OP-OVERDUE", 9113, "50", 1, null);
        jdbc.update("update fin_receivable set due_on = DATE '2026-11-01' where id = 9801");
        insertLegacyReceivable(9802, "AR-OP-TERM", 9113, "30", 1, null);
        jdbc.update("update fin_receivable set due_on = DATE '2026-12-20' where id = 9802");
        insertLegacyReceivable(9803, "AR-OP-NODUE", 9113, "20", 1, null);
    }

    private void seedMissingSettlementProject() {
        seedSettledApply(9304, "SA-2611-MISS", 9101, "异常供应商甲", 9114, "2026-11", "30000");
    }

    private Map<String, Object> categoryRow(List<Map<String, Object>> rows, String proj,
            String category) {
        return rows.stream().filter(r -> proj.equals(r.get("proj"))
                && category.equals(r.get("abnormalCategory"))).findFirst().orElse(null);
    }

    private List<String> categoriesOf(List<Map<String, Object>> rows, String proj) {
        return rows.stream().filter(r -> proj.equals(r.get("proj")))
                .map(r -> String.valueOf(r.get("abnormalCategory"))).toList();
    }
}
