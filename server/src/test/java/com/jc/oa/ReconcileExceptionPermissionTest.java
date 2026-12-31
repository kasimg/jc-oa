package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.trail.dto.TrailActorInput;
import com.jc.oa.common.trail.dto.TrailDocumentInput;
import com.jc.oa.common.trail.dto.TrailStatusInput;
import com.jc.oa.common.trail.service.BizTrailWriteService;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Tag;

/**
 * 跨月对账异常中心权限与脱敏验收 (reconcile ticket 10 / T19):
 * 商务仅见本人负责项目且不可越权确认差异; 仅执行侧权限的 PM 仅见执行侧待办且客户金额/发票/快照
 * 不泄露; 普通员工无项目范围; 供应商整键不发; 详情/说明/快照/时间线同步执行服务端裁行与脱敏。
 */
@SuppressWarnings("unchecked")
@Tag("data-safety") class ReconcileExceptionPermissionTest extends ReconcileExceptionTestSupport {

    private static final String CODE_A = "PRJ-EX-PA";
    private static final String CODE_B = "PRJ-EX-PB";

    @Autowired
    private BizTrailWriteService trailWrite;

    @Test
    void rolesScopeMaskingAndConfirmBoundaryAcrossListDetailAndTimeline() {
        insertSup(9101, "权限供应商甲", "张三", "4402****9101");
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        ledgerProjectAs(9131, CODE_A, "权限项目甲", PM_NICK, "商务甲", "1", null, null);
        ledgerProjectAs(9132, CODE_B, "权限项目乙", "别家PM", "商务乙", "1", null, null);
        Long pa = savePeriodQty(cookie, CODE_A, "2026-11", "2026-11-01", "2026-11-07", 100);
        Long pb = savePeriodQty(cookie, CODE_B, "2026-11", "2026-11-01", "2026-11-07", 200);
        Map<String, Object> invA = launchInv(cookie, CODE_A, "EX-PA-INV", "2026-12-05",
                "99.99", "2027-12-20", List.of(String.valueOf(pa)));
        launchInv(cookie, CODE_B, "EX-PB-INV", "2026-12-05", "199.99", "2027-12-20",
                List.of(String.valueOf(pb)));
        insertApply(9301, "SA-2611-PERA", 9101, "权限供应商甲", 9131, "2026-11", 5, 1,
                "镇江嘉创", 3, "30");
        insertApply(9302, "SA-2611-PERB", 9101, "权限供应商甲", 9132, "2026-11", 5, 1,
                "镇江嘉创", 3, "60");
        String invIdA = String.valueOf(((Map<String, Object>) invA.get("inv")).get("id"));
        String biz = baseSession("ex_biz_perm", "商务甲", "business",
                "[\"act:reconcile.explain\",\"act:project.tab.biz\"]", 1);
        String fin = baseSession("ex_fin_perm", "财务丙", "finance",
                "[\"act:reconcile.explain\",\"act:reconcile.confirm\",\"act:project.tab.all\"]", 1);
        String pm = baseSession("ex_pm_perm", PM_NICK, "pm", "[\"act:project.tab.pm\"]", 5);
        assertBusinessScoped(biz, invIdA);
        assertFinanceConfirmAndPmAndOthers(fin, pm, invIdA);
    }

    private void assertBusinessScoped(String biz, String invIdA) {
        List<Map<String, Object>> rows = exceptionRows(biz, "");
        assertThat(rows).extracting(r -> r.get("proj")).contains(CODE_A).doesNotContain(CODE_B);
        assertThat(rows).extracting(r -> r.get("category")).contains("INVOICE_DIFF",
                "APPLY_UNBILLED", "INVOICE_UNPAID");
        Map<String, Object> row = exceptionRow(biz, "project=" + CODE_A,
                "INVOICE_DIFF", "EX-PA-INV");
        assertThat(row).containsEntry("customerName", "结算兜底客户").containsEntry("diffAmount", "0.01");
        ResponseEntity<String> denied = rawPost(biz, "/api/reconcile/diff-confirm",
                Map.of("invoiceId", invIdA, "basisVersion", 1, "reason", "商务越权确认"));
        assertThat(denied.getStatusCode().value()).isEqualTo(403);
        assertThat(code(denied.getBody())).isEqualTo("AUTH-403");
        String explained = postAs(biz, "/api/reconcile/diff-explain",
                Map.of("invoiceId", invIdA, "note", "商务核对说明"));
        assertThat(code(explained)).as(explained).isEqualTo("OK");
        List<Map<String, Object>> afterExplain = exceptionRows(biz, "project=" + CODE_A);
        assertThat(afterExplain).extracting(r -> r.get("category")).doesNotContain("INVOICE_OVERDUE");
    }

