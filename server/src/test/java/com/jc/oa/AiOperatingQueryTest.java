package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * AI 经营数据查询集成测试 (ticket 10):
 * 有权查账员工经个人密钥查经营总览/汇总/多维分析/全期预估/核算状态/单据依据,
 * 金额口径与同一身份 OA 完全一致; 每笔授权查询留实际员工/操作/结果审计.
 */
@SuppressWarnings("unchecked")
class AiOperatingQueryTest extends OperatingAiTestSupport {

    @BeforeEach
    void seed() {
        seedOperatingFixture();
    }

    @Test
    @DisplayName("AI 经营查询透传核算状态筛选: 总览/汇总/分析与 OA 同口径一致, 非法状态拒绝")
    void accountingStateFilterMatchesOa() {
        String fin = operatingFinance("op_ai_fin_state");
        KeyMaterial key = keyFor("op_ai_fin_state", "核算状态查询");
        assertParity(fin, OVERVIEW + "?month=2026-11&accountingState=running", key.raw(),
                AI_OVERVIEW + "?month=2026-11&accountingState=running");
        assertParity(fin, OVERVIEW + "?month=2026-11&accountingState=completed", key.raw(),
                AI_OVERVIEW + "?month=2026-11&accountingState=completed");
        assertParity(fin, SUMMARY + "?month=2026-11&accountingState=running", key.raw(),
                AI_SUMMARY + "?month=2026-11&accountingState=running");
        assertParity(fin, ANALYSIS + "?view=projectPnl&month=2026-11&accountingState=running",
                key.raw(), AI_ANALYSIS + "?view=projectPnl&month=2026-11&accountingState=running");
        List<Map<String, Object>> rows = JsonPath.read(
                aiGetOk(key.raw(), AI_OVERVIEW + "?month=2026-11&accountingState=running"),
                "$.data.rows");
        assertThat(rows).extracting(r -> r.get("proj")).containsExactly(PROJ);
        Map<String, Object> completedSummary = (Map<String, Object>) dataOf(
                aiGetOk(key.raw(), AI_SUMMARY + "?month=2026-11&accountingState=completed"))
                .get("rows");
        assertThat(completedSummary).containsEntry("projectCount", 0);
        ResponseEntity<String> bad = aiGet(key.raw(),
                AI_OVERVIEW + "?month=2026-11&accountingState=unknown");
        assertThat(code(bad.getBody())).isEqualTo("AI-0003");
        Map<String, Object> audit = lastAudit();
        assertThat(audit).containsEntry("result_code", "AI-0003");
        assertThat(String.valueOf(audit.get("params"))).contains("accountingState");
    }

    @Test
    @DisplayName("财务经个人密钥查询经营数据: 总览/汇总/分析/预估/单据依据与 OA 完全一致且逐笔审计")
    void financeQueriesOperatingDataWithOaParity() {
        String fin = operatingFinance("op_ai_fin");
        KeyMaterial key = keyFor("op_ai_fin", "经营查询");
        assertParity(fin, OVERVIEW + "?month=2026-11", key.raw(), AI_OVERVIEW + "?month=2026-11");
        assertParity(fin, OVERVIEW + "?periodType=project", key.raw(),
                AI_OVERVIEW + "?periodType=project");
        assertParity(fin, SUMMARY + "?month=2026-11", key.raw(), AI_SUMMARY + "?month=2026-11");
        assertParity(fin, ANALYSIS + "?view=projectPnl&month=2026-11", key.raw(),
                AI_ANALYSIS + "?view=projectPnl&month=2026-11");
        assertParity(fin, ANALYSIS + "?view=abnormal&month=2026-11", key.raw(),
                AI_ANALYSIS + "?view=abnormal&month=2026-11");
        assertParity(fin, FORECAST + "?project=" + PROJ, key.raw(),
                AI_FORECAST + "?project=" + PROJ);
        assertParity(fin, DETAIL + "?project=" + PROJ + "&month=2026-11", key.raw(),
                AI_DETAIL + "?project=" + PROJ + "&month=2026-11");
        assertOverviewAmounts(key.raw());
        assertSummaryAndSourceBasis(key.raw());
        assertAuditTrail(key);
    }

