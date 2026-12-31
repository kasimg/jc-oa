package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 经营总览/分析权限、范围与脱敏验收 (ticket 08):
 * PM 仅见负责项目行且客户侧金额/收入预估/预计结余/客户全称/供应商实际未付与待归属公共费用整键不发,
 * 执行侧金额可见并出 hiddenColumns; 财务/商务见全量含客户侧; 供应商整键不发; 无项目员工空结果不泄露;
 * 汇总/分析服务端按角色项目范围裁行, 不因汇总或排行泄露他项目金额.
 */
@SuppressWarnings("unchecked")
@Tag("data-safety")
class OperatingPermissionTest extends OperatingTestSupport {

    private static final String A = "PRJ-OP-PERM-A";
    private static final String B = "PRJ-OP-PERM-B";

    @BeforeEach
    void seedBase() {
        insertSup(9101, "权限供应商甲", "张三", "4402****9101");
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        ledgerProjectAs(9111, A, "权限项目甲", PM_NICK, BIZ_NICK, "1", null, null);
        ledgerProjectAs(9112, B, "权限项目乙", "别家PM", "别人商务", "1", null, null);
        jdbc.update("update cus_customer set name = '敏感客户全称', short_name = '敏感简称' "
                + "where id = 91880001");
        assertOk(savePeriod(cookie, A, "2026-11", "2026-11-01", "2026-11-30", lineOf(1000)));
        assertOk(savePeriod(cookie, B, "2026-11", "2026-11-01", "2026-11-30", lineOf(2000)));
        seedSettledApply(9301, "SA-2611-PERA", 9101, "权限供应商甲", 9111, "2026-11", "400");
        seedSettledApply(9302, "SA-2611-PERB", 9101, "权限供应商甲", 9112, "2026-11", "300");
        assertOk(setOriginal(A, "revenue", "2000", "收入预算"));
        assertOk(setOriginal(A, "expense", "500", "成本预算"));
        assertOk(adjustRemaining(A, "revenue", "1000", "剩余收入"));
        assertOk(adjustRemaining(A, "expense", "100", "剩余成本"));
        String fin = financeSession("op_perm_seed_fin");
        createExpense(fin, Map.of("kind", "public", "attributionMonth", "2026-11",
                "occurredOn", "2026-11-17", "amount", "2000", "remark", "总部公共费用"));
    }

    @Test
    void pmScopedAndMaskedOnOverviewSummaryAndAnalysis() {
        String pm = baseSession("op_perm_pm", PM_NICK, "pm", "[\"act:project.tab.pm\"]", 5);
        String raw = getAs(pm, OVERVIEW + "?month=2026-11");
        assertThat(code(raw)).isEqualTo("OK");
        List<Map<String, Object>> rows = JsonPath.parse(raw).read("$.data.rows");
        assertThat(rows).extracting(r -> r.get("proj")).containsExactly(A);
        Map<String, Object> row = rows.get(0);
        assertThat(metricsOf(row, "period")).containsEntry("supplierPayable", "400.00")
                .containsEntry("supplierPaid", "0.00").containsEntry("otherPayable", "0.00")
                .containsEntry("projectPayable", "400.00").containsEntry("projectUnsettled", "400.00");
        assertThat(forecastOf(row)).containsEntry("expenseLatestAmount", "500.00")
                .containsEntry("expenseOriginalAmount", "500.00");
        assertPmHidden(raw, row, forecastOf(row), metricsOf(row, "period"));
        assertThat(JsonPath.parse(raw).read("$.data.hiddenColumns.operatingOverview", List.class))
                .contains("revenueLatestAmount", "expectedBalanceAmount", "projectReceivable",
                        "projectBalance", "customerReceived", "customerName", "supplierPaidCash",
                        "supplierActualUnpaid", "publicExpenseAmount");
        assertThat(overviewRows(pm, "?month=2026-11&project=" + B)).isEmpty();

        String sumRaw = getAs(pm, SUMMARY + "?month=2026-11");
        assertPmSummaryHidden(sumRaw);

        String anaRaw = getAs(pm, ANALYSIS + "?view=projectPnl&month=2026-11");
        assertPmAnalysisHidden(anaRaw);
        List<Map<String, Object>> owners = analysisRows(pm,
                "?view=projectPnl&dimension=owner&month=2026-11");
        assertThat(owners).extracting(r -> r.get("dimKey")).containsExactly(BIZ_NICK);
    }

    private void assertPmSummaryHidden(String sumRaw) {
        Map<String, Object> sum = JsonPath.parse(sumRaw).read("$.data.rows");
        assertThat(metricsOf(sum, "period")).containsEntry("supplierPayable", "400.00");
        assertThat(metricsOf(sum, "period").keySet()).doesNotContain("projectReceivable",
                "projectBalance", "dualDiff", "customerReceived");
        assertThat(forecastOf(sum).keySet()).doesNotContain("revenueLatestAmount",
                "expectedBalanceAmount", "resultState");
        assertThat(sum.keySet()).doesNotContain("supplierPaidCash", "supplierActualUnpaid",
                "pendingExpenseAmount", "publicExpenseAmount");
        assertThat(sumRaw).doesNotContain("1000.00", "2000.00", "1500.00", "敏感客户全称", "1500");
    }