    private void assertFinanceConfirmAndPmAndOthers(String fin, String pm, String invIdA) {
        Map<String, Object> diffA = assertFinanceSeesAndConfirms(fin, invIdA);
        int basis = ((Number) diffA.get("basisVersion")).intValue() + 1;
        assertPmSeesOnlyExecution(pm, diffA);
        assertThat(rawPost(pm, "/api/reconcile/diff-explain",
                Map.of("invoiceId", invIdA, "note", "越权")).getStatusCode().value()).isEqualTo(403);
        assertThat(rawPost(pm, "/api/reconcile/diff-confirm",
                Map.of("invoiceId", invIdA, "basisVersion", basis, "reason", "越权"))
                .getStatusCode().value()).isEqualTo(403);
        assertNoLeakForEmployeeAndSupplier();
    }

    private Map<String, Object> assertFinanceSeesAndConfirms(String fin, String invIdA) {
        List<Map<String, Object>> finRows = exceptionRows(fin, "");
        assertThat(finRows).extracting(r -> r.get("proj")).contains(CODE_A, CODE_B);
        Map<String, Object> diffA = exceptionRow(fin, "project=" + CODE_A,
                "INVOICE_DIFF", "EX-PA-INV");
        int basis = ((Number) diffA.get("basisVersion")).intValue();
        String confirmed = postAs(fin, "/api/reconcile/diff-confirm",
                Map.of("invoiceId", invIdA, "basisVersion", basis, "reason", "财务确认",
                        "conclusion", "接受差异"));
        assertThat(code(confirmed)).as(confirmed).isEqualTo("OK");
        Map<String, Object> finDetail = detailOfKey(fin, keyOf(diffA), "project=" + CODE_A);
        assertThat(finDetail).isNotNull();
        assertThat(listOf(finDetail.get("snapshots"))).hasSize(1);
        assertThat(listOf(finDetail.get("timeline"))).extracting(t -> t.get("kind"))
                .contains("CONFIRM_SNAPSHOT");
        return exceptionRow(fin, "project=" + CODE_A, "INVOICE_DIFF", "EX-PA-INV");
    }

    private void assertPmSeesOnlyExecution(String pm, Map<String, Object> diffA) {
        String pmRaw = getAs(pm, EXCEPTIONS);
        assertThat(code(pmRaw)).isEqualTo("OK");
        List<Map<String, Object>> pmRows = JsonPath.parse(pmRaw).read("$.data.rows", List.class);
        assertThat(pmRows).extracting(r -> r.get("proj")).contains(CODE_A).doesNotContain(CODE_B);
        assertThat(pmRows).extracting(r -> r.get("category")).contains("APPLY_UNBILLED")
                .doesNotContain("INVOICE_DIFF", "INVOICE_PENDING_LINK", "INVOICE_UNPAID",
                        "SETTLE_UNINVOICED", "CUMULATIVE_OVERSPEND");
        assertThat(pmRaw).doesNotContain("EX-PA-INV", "99.99", "100.00", "结算兜底客户");
        List<String> hidden = JsonPath.parse(pmRaw).read("$.data.hiddenColumns.reconcileExceptions");
        assertThat(hidden).contains("invoiceAmount", "linkedAmount", "diffAmount", "receivableAmount",
                "settleAmount", "customerSettledAmount", "overAmount", "snapshots", "customerName");
        Map<String, Object> applyRow = pmRows.stream()
                .filter(r -> "APPLY_UNBILLED".equals(r.get("category"))).findFirst().orElseThrow();
        Map<String, Object> pmDetail = detailOfKey(pm, keyOf(applyRow), "project=" + CODE_A);
        assertThat(pmDetail).isNotNull();
        assertThat(pmDetail.keySet()).doesNotContain("invoiceAmount", "diffAmount", "snapshots");
        assertThat(pmDetail).containsEntry("applyAmount", "30.00");
        assertThat(getAs(pm, EXCEPTION_DETAIL + "?key=" + keyOf(diffA))).doesNotContain("EX-PA-INV",
                "99.99", "财务确认");
    }

