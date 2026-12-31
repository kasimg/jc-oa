package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * AI 经营查询实时权限/范围/脱敏验收 (ticket 10):
 * PM 仅见负责项目且与 OA 同样隐藏收入/利润/客户结算价; 无关员工、供应商角色与已撤销密钥立即拒绝;
 * 每次越权尝试与撤销密钥拦截均落实际员工身份/操作/结果审计.
 */
@SuppressWarnings("unchecked")
@Tag("data-safety")
class AiOperatingPermissionTest extends OperatingAiTestSupport {

    private static final String OTHER_NAME = "AI他项目";

    @BeforeEach
    void seedPermissionFixture() {
        insertSup(9101, "经营供应商甲", "张三", "4402****9101");
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        ledgerProjectAs(9111, PROJ, NAME, PM_NICK, BIZ_NICK, "1", null, null);
        ledgerProjectAs(9112, PROJ_OTHER, OTHER_NAME, "别家PM", "别人商务", "1", null, null);
        jdbc.update("update cus_customer set name = ?, short_name = ? where id = 91880001",
                CUSTOMER_FULL, CUSTOMER_SHORT);
        assertOk(savePeriod(cookie, PROJ, "2026-11", "2026-11-01", "2026-11-30", lineOf(1000)));
        assertOk(savePeriod(cookie, PROJ_OTHER, "2026-11", "2026-11-01", "2026-11-30",
                lineOf(2000)));
        seedSettledApply(9301, "SA-2611-PERA", 9101, "经营供应商甲", 9111, "2026-11", "400");
        seedSettledApply(9302, "SA-2611-PERB", 9101, "经营供应商甲", 9112, "2026-11", "300");
        seedForecast();
    }

    private void seedForecast() {
        assertOk(setOriginal(PROJ, "revenue", "3000", "收入预算"));
        assertOk(setOriginal(PROJ, "expense", "1000", "成本预算"));
        assertOk(adjustRemaining(PROJ, "revenue", "800", "剩余收入"));
        assertOk(adjustRemaining(PROJ, "expense", "200", "剩余成本"));
    }

    @Test
    @DisplayName("PM 经个人密钥查经营数据: 仅负责项目、与 OA 同样脱敏且不暴露收入/利润/客户结算价")
    void pmScopedAndMaskedParityWithOa() {
        String pm = baseSession("op_ai_pm", PM_NICK, "pm", "[\"act:project.tab.pm\"]", 5);
        KeyMaterial key = keyFor("op_ai_pm", "PM经营查询");
        assertParity(pm, OVERVIEW + "?month=2026-11", key.raw(), AI_OVERVIEW + "?month=2026-11");
        assertParity(pm, OVERVIEW + "?month=2026-11&accountingState=running", key.raw(),
                AI_OVERVIEW + "?month=2026-11&accountingState=running");
        assertParity(pm, SUMMARY + "?month=2026-11", key.raw(), AI_SUMMARY + "?month=2026-11");
        assertParity(pm, ANALYSIS + "?view=projectPnl&month=2026-11", key.raw(),
                AI_ANALYSIS + "?view=projectPnl&month=2026-11");
        assertParity(pm, ANALYSIS + "?view=projectPnl&month=2026-11&accountingState=running",
                key.raw(), AI_ANALYSIS + "?view=projectPnl&month=2026-11&accountingState=running");
        assertParity(pm, FORECAST + "?project=" + PROJ, key.raw(),
                AI_FORECAST + "?project=" + PROJ);
        assertParity(pm, DETAIL + "?project=" + PROJ + "&month=2026-11", key.raw(),
                AI_DETAIL + "?project=" + PROJ + "&month=2026-11");
        assertPmOverviewHidden(key.raw());
        assertPmDetailHidden(key.raw());
        assertPmOtherProjectForbidden(key);
    }

    private void assertPmOverviewHidden(String raw) {
        String body = aiGetOk(raw, AI_OVERVIEW + "?month=2026-11");
        List<Map<String, Object>> rows = JsonPath.read(body, "$.data.rows");
        assertThat(rows).extracting(r -> r.get("proj")).containsExactly(PROJ);
        Map<String, Object> row = rows.get(0);
        assertThat(forecastOf(row).keySet()).doesNotContain("revenueOriginalAmount",
                "revenueConfirmedAmount", "revenueLatestAmount", "revenueDeviationAmount",
                "expectedBalanceAmount", "resultState", "resultStateText");
        assertThat(metricsOf(row, "period").keySet()).doesNotContain("projectReceivable",
                "ourInvoiced", "customerReceived", "customerUnreceived", "dualDiff",
                "projectBalance");
        assertThat(row.keySet()).doesNotContain("customerName");
        assertThat(body).doesNotContain(CUSTOMER_FULL, "3000.00", "1800.00", "1200.00");
        assertThat(JsonPath.<List<String>>read(body, "$.data.hiddenColumns.operatingOverview"))
                .contains("revenueLatestAmount", "expectedBalanceAmount", "projectReceivable",
                        "projectBalance", "customerName");
    }

    private void assertPmDetailHidden(String raw) {
        String body = aiGetOk(raw, AI_DETAIL + "?project=" + PROJ + "&month=2026-11");
        List<Map<String, Object>> rows = JsonPath.read(body, "$.data.rows");
        assertThat(rows).hasSize(1);
        Map<String, Object> row = rows.get(0);
        assertThat(row).containsEntry("customerVisible", false);
        assertThat(row.get("settlement")).isNull();
        assertThat(row.get("invoices")).isNull();
        assertThat(row.get("receivables")).isNull();
        assertThat(body).doesNotContain("\"ar\"", CUSTOMER_FULL, "承接单价");
    }

