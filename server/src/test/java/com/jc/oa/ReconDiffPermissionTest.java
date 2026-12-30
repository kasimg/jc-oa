package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Tag;

/**
 * 逐票对账差异权限与范围验收 (reconcile ticket 07 / T19):
 * 商务仅见权限内项目差异、可填写说明并可更正负责的客户结算, 最终确认被服务端 403 拒绝;
 * 财务按授权确认并查看快照; 仅执行侧权限的 PM/普通员工整行不可见且无金额/快照泄露; 供应商整键不发。
 */
@SuppressWarnings("unchecked")
@Tag("data-safety") class ReconDiffPermissionTest extends ReconDiffTestSupport {

    private static final String CODE_P1 = "PRJ-RCN-P1";
    private static final String CODE_P2 = "PRJ-RCN-P2";

    @Test
    void businessScopedToOwnProjectCanExplainAndCorrectButCannotConfirm() {
        reconProject(9102, CODE_P1, "商务可见项目", 9101L, BIZ_NICK_ROLE, BIZ_NICK_ROLE);
        reconProject(9103, CODE_P2, "别家商务项目", 9102L, "别家商务", "别家商务");
        Long p1 = savePeriodQty(cookie, CODE_P1, "2026-11", "2026-11-01", "2026-11-07", 100);
        Long p2 = savePeriodQty(cookie, CODE_P2, "2026-11", "2026-11-01", "2026-11-07", 200);
        String invId1 = launchId(9101L, CODE_P1, "RCN-P1-INV", "99.99", p1);
        String invId2 = launchId(9102L, CODE_P2, "RCN-P2-INV", "199.99", p2);
        String biz = reconRole("rcn_biz_perm", BIZ_NICK_ROLE, "rcn_biz_perm_rl", "business", 5,
                BUSINESS_ROLE_POINTS);
        assertBusinessScopedAndExplain(biz, invId1);
        assertBusinessCorrectionDeniedConfirmAndOthersOut(biz, invId1, invId2, p1, p2);
        assertFinanceConfirmAndPmSupplierNoLeak(invId1);
    }

    private String launchId(long customerId, String projCode, String invoiceNo, String amount,
            Long periodId) {
        Map<String, Object> inv = launchInvoice(cookie, customerId, projCode, invoiceNo, "2026-12-05",
                amount, List.of(String.valueOf(periodId)));
        return String.valueOf(inv.get("id"));
    }

