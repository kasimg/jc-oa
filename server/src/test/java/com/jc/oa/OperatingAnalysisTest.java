package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 多维经营分析验收 (ticket 08):
 * 按业务发生时负责人/行业/客户归属 (历史未知标待核实); 月/季/年/自定义/项目全周期切换;
 * 趋势/排名/成本构成与环比上期、同比去年; 全期预估不随趋势逐月叠加.
 */
@SuppressWarnings("unchecked")
class OperatingAnalysisTest extends OperatingTestSupport {

    private static final String A = "PRJ-OP-ANA-A";
    private static final String B = "PRJ-OP-ANA-B";
    private static final String NEW_BIZ = "新商务甲";

    @BeforeEach
    void seedBase() {
        insertSup(9101, "分析供应商甲", "张三", "4402****9101");
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        ledgerProjectAs(9111, A, "分析项目甲", PM_NICK, BIZ_NICK, "1", null, "数据标注");
        ledgerProjectAs(9112, B, "存量成本项目", PM_NICK, BIZ_NICK, "1", null, "数据标注");
        assertOk(savePeriod(cookie, A, "2025-11", "2025-11-01", "2025-11-30", lineOf(300)));
        assertOk(savePeriod(cookie, A, "2026-10", "2026-10-01", "2026-10-31", lineOf(500)));
        assertOk(savePeriod(cookie, A, "2026-11", "2026-11-01", "2026-11-30", lineOf(1000)));
        jdbc.update("update prj_project set biz_owner = ?, biz_owners = ?::jsonb where id = 9111",
                NEW_BIZ, "[\"" + NEW_BIZ + "\"]");
        jdbc.update("update cus_customer set industry = '采集' where id = 91880001");
        assertOk(savePeriod(cookie, A, "2026-12", "2026-12-01", "2026-12-31", lineOf(2000)));
        seedSettledApply(9301, "SA-2611-ANAB", 9101, "分析供应商甲", 9112, "2026-11", "500");
    }

    @Test
    void ownerAndIndustryFollowBusinessTimeSnapshotAndUnknownIsMarkedVerify() {
        List<Map<String, Object>> owners = analysisRows(cookie,
                "view=projectPnl&dimension=owner&from=2026-11&to=2026-12");
        assertThat(owners).extracting(r -> r.get("dimKey")).contains(BIZ_NICK, NEW_BIZ, "");
        Map<String, Object> novOwner = owners.stream().filter(r -> BIZ_NICK.equals(r.get("dimKey")))
                .findFirst().orElseThrow();
        Map<String, Object> decOwner = owners.stream().filter(r -> NEW_BIZ.equals(r.get("dimKey")))
                .findFirst().orElseThrow();
        Map<String, Object> unknown = owners.stream().filter(r -> "".equals(r.get("dimKey")))
                .findFirst().orElseThrow();
        assertThat(metricsOf(novOwner, "current")).containsEntry("projectReceivable", "1000.00");
        assertThat(metricsOf(decOwner, "current")).containsEntry("projectReceivable", "2000.00");
        assertThat(novOwner).containsEntry("rank", 2);
        assertThat(decOwner).containsEntry("rank", 1);
        assertThat(unknown).containsEntry("dimLabel", "待核实").containsEntry("needsVerify", true);
        assertThat((List<String>) unknown.get("pendingVerify")).contains("owner", "industry", "tags");
        assertThat(metricsOf(unknown, "current")).containsEntry("supplierPayable", "500.00")
                .containsEntry("projectReceivable", null);

        List<Map<String, Object>> industries = analysisRows(cookie,
                "view=projectPnl&dimension=industry&from=2026-11&to=2026-12");
        assertThat(industries).extracting(r -> r.get("dimKey")).contains("数据标注", "采集", "");
        Map<String, Object> collect = industries.stream().filter(r -> "采集".equals(r.get("dimKey")))
                .findFirst().orElseThrow();
        assertThat(metricsOf(collect, "current")).containsEntry("projectReceivable", "2000.00");
        assertThat(industries).anySatisfy(r -> assertThat(r).containsEntry("dimLabel", "待核实"));

        List<Map<String, Object>> customers = analysisRows(cookie,
                "view=customerContribution&month=2026-11");
        assertThat(customers).hasSize(1);
        assertThat(customers.get(0)).containsEntry("dimKey", "91880001")
                .containsEntry("rank", 1).containsEntry("customerShort", "结算兜底客户")
                .containsEntry("customerName", "结算兜底客户");
        assertThat(metricsOf(customers.get(0), "current"))
                .containsEntry("projectReceivable", "1000.00")
                .containsEntry("supplierPayable", "500.00")
                .containsEntry("settlementMissing", true);
    }