    private void assertNoLeakForEmployeeAndSupplier() {
        String emp = baseSession("ex_emp_perm", "普通员工", "employee", "[]", 5);
        String empBody = getAs(emp, EXCEPTIONS);
        assertThat(JsonPath.parse(empBody).read("$.data.rows", List.class)).isEmpty();
        assertThat(empBody).doesNotContain("EX-PA-INV", "99.99", "权限项目甲");
        String supplier = supplierCookie(9101);
        String supBody = getAs(supplier, EXCEPTIONS);
        assertThat(code(supBody)).isEqualTo("OK");
        assertThat((Object) JsonPath.parse(supBody).read("$.data.rows")).isNull();
        assertThat(supBody).doesNotContain("EX-PA-INV", "99.99", "权限项目甲");
    }

    @Test
    void receiptDiffRespectsMoneyPermissionAndBusinessProjectScope() {
        insertSup(9101, "回款权限供应商", "张三", "4402****9101");
        ledgerProjectAs(9151, CODE_A, "回款权限项目甲", PM_NICK, "商务甲", "1", null, null);
        ledgerProjectAs(9152, CODE_B, "回款权限项目乙", "别家PM", "商务乙", "1", null, null);
        String invIdA = paidAndCorrectedInvoice(CODE_A, "EX-RD-A", "88.88", "88.87");
        paidAndCorrectedInvoice(CODE_B, "EX-RD-B", "66.66", "66.65");
        String biz = baseSession("ex_biz_rd", "商务甲", "business", "[\"act:project.tab.biz\"]", 1);
        String fin = baseSession("ex_fin_rd", "财务丁", "finance", "[\"act:project.tab.all\"]", 1);
        String pm = baseSession("ex_pm_rd", PM_NICK, "pm", "[\"act:project.tab.pm\"]", 5);

        Map<String, Object> finRow = exceptionRow(fin,
                "project=" + CODE_A + "&category=RECEIPT_DIFF", "RECEIPT_DIFF", "EX-RD-A");
        assertThat(finRow).containsEntry("invoiceAmount", "88.87")
                .containsEntry("receivableAmount", "88.88").containsEntry("diffAmount", "0.01");
        assertThat(exceptionRows(fin, "category=RECEIPT_DIFF"))
                .extracting(r -> r.get("proj")).contains(CODE_A, CODE_B);

        List<Map<String, Object>> bizRows = exceptionRows(biz, "category=RECEIPT_DIFF");
        assertThat(bizRows).extracting(r -> r.get("proj")).contains(CODE_A).doesNotContain(CODE_B);
        assertThat(bizRows).extracting(r -> r.get("docNo")).doesNotContain("EX-RD-B");

        String pmRaw = getAs(pm, EXCEPTIONS + "?category=RECEIPT_DIFF");
        assertThat(JsonPath.parse(pmRaw).read("$.data.rows", List.class)).isEmpty();
        assertThat(pmRaw).doesNotContain("EX-RD-A", "88.87", "88.88", "回款金额差异");
        assertThat(getAs(pm, EXCEPTION_DETAIL + "?key=RECEIPT_DIFF:" + invIdA))
                .doesNotContain("EX-RD-A", "88.87", "88.88");
        String supplier = supplierCookie(9101);
        String supRaw = getAs(supplier, EXCEPTIONS + "?category=RECEIPT_DIFF");
        assertThat((Object) JsonPath.parse(supRaw).read("$.data.rows")).isNull();
        assertThat(supRaw).doesNotContain("EX-RD-A", "88.87", "88.88", "回款金额差异");
    }

    private String paidAndCorrectedInvoice(String projectCode, String invoiceNo, String amount,
            String corrected) {
        Map<String, Object> launched = launchInv(cookie, projectCode, invoiceNo, "2026-10-05",
                amount, "2026-12-20", null);
        @SuppressWarnings("unchecked")
        Map<String, Object> inv = (Map<String, Object>) launched.get("inv");
        @SuppressWarnings("unchecked")
        Map<String, Object> ar = (Map<String, Object>) launched.get("ar");
        String invId = String.valueOf(inv.get("id"));
        confirmPay(cookie, String.valueOf(ar.get("id")), "2026-11-05");
        String updated = postAs(cookie, "/api/ar/invoice-update",
                Map.of("id", invId, "amount", corrected, "reason", "更正发票金额"));
        assertThat(code(updated)).as(updated).isEqualTo("OK");
        return invId;
    }