    private void assertPmOtherProjectForbidden(KeyMaterial key) {
        for (String path : List.of(AI_OVERVIEW + "?month=2026-11&project=" + PROJ_OTHER,
                AI_FORECAST + "?project=" + PROJ_OTHER,
                AI_DETAIL + "?project=" + PROJ_OTHER + "&month=2026-11")) {
            ResponseEntity<String> resp = aiGet(key.raw(), path);
            assertThat(resp.getStatusCode().value()).as(path).isEqualTo(403);
            assertThat(code(resp.getBody())).isEqualTo("AI-0008");
            assertThat(resp.getBody()).doesNotContain(PROJ_OTHER, OTHER_NAME, "2000.00");
            Map<String, Object> audit = lastAudit();
            assertThat(audit).containsEntry("user_id", key.userId())
                    .containsEntry("key_id", key.id())
                    .containsEntry("result_status", "FORBIDDEN")
                    .containsEntry("result_code", "AI-0008");
            assertThat(jsonList(audit.get("biz_codes"))).contains(PROJ_OTHER);
        }
    }

    @Test
    @DisplayName("无关员工与供应商角色立即拒绝; 密钥撤销后立即失效且拦截留审计")
    void unrelatedEmployeeSupplierAndRevokedKeyRejected() {
        baseSession("op_ai_emp", "无关员工", "employee", "[]", 5);
        KeyMaterial empKey = keyFor("op_ai_emp", "无关员工查询");
        assertForbiddenQueries(empKey, "无关员工");
        baseSession("op_ai_sup", "AI供应商角色", "supplier", "[]", 1);
        KeyMaterial supKey = keyFor("op_ai_sup", "供应商角色查询");
        assertForbiddenQueries(supKey, "供应商角色");
        assertRevokedKeyBlocked();
    }

    @Test
    @DisplayName("角色授权实时生效: 首次查询后角色被收回, 下一次调用立即拒绝并留越权审计")
    void roleChangeTakesEffectOnNextCall() {
        operatingFinance("op_ai_fin_live");
        KeyMaterial key = keyFor("op_ai_fin_live", "实时授权密钥");
        assertThat(code(aiGetOk(key.raw(), AI_OVERVIEW + "?month=2026-11"))).isEqualTo("OK");
        jdbc.update("update sys_role set data_scope = 5 where role_key = ?",
                "ledger_op_ai_fin_live");
        jdbc.update("""
                update sys_field_data set data = '{"base":"employee","points":[]}'::jsonb
                where biz_object = 'sysadmin.role'
                  and biz_id in (select id from sys_role where role_key = ?)
                """, "ledger_op_ai_fin_live");
        ResponseEntity<String> resp = aiGet(key.raw(), AI_OVERVIEW + "?month=2026-11");
        assertThat(resp.getStatusCode().value()).isEqualTo(403);
        assertThat(code(resp.getBody())).isEqualTo("AI-0008");
        assertThat((Object) JsonPath.read(resp.getBody(), "$.data")).isNull();
        assertThat(lastAudit()).containsEntry("user_id", key.userId())
                .containsEntry("key_id", key.id())
                .containsEntry("result_status", "FORBIDDEN")
                .containsEntry("result_code", "AI-0008");
    }

    private void assertForbiddenQueries(KeyMaterial key, String label) {
        for (String path : List.of(AI_OVERVIEW + "?month=2026-11",
                AI_FORECAST + "?project=" + PROJ,
                AI_DETAIL + "?project=" + PROJ + "&month=2026-11")) {
            ResponseEntity<String> resp = aiGet(key.raw(), path);
            assertThat(resp.getStatusCode().value()).as(label + " " + path).isEqualTo(403);
            assertThat(code(resp.getBody())).isEqualTo("AI-0008");
            assertThat((Object) JsonPath.read(resp.getBody(), "$.data")).isNull();
            assertThat(resp.getBody()).doesNotContain(PROJ, NAME, CUSTOMER_FULL, "1000.00");
            Map<String, Object> audit = lastAudit();
            assertThat(audit).containsEntry("user_id", key.userId())
                    .containsEntry("key_id", key.id())
                    .containsEntry("result_status", "FORBIDDEN")
                    .containsEntry("result_code", "AI-0008");
        }
    }

    private void assertRevokedKeyBlocked() {
        operatingFinance("op_ai_fin_rev");
        KeyMaterial key = keyFor("op_ai_fin_rev", "将撤销密钥");
        assertThat(code(aiGetOk(key.raw(), AI_OVERVIEW + "?month=2026-11"))).isEqualTo("OK");
        revoke(key);
        ResponseEntity<String> resp = aiGet(key.raw(), AI_OVERVIEW + "?month=2026-11");
        assertThat(resp.getStatusCode().value()).isEqualTo(401);
        assertThat(code(resp.getBody())).isEqualTo("AI-0001");
        assertThat((Object) JsonPath.read(resp.getBody(), "$.data")).isNull();
        Map<String, Object> audit = lastAudit();
        assertThat(audit).containsEntry("user_id", key.userId())
                .containsEntry("key_id", key.id())
                .containsEntry("operation", "auth.key-blocked")
                .containsEntry("result_status", "FORBIDDEN")
                .containsEntry("result_code", "AI-0001");
        assertThat(String.valueOf(audit.get("params"))).contains("revoked");
        long opCount = auditsAll().stream()
                .filter(a -> "operating.overview".equals(a.get("operation"))
                        && "SUCCESS".equals(a.get("result_status"))).count();
        assertThat(opCount).isEqualTo(1L);
    }
}