    @Test
    void periodSwitchingAndMomYoyComparison() {
        Map<String, Object> month = analysisRow(cookie,
                "view=projectPnl&dimension=project&month=2026-11", A);
        assertThat(month).containsEntry("periodType", "month").containsEntry("from", "2026-11")
                .containsEntry("to", "2026-11").containsEntry("fullPeriod", false)
                .containsEntry("forecastScope", "full_period");
        assertThat(metricsOf(month, "current")).containsEntry("projectReceivable", "1000.00");
        assertThat(metricsOf(month, "previousPeriod")).containsEntry("projectReceivable", "500.00");
        assertThat(metricsOf(month, "yearAgo")).containsEntry("projectReceivable", "300.00");

        Map<String, Object> quarter = analysisRow(cookie,
                "view=projectPnl&dimension=project&periodType=quarter&month=2026-11", A);
        assertThat(quarter).containsEntry("from", "2026-10").containsEntry("to", "2026-12");
        assertThat(metricsOf(quarter, "current")).containsEntry("projectReceivable", "3500.00");
        assertThat(metricsOf(quarter, "yearAgo")).containsEntry("projectReceivable", "300.00");
        assertThat(metricsOf(quarter, "previousPeriod")).containsEntry("projectReceivable", null);

        Map<String, Object> year = analysisRow(cookie,
                "view=projectPnl&dimension=project&periodType=year&month=2026-06", A);
        assertThat(year).containsEntry("from", "2026-01").containsEntry("to", "2026-12");
        assertThat(metricsOf(year, "current")).containsEntry("projectReceivable", "3500.00");
        assertThat(metricsOf(year, "previousPeriod")).containsEntry("projectReceivable", "300.00");
        assertThat(metricsOf(year, "yearAgo")).containsEntry("projectReceivable", "300.00");

        Map<String, Object> custom = analysisRow(cookie,
                "view=projectPnl&dimension=project&from=2026-10&to=2026-11", A);
        assertThat(custom).containsEntry("periodType", "custom");
        assertThat(metricsOf(custom, "current")).containsEntry("projectReceivable", "1500.00");
        assertThat(metricsOf(custom, "yearAgo")).containsEntry("projectReceivable", "300.00");

        Map<String, Object> project = analysisRow(cookie,
                "view=projectPnl&dimension=project&periodType=project&project=" + A, A);
        assertThat(project).containsEntry("fullPeriod", true).containsEntry("from", "2025-11")
                .containsEntry("to", "2026-12");
        assertThat(metricsOf(project, "current")).containsEntry("projectReceivable", "3800.00");
        assertThat(project.get("previousPeriod")).isNull();
        assertThat(project.get("yearAgo")).isNull();
    }

    @Test
    void trendRankingAndCostComposition() {
        List<Map<String, Object>> trend = analysisRows(cookie,
                "view=trend&dimension=project&from=2026-10&to=2026-12");
        List<Map<String, Object>> aRows = trend.stream().filter(r -> A.equals(r.get("proj"))).toList();
        assertThat(aRows).extracting(r -> r.get("month"))
                .containsExactly("2026-10", "2026-11", "2026-12");
        assertThat(aRows).extracting(r -> metricsOf(r, "current").get("projectReceivable"))
                .containsExactly("500.00", "1000.00", "2000.00");
        assertThat(aRows).allSatisfy(r ->
                assertThat(metricsOf(r, "current")).containsEntry("revenueLatestAmount", null));
        assertThat(aRows).allSatisfy(r -> assertThat(r.get("previousPeriod")).isNull());

        List<Map<String, Object>> ownerTrend = analysisRows(cookie,
                "view=trend&dimension=owner&from=2026-11&to=2026-12");
        Map<String, Object> novRow = ownerTrend.stream().filter(r -> "2026-11".equals(r.get("month"))
                && BIZ_NICK.equals(r.get("dimKey"))).findFirst().orElseThrow();
        Map<String, Object> decRow = ownerTrend.stream().filter(r -> "2026-12".equals(r.get("month"))
                && NEW_BIZ.equals(r.get("dimKey"))).findFirst().orElseThrow();
        assertThat(metricsOf(novRow, "current")).containsEntry("projectReceivable", "1000.00");
        assertThat(metricsOf(decRow, "current")).containsEntry("projectReceivable", "2000.00");

        List<Map<String, Object>> composition = analysisRows(cookie,
                "view=costComposition&month=2026-11");
        assertThat(composition).extracting(r -> r.get("dimKey")).contains(A, B, "pending", "public");
        Map<String, Object> bRow = composition.stream().filter(r -> B.equals(r.get("proj")))
                .findFirst().orElseThrow();
        assertThat(metricsOf(bRow, "current")).containsEntry("supplierPayable", "500.00");
        assertThat(composition.stream().filter(r -> "expense".equals(r.get("dimension")))
                .map(r -> r.get("dimKey"))).containsExactlyInAnyOrder("pending", "public");
    }
}