    private void assertOverviewAmounts(String raw) {
        List<Map<String, Object>> rows = JsonPath.read(
                aiGetOk(raw, AI_OVERVIEW + "?month=2026-11"), "$.data.rows");
        Map<String, Object> row = rows.stream().filter(r -> PROJ.equals(r.get("proj")))
                .findFirst().orElseThrow();
        Map<String, Object> forecast = forecastOf(row);
        assertThat(forecast).containsEntry("revenueOriginalAmount", "3000.00")
                .containsEntry("revenueConfirmedAmount", "1000.00")
                .containsEntry("revenueLatestAmount", "1800.00")
                .containsEntry("revenueDeviationAmount", "-1200.00")
                .containsEntry("expenseOriginalAmount", "1000.00")
                .containsEntry("expenseConfirmedAmount", "400.00")
                .containsEntry("expenseLatestAmount", "600.00")
                .containsEntry("expenseDeviationAmount", "-400.00")
                .containsEntry("expectedBalanceAmount", "1200.00")
                .containsEntry("accountingState", "running")
                .containsEntry("accountingStateText", "执行中");
        Map<String, Object> metrics = metricsOf(row, "period");
        assertThat(metrics).containsEntry("projectReceivable", "1000.00")
                .containsEntry("ourInvoiced", "2000.00")
                .containsEntry("customerReceived", "2000.00")
                .containsEntry("supplierPayable", "400.00")
                .containsEntry("supplierPaid", "400.00")
                .containsEntry("dualDiff", "600.00")
                .containsEntry("projectBalance", "600.00");
    }

    private void assertSummaryAndSourceBasis(String raw) {
        Map<String, Object> sum = (Map<String, Object>) dataOf(
                aiGetOk(raw, AI_SUMMARY + "?month=2026-11")).get("rows");
        assertThat(sum).containsEntry("supplierPaidCash", "400.00")
                .containsEntry("supplierActualUnpaid", "0.00")
                .containsEntry("publicExpenseAmount", "2000.00");
        Map<String, Object> forecast = dataOf(aiGetOk(raw,
                AI_FORECAST + "?project=" + PROJ));
        List<Map<String, Object>> frows = (List<Map<String, Object>>) forecast.get("rows");
        assertThat(frows).anySatisfy(r -> assertThat(r).containsEntry("project", PROJ)
                .containsEntry("revenueLatestAmount", "1800.00")
                .containsEntry("revenueDeviationAmount", "-1200.00")
                .containsEntry("expenseLatestAmount", "600.00")
                .containsEntry("accountingStateText", "执行中"));
        List<Map<String, Object>> detail = JsonPath.read(
                aiGetOk(raw, AI_DETAIL + "?project=" + PROJ + "&month=2026-11"), "$.data.rows");
        assertThat(detail).hasSize(1);
        Map<String, Object> row = detail.get(0);
        assertThat(row).containsEntry("customerVisible", true);
        assertThat((List<Map<String, Object>>) ((Map<String, Object>) row.get("settlement"))
                .get("periods")).hasSize(1);
        assertThat((List<Map<String, Object>>) ((Map<String, Object>) row.get("invoices"))
                .get("items")).extracting(i -> i.get("no")).contains("INV-AI-1");
        Map<String, Object> supplier = (Map<String, Object>) row.get("supplier");
        assertThat((List<Map<String, Object>>) supplier.get("applies"))
                .extracting(a -> a.get("id")).contains("SA-2611-AIOP");
        assertThat((List<Map<String, Object>>) supplier.get("paidDetails"))
                .extracting(p -> p.get("bill")).contains("SB-2611-AIOP");
        assertThat((List<Map<String, Object>>) supplier.get("bills"))
                .anySatisfy(b -> assertThat(b).containsEntry("id", "SB-2611-AIOP")
                        .containsEntry("amount", "400.00"));
    }

    private void assertAuditTrail(KeyMaterial key) {
        List<Map<String, Object>> audits = auditsAll();
        assertThat(audits).hasSize(11);
        assertThat(audits).allSatisfy(a -> assertThat(a)
                .containsEntry("user_id", key.userId()).containsEntry("key_id", key.id())
                .containsEntry("result_status", "SUCCESS").containsEntry("result_code", "OK"));
        assertThat(audits).extracting(a -> a.get("operation")).containsExactly(
                "operating.overview", "operating.overview", "operating.summary",
                "operating.analysis", "operating.analysis", "operating.forecast",
                "operating.detail", "operating.overview", "operating.summary",
                "operating.forecast", "operating.detail");
        assertThat(String.valueOf(audits.get(0).get("params"))).contains("2026-11");
        assertThat(jsonList(audits.get(0).get("biz_codes"))).contains(PROJ);
        assertThat(jsonList(audits.get(5).get("biz_codes"))).contains(PROJ);
        assertThat(jsonList(audits.get(6).get("biz_codes"))).contains(PROJ);
        assertThat(String.valueOf(audits.get(2).get("params"))).contains("2026-11");
    }
}