    private void assertPmAnalysisHidden(String anaRaw) {
        List<Map<String, Object>> ana = JsonPath.parse(anaRaw).read("$.data.rows");
        assertThat(ana).extracting(r -> r.get("proj")).containsExactly(A);
        assertThat(metricsOf(ana.get(0), "current")).containsEntry("supplierPayable", "400.00");
        assertThat(metricsOf(ana.get(0), "current").keySet()).doesNotContain("projectReceivable",
                "projectBalance", "supplierActualUnpaid", "supplierPaidCash");
        assertThat(ana.get(0).keySet()).doesNotContain("customerName");
        assertThat(anaRaw).doesNotContain("1000.00", "2000.00", "1500.00", "敏感客户全称");
        assertThat(JsonPath.parse(anaRaw).read("$.data.hiddenColumns.operatingAnalysis", List.class))
                .contains("revenueLatestAmount", "projectReceivable", "projectBalance",
                        "supplierPaidCash", "supplierActualUnpaid", "customerName");
    }

    private void assertPmHidden(String raw, Map<String, Object> row, Map<String, Object> forecast,
            Map<String, Object> metrics) {
        assertThat(row.keySet()).doesNotContain("customerName");
        assertThat(forecast.keySet()).doesNotContain("revenueLatestAmount", "revenueOriginalAmount",
                "expectedBalanceAmount", "resultState", "resultStateText");
        assertThat(metrics.keySet()).doesNotContain("projectReceivable", "ourInvoiced",
                "customerReceived", "customerUnreceived", "dualDiff", "projectBalance");
        assertThat(raw).doesNotContain("1000.00", "2000.00", "1500.00", "敏感客户全称");
    }

    @Test
    void financeBusinessSeeFullAndSupplierDeniedAndEmployeeEmpty() {
        String fin = operatingFinance("op_perm_fin");
        String biz = baseSession("op_perm_biz", "经营商务", "business", "[\"act:project.tab.all\"]", 1);
        String sup = baseSession("op_perm_sup", "门户供应商", "supplier", "[]", 1);
        String emp = baseSession("op_perm_emp", "无关员工", "employee", "[]", 5);
        assertFull(fin);
        assertFull(biz);
        assertDenied(sup);
        assertEmployeeEmpty(emp);
    }

    private void assertFull(String session) {
        Map<String, Object> a = overviewRow(session, "month=2026-11", A);
        assertThat(a).containsEntry("customerName", "敏感客户全称")
                .containsEntry("customerShort", "敏感简称");
        assertThat(forecastOf(a)).containsEntry("revenueLatestAmount", "2000.00")
                .containsEntry("expectedBalanceAmount", "1500.00")
                .containsEntry("expenseLatestAmount", "500.00");
        assertThat(metricsOf(a, "period")).containsEntry("projectReceivable", "1000.00")
                .containsEntry("dualDiff", "600.00").containsEntry("projectBalance", "600.00");
        Map<String, Object> sum = summaryOf(session, "month=2026-11");
        assertThat(metricsOf(sum, "period")).containsEntry("projectReceivable", "3000.00")
                .containsEntry("supplierPayable", "700.00").containsEntry("projectBalance", "2300.00");
        assertThat(sum).containsEntry("supplierActualUnpaid", "700.00")
                .containsEntry("publicExpenseAmount", "2000.00");
        assertThat(analysisRows(session, "?view=projectPnl&month=2026-11"))
                .extracting(r -> r.get("proj")).contains(A, B);
    }

    private void assertDenied(String sup) {
        for (String path : List.of(OVERVIEW + "?month=2026-11", SUMMARY + "?month=2026-11",
                ANALYSIS + "?view=projectPnl&month=2026-11")) {
            String body = getAs(sup, path);
            assertThat(code(body)).isEqualTo("OK");
            assertThat((Object) JsonPath.parse(body).read("$.data.rows")).isNull();
            assertThat(body).doesNotContain(A, B, "1000.00", "敏感客户全称");
        }
    }

    private void assertEmployeeEmpty(String emp) {
        assertThat(overviewRows(emp, "?month=2026-11")).isEmpty();
        String sumRaw = getAs(emp, SUMMARY + "?month=2026-11");
        assertThat(sumRaw).doesNotContain("1000.00", "2000.00", "敏感客户全称", "PRJ-OP-PERM");
        assertThat(analysisRows(emp, "?view=projectPnl&month=2026-11")).isEmpty();
        assertThat(analysisRows(emp, "?view=abnormal&month=2026-11")).isEmpty();
    }
}
