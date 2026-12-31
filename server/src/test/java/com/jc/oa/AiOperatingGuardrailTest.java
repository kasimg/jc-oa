package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * AI 敏感金额护栏集成测试 (ticket 10):
 * 外部 Agent 不能绕过人工确认保存/入账客户结算、费用、付款等敏感金额; 拒绝前后账目完全不变;
 * 有权人员在 OA 正式确认后, 外部查询实时读到更新结果; 每次拦截留实际员工/操作/结果审计.
 */
@SuppressWarnings("unchecked")
class AiOperatingGuardrailTest extends OperatingAiTestSupport {

    @BeforeEach
    void seed() {
        seedOperatingFixture();
    }

    @Test
    @DisplayName("外部 Agent 敏感金额确认一律拒绝: 账目完全不变且每次拦截留审计")
    void sensitiveConfirmRejectedAndAccountsUnchanged() {
        operatingFinance("op_ai_fin_guard");
        KeyMaterial key = keyFor("op_ai_fin_guard", "敏感护栏密钥");
        Map<String, Long> before = accountSnapshot();
        for (String action : List.of("customerSettlement", "expenseConfirm", "paymentConfirm")) {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("action", action);
            body.put("project", PROJ);
            body.put("month", "2026-11");
            body.put("amount", "99999");
            body.put("remark", "外部 Agent 试图代确认");
            ResponseEntity<String> resp = aiPost(key.raw(), AI_CONFIRM, body);
            assertThat(resp.getStatusCode().value()).as(action).isEqualTo(403);
            assertThat(code(resp.getBody())).isEqualTo("AI-0018");
            assertThat((Object) JsonPath.read(resp.getBody(), "$.data")).isNull();
            assertThat(String.valueOf((Object) JsonPath.read(resp.getBody(), "$.message")))
                    .contains("OA").contains("确认");
            Map<String, Object> audit = lastAudit();
            assertThat(audit).containsEntry("user_id", key.userId())
                    .containsEntry("key_id", key.id())
                    .containsEntry("operation", "operating.confirm")
                    .containsEntry("result_status", "FORBIDDEN")
                    .containsEntry("result_code", "AI-0018");
            assertThat(String.valueOf(audit.get("params"))).contains(action).contains(PROJ);
            assertThat(jsonList(audit.get("biz_codes"))).contains(PROJ);
        }
        assertBearerCannotWriteOaPath(key.raw());
        assertThat(accountSnapshot()).isEqualTo(before);
        assertThat(auditsOf("operating.confirm")).hasSize(3);
    }

    private void assertBearerCannotWriteOaPath(String raw) {
        ResponseEntity<String> resp = rest.exchange("/api/settle/customer-save",
                HttpMethod.POST, new HttpEntity<>(Map.of("project", PROJ), bearerHeaders(raw)),
                String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(401);
    }

    @Test
    @DisplayName("OA 有权人员正式确认后, 外部 Agent 查询实时读到更新后的已确认收支与结余")
    void oaConfirmationVisibleImmediatelyToAiQuery() {
        String biz = baseSession("op_ai_biz_confirm", BIZ_NICK, "business", "[\"act:project.tab.biz\"]", 1);
        KeyMaterial key = keyFor("op_ai_biz_confirm", "确认人查询");
        assertBeforeConfirm(key.raw());
        Long periodId = jdbc.queryForObject("select id from settle_customer where deleted = false "
                + "and period = '2026-11' and project_id = (select id from prj_project where code = ?)",
                Long.class, PROJ);
        assertOk(savePeriod(biz, PROJ, "2026-11", "2026-11-01", "2026-11-30", lineOf(1500),
                periodId, null, "OA 正式确认追加应收"));
        String fin = financeSession("op_ai_fin_guard2");
        createExpense(fin, Map.of("kind", "project", "project", PROJ,
                "attributionMonth", "2026-11", "occurredOn", "2026-11-18", "amount", "100",
                "category", "设备采购", "remark", "OA 财务确认项目费用"));
        assertAfterConfirm(key.raw());
        List<Map<String, Object>> overviews = auditsOf("operating.overview");
        Map<String, Object> audit = overviews.get(overviews.size() - 1);
        assertThat(audit).containsEntry("user_id", key.userId())
                .containsEntry("key_id", key.id())
                .containsEntry("result_status", "SUCCESS").containsEntry("result_code", "OK");
        assertThat(jsonList(audit.get("biz_codes"))).contains(PROJ);
    }

    private void assertBeforeConfirm(String raw) {
        Map<String, Object> forecast = overviewForecast(raw);
        assertThat(forecast).containsEntry("revenueConfirmedAmount", "1000.00")
                .containsEntry("expenseConfirmedAmount", "400.00");
        assertThat(overviewMetrics(raw)).containsEntry("projectReceivable", "1000.00")
                .containsEntry("projectBalance", "600.00");
    }

    private void assertAfterConfirm(String raw) {
        Map<String, Object> forecast = overviewForecast(raw);
        assertThat(forecast).containsEntry("revenueConfirmedAmount", "1500.00")
                .containsEntry("expenseConfirmedAmount", "500.00")
                .containsEntry("revenueLatestAmount", "2300.00")
                .containsEntry("expenseLatestAmount", "700.00")
                .containsEntry("expectedBalanceAmount", "1600.00");
        assertThat(overviewMetrics(raw)).containsEntry("projectReceivable", "1500.00")
                .containsEntry("otherPayable", "100.00")
                .containsEntry("projectPayable", "500.00")
                .containsEntry("projectBalance", "1000.00");
        List<Map<String, Object>> frows = JsonPath.read(
                aiGetOk(raw, AI_FORECAST + "?project=" + PROJ), "$.data.rows");
        assertThat(frows).anySatisfy(r -> assertThat(r)
                .containsEntry("revenueLatestAmount", "2300.00")
                .containsEntry("expenseLatestAmount", "700.00"));
        Map<String, Object> detail = JsonPath.read(
                aiGetOk(raw, AI_DETAIL + "?project=" + PROJ + "&month=2026-11"), "$.data.rows[0]");
        assertThat((List<Map<String, Object>>) ((Map<String, Object>) detail.get("settlement")).get("periods"))
                .singleElement().satisfies(p -> assertThat(p).containsEntry("amount", "1500.00"));
    }

    private Map<String, Object> overviewForecast(String raw) {
        return (Map<String, Object>) overviewRow(raw).get("forecast");
    }

    private Map<String, Object> overviewMetrics(String raw) {
        return (Map<String, Object>) overviewRow(raw).get("period");
    }

    private Map<String, Object> overviewRow(String raw) {
        List<Map<String, Object>> rows = JsonPath.read(
                aiGetOk(raw, AI_OVERVIEW + "?month=2026-11"), "$.data.rows");
        return rows.stream().filter(r -> PROJ.equals(r.get("proj"))).findFirst().orElseThrow();
    }
}