    @Test
    void multiProjectBillDetailTimelineAndProjectCodesScopedToVisibleProjects() {
        insertSup(9101, "范围供应商", "张三", "4402****9101");
        ledgerProjectAs(9141, CODE_A, "范围项目甲", PM_NICK, "商务甲", "1", null, null);
        ledgerProjectAs(9142, CODE_B, "范围项目乙", "别家PM", "商务乙", "1", null, null);
        Long periodA = savePeriodQty(cookie, CODE_A, "2026-11", "2026-11-01", "2026-11-30", 30);
        Long periodB = savePeriodQty(cookie, CODE_B, "2026-11", "2026-11-01", "2026-11-30", 60);
        insertApply(9311, "SA-2611-SCOPEA", 9101, "范围供应商", 9141, "2026-11", 5, 1,
                "镇江嘉创", 3, "30");
        insertLine(9311, "语音转写", "条", "1", "30", "30", "0");
        insertApply(9312, "SA-2611-SCOPEB", 9101, "范围供应商", 9142, "2026-11", 5, 1,
                "镇江嘉创", 3, "60");
        insertLine(9312, "语音转写", "条", "1", "60", "60", "0");
        insertLedgerBill(9511, "SB-2611-SCOPE", 9101, "范围供应商", "2026-11", "90", 2,
                "镇江嘉创", 1);
        insertBillApply(9511, 9311);
        insertBillApply(9511, 9312);
        seedExecutionTrail(CODE_A, "SA-2611-SCOPEA", 9141);
        seedExecutionTrail(CODE_B, "SA-2611-SCOPEB", 9142);

        String bizA = baseSession("ex_biz_scope", "商务甲", "business", "[\"act:project.tab.biz\"]", 1);
        String pmA = baseSession("ex_pm_scope", PM_NICK, "pm", "[\"act:project.tab.pm\"]", 5);
        assertScopedExceptionDetail(bizA, "CS-" + periodA, "CS-" + periodB);
        assertScopedExceptionDetail(pmA, "SA-2611-SCOPEA", "SA-2611-SCOPEB");
        assertThat(String.valueOf(detailOfKey(bizA,
                keyOf(exceptionRow(bizA, "", "BILL_UNPAID", "SB-2611-SCOPE")), "")))
                .contains("CS-" + periodA).doesNotContain("CS-" + periodB, CODE_B);
        assertThat(String.valueOf(detailOfKey(pmA,
                keyOf(exceptionRow(pmA, "", "BILL_UNPAID", "SB-2611-SCOPE")), "")))
                .contains("SA-2611-SCOPEA").doesNotContain("SA-2611-SCOPEB", CODE_B);
    }

    private void assertScopedExceptionDetail(String session, String visibleDoc, String hiddenDoc) {
        Map<String, Object> row = exceptionRow(session, "project=" + CODE_A,
                "BILL_UNPAID", "SB-2611-SCOPE");
        assertThat((List<String>) row.get("projectCodes")).containsExactly(CODE_A);
        assertThat(row).containsEntry("proj", "").containsEntry("projectName", "");
        Map<String, Object> detail = detailOfKey(session, keyOf(row), "");
        assertThat(detail).isNotNull();
        List<Map<String, Object>> timeline = listOf(detail.get("timeline"));
        assertThat(timeline).allSatisfy(t ->
                assertThat(t.get("projectCode")).isEqualTo(CODE_A));
        assertThat(String.valueOf(detail)).contains(visibleDoc).doesNotContain(hiddenDoc, CODE_B,
                "范围项目乙");
        assertThat(exceptionRows(session, "project=" + CODE_B)).isEmpty();
        assertThat(exceptionRow(session, "", "BILL_UNPAID", "SB-2611-SCOPE"))
                .satisfies(r -> assertThat((List<String>) r.get("projectCodes"))
                        .containsExactly(CODE_A));
    }

    private void seedExecutionTrail(String code, String docCode, long docId) {
        trailWrite.recordStatusChange(new TrailStatusInput(
                new TrailDocumentInput("settle_apply", docId, docCode, 1, code,
                        code.equals(CODE_A) ? "范围项目甲" : "范围项目乙", "", ""),
                LocalDate.of(2026, 11, 10), "PASS", TrailActorInput.user(7L, "张三"),
                "范围测试", "待财务", "已结算"));
    }
}