    private void assertBusinessScopedAndExplain(String biz, String invId1) {
        String body = getAs(biz, DIFFS_URL);
        assertThat(code(body)).isEqualTo("OK");
        List<Map<String, Object>> rows = JsonPath.parse(body).read("$.data.rows", List.class);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0)).containsEntry("invoiceNo", "RCN-P1-INV")
                .containsEntry("proj", CODE_P1).containsEntry("diffAmount", "0.01");
        assertThat(body).doesNotContain("RCN-P2-INV").doesNotContain(CODE_P2)
                .doesNotContain("199.99").doesNotContain("200.00");
        String explained = explain(biz, invId1, "商务核对说明");
        assertThat(code(explained)).as(explained).isEqualTo("OK");
        Map<String, Object> explainedRow = JsonPath.parse(explained).read("$.data", Map.class);
        assertThat(explainedRow).containsEntry("checkStatus", "待确认")
                .containsEntry("progressStatus", "处理中").containsEntry("explainedBy", BIZ_NICK_ROLE);
    }

    private void assertBusinessCorrectionDeniedConfirmAndOthersOut(String biz, String invId1,
            String invId2, Long p1, Long p2) {
        Map<String, Object> afterExplain = diffRow(cookie, invId1);
        int basis = ((Number) afterExplain.get("basisVersion")).intValue();
        ResponseEntity<String> denied = rawPost(biz, CONFIRM_URL, Map.of("invoiceId", invId1,
                "basisVersion", basis, "reason", "商务越权确认"));
        assertThat(denied.getStatusCode().value()).isEqualTo(403);
        assertThat(JsonPath.parse(denied.getBody()).read("$.code", String.class)).isEqualTo("AUTH-403");
        Map<String, Object> stillOpen = diffRow(cookie, invId1);
        assertThat(stillOpen).containsEntry("checkStatus", "待确认").containsEntry("progressStatus", "处理中")
                .containsEntry("confirmedBy", "");
        assertThat((List<Map<String, Object>>) stillOpen.get("snapshots")).isEmpty();
        savePeriodQty(biz, CODE_P1, "2026-11", "2026-11-01", "2026-11-07", 100.01, p1, "商务更正结算");
        Map<String, Object> corrected = diffRow(cookie, invId1);
        assertThat(corrected).containsEntry("checkStatus", "待确认").containsEntry("progressStatus", "待处理")
                .containsEntry("diffAmount", "0.02").containsEntry("linkedAmount", "100.01");
        assertThat((List<Map<String, Object>>) corrected.get("events"))
                .extracting(e -> e.get("note")).contains("商务核对说明");
        String otherSave = savePeriod(biz, CODE_P2, "2026-11", "2026-11-01", "2026-11-07", lineOf(200),
                p2, null, "越权更正");
        assertThat(code(otherSave)).isEqualTo("STL-0041");
        assertThat(diffRow(cookie, invId2)).containsEntry("diffAmount", "0.01");
    }

    private void assertFinanceConfirmAndPmSupplierNoLeak(String invId1) {
        String fin = reconRole("rcn_fin_perm", FIN_NICK_ROLE, "rcn_fin_perm_rl", "finance", 1,
                FINANCE_ROLE_POINTS);
        List<Map<String, Object>> all = diffRows(fin, "");
        assertThat(all).extracting(r -> r.get("invoiceNo")).contains("RCN-P1-INV", "RCN-P2-INV");
        Map<String, Object> finRow = diffRow(fin, invId1);
        int latestBasis = ((Number) finRow.get("basisVersion")).intValue();
        String confirmed = confirmDiff(fin, invId1, latestBasis, "财务确认尾差", "接受差异");
        assertThat(code(confirmed)).as(confirmed).isEqualTo("OK");
        Map<String, Object> after = JsonPath.parse(confirmed).read("$.data");
        assertThat(after).containsEntry("checkStatus", "已确认").containsEntry("progressStatus", "已确认")
                .containsEntry("confirmedBy", FIN_NICK_ROLE).containsEntry("confirmedDiff", "0.02");
        assertThat((List<Map<String, Object>>) after.get("snapshots")).hasSize(1);
        assertPmAndSupplierNoLeak(invId1);
    }

    private void assertPmAndSupplierNoLeak(String invId1) {
        String pm = reconRole("rcn_pm_perm", "对账PM", "rcn_pm_perm_rl", "pm", 1, "[]");
        String pmBody = getAs(pm, DIFFS_URL);
        assertThat(code(pmBody)).isEqualTo("OK");
        List<Map<String, Object>> pmRows = JsonPath.parse(pmBody).read("$.data.rows");
        assertThat(pmRows).isEmpty();
        assertThat(pmBody).doesNotContain("0.02").doesNotContain("RCN-P1-INV")
                .doesNotContain("接受差异").doesNotContain("财务确认尾差").doesNotContain("对账商务甲");
        assertPmForbidden(pm, invId1);
        String emp = reconRole("rcn_emp_perm", "对账员工", "rcn_emp_perm_rl", "employee", 5, "[]");
        String empBody = getAs(emp, DIFFS_URL);
        assertThat(JsonPath.parse(empBody).read("$.data.rows", List.class)).isEmpty();
        assertThat(empBody).doesNotContain("0.02").doesNotContain("RCN-P1-INV");
        assertSupplierDenied();
    }

    private void assertPmForbidden(String pm, String invId1) {
        assertThat(rawPost(pm, EXPLAIN_URL, Map.of("invoiceId", invId1, "note", "越权"))
                .getStatusCode().value()).isEqualTo(403);
        assertThat(rawPost(pm, CONFIRM_URL, Map.of("invoiceId", invId1, "basisVersion", 1,
                "reason", "越权")).getStatusCode().value()).isEqualTo(403);
    }

    private void assertSupplierDenied() {
        insertSup(9101, "对账供应商", "对账供应商联系人", "4402****9101");
        String supplier = supplierCookie(9101);
        String supBody = getAs(supplier, DIFFS_URL);
        assertThat(code(supBody)).isEqualTo("OK");
        assertThat((Object) JsonPath.parse(supBody).read("$.data.rows")).isNull();
        assertThat(supBody).doesNotContain("0.02").doesNotContain("RCN-P1-INV")
                .doesNotContain("接受差异").doesNotContain("客户结算");
    }

    private ResponseEntity<String> rawPost(String session, String path, Object body) {
        return rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), String.class);
    }
}
