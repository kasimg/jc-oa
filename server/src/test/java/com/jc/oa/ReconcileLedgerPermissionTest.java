package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Tag;

/**
 * 项目月度对账台账权限/脱敏与开票主体×打款主体独立汇总验收 (reconcile ticket 08 / T19 + ticket 06 残留):
 * PM 仅见本项目且客户侧金额/客户全称整键不发、下钻不出客户分节、时间线裁客户敏感侧;
 * 财务/商务见全量; 供应商整键不发; 开票主体与打款主体独立筛选/汇总且互不串数.
 */
@SuppressWarnings("unchecked")
@Tag("data-safety") class ReconcileLedgerPermissionTest extends ReconcileLedgerTestSupport {

    @BeforeEach
    void seedBase() {
        insertSup(9101, "台账供应商甲", "张三", "4402****9101");
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        insertSup(9102, "台账供应商乙", "李四", "4402****9102");
        jdbc.update("update sup_contact set phone = '13800009102' where supplier_id = 9102");
    }

    @Test
    void pmScopedAndMaskedAcrossLedgerDetailTimelineAndEntitySummary() {
        seedTwoProjects();
        String pm = baseSession("ledger_pm", PM_NICK, "pm", "[\"act:project.tab.pm\"]", 5);
        String fin = baseSession("ledger_fin", "台账财务", "finance", "[\"act:project.tab.all\"]", 1);
        String biz = baseSession("ledger_biz", "台账商务", "business", "[\"act:project.tab.all\"]", 1);
        String sup = baseSession("ledger_sup", "台账门户供应商", "supplier", "[]", 1);
        assertPmScoped(pm);
        assertFullAndDenied(fin, biz, sup);
    }

    @Test
    void invoicingEntityAndPayerEntityIndependentFiltersAndSummary() {
        seedTwoProjects();
        String fin = baseSession("ledger_fin2", "台账财务二", "finance", "[\"act:project.tab.all\"]", 1);
        assertEntitySummary(fin);
        assertLedgerEntityFilters(fin);
    }

    private void assertPmScoped(String pm) {
        String pmLedger = getAs(pm, LEDGER + "?month=2026-11");
        assertThat(code(pmLedger)).isEqualTo("OK");
        List<Map<String, Object>> pmRows = JsonPath.parse(pmLedger).read("$.data.rows");
        assertThat(pmRows).extracting(r -> r.get("proj")).containsExactly("PRJ-PERM-A");
        Map<String, Object> pmRow = pmRows.get(0);
        assertThat(pmRow.keySet()).doesNotContain("projectReceivable", "ourInvoiced",
                "customerReceived", "customerSettleMinusPaid", "receivedMinusPaid", "dualDiff",
                "projectBalance", "customerName");
        assertThat(pmRow).containsEntry("supplierPayable", "61.00").containsEntry("supplierPaid", "61.00")
                .containsEntry("pendingTotal", "0.00").containsEntry("projectPayable", "61.00")
                .containsEntry("projectUnsettled", "0.00").containsEntry("customerShort", "敏感简称");
        List<String> hidden = JsonPath.parse(pmLedger).read("$.data.hiddenColumns.reconcileLedger");
        assertThat(hidden).contains("projectReceivable", "ourInvoiced", "customerReceived",
                "customerSettleMinusPaid", "receivedMinusPaid", "dualDiff", "projectBalance",
                "customerName");
        assertThat(pmLedger).doesNotContain("137.00", "106.00", "敏感客户全称", "开票主体甲");

        String pmDetailRaw = getAs(pm, DETAIL + "?project=PRJ-PERM-A&month=2026-11");
        assertThat(pmDetailRaw).doesNotContain("137.00", "106.00", "敏感客户全称", "开票主体甲");
        Map<String, Object> pmDetail = detail(pm, "PRJ-PERM-A", "2026-11");
        assertThat(pmDetail).containsEntry("customerVisible", false);
        assertThat(pmDetail.get("settlement")).isNull();
        assertThat(pmDetail.get("invoices")).isNull();
        assertThat(pmDetail.get("receivables")).isNull();
        Map<String, Object> pmRowNested = (Map<String, Object>) pmDetail.get("row");
        assertThat(pmRowNested).doesNotContainKeys("projectReceivable", "ourInvoiced", "customerName");
        Map<String, Object> supplier = (Map<String, Object>) pmDetail.get("supplier");
        assertThat(listOf(supplier.get("applies")).get(0)).containsEntry("amount", "61.00");
        List<Map<String, Object>> pmTimeline = listOf(pmDetail.get("timeline"));
        assertThat(pmTimeline).extracting(r -> r.get("docType"))
                .doesNotContain("customer_settlement", "sales_invoice", "receivable", "receipt");
        assertThat(detailRows(pm, "PRJ-PERM-B", "2026-11")).isEmpty();
        String pmEntityRaw = getAs(pm, ENTITY_SUMMARY + "?month=2026-11");
        assertThat(pmEntityRaw).doesNotContain("106.00", "137.00", "开票主体甲", "南京嘉创");
        Map<String, Object> pmEntity = entitySummary(pm, "?month=2026-11");
        assertThat(listOf(pmEntity.get("byInvoicingEntity"))).isEmpty();
        assertThat(listOf(pmEntity.get("byPayerEntity"))).extracting(r -> r.get("payer"))
                .containsExactly("镇江嘉创");
    }

    private void assertFullAndDenied(String fin, String biz, String sup) {
        for (String session : List.of(fin, biz)) {
            List<Map<String, Object>> rows = ledgerRows(session, "?month=2026-11");
            assertThat(rows).extracting(r -> r.get("proj")).contains("PRJ-PERM-A", "PRJ-PERM-B");
            Map<String, Object> a = ledgerRow(session, "?month=2026-11", "PRJ-PERM-A", "2026-11");
            assertThat(a).containsEntry("projectReceivable", "137.00")
                    .containsEntry("ourInvoiced", "106.00").containsEntry("customerReceived", "106.00")
                    .containsEntry("customerName", "敏感客户全称");
            Map<String, Object> d = detail(session, "PRJ-PERM-A", "2026-11");
            assertThat(d).containsEntry("customerVisible", true);
            assertThat((List<Map<String, Object>>) listOf(d.get("timeline")))
                    .extracting(r -> r.get("docType")).contains("customer_settlement", "sales_invoice");
        }
        for (String path : List.of(LEDGER + "?month=2026-11", DETAIL + "?project=PRJ-PERM-A&month=2026-11",
                ENTITY_SUMMARY + "?month=2026-11")) {
            String body = getAs(sup, path);
            assertThat(code(body)).isEqualTo("OK");
            assertThat((Object) JsonPath.parse(body).read("$.data.rows")).isNull();
            assertThat(body).doesNotContain("137.00", "PRJ-PERM-A");
        }
    }

    private void assertEntitySummary(String fin) {
        Map<String, Object> all = entitySummary(fin, "?month=2026-11");
        List<Map<String, Object>> invs = listOf(all.get("byInvoicingEntity"));
        assertThat(invs).hasSize(2);
        Map<String, Object> invA = invs.stream().filter(r -> "开票主体甲".equals(r.get("entity")))
                .findFirst().orElseThrow();
        assertThat(invA).containsEntry("taxId", "TAX-A").containsEntry("invoiceCount", 1)
                .containsEntry("invoiceAmount", "106.00").containsEntry("linkedAmount", "0.00")
                .containsEntry("receivableAmount", "106.00").containsEntry("receivedAmount", "106.00");
        Map<String, Object> invB = invs.stream().filter(r -> "开票主体乙".equals(r.get("entity")))
                .findFirst().orElseThrow();
        assertThat(invB).containsEntry("invoiceAmount", "212.00").containsEntry("receivedAmount", "212.00");
        List<Map<String, Object>> payers = listOf(all.get("byPayerEntity"));
        assertThat(payers).hasSize(2);
        Map<String, Object> payerA = payers.stream().filter(r -> "镇江嘉创".equals(r.get("payer")))
                .findFirst().orElseThrow();
        assertThat(payerA).containsEntry("settledApplyAmount", "61.00")
                .containsEntry("pendingApplyAmount", "0.00").containsEntry("billCount", 1)
                .containsEntry("billAmount", "61.00").containsEntry("paidInPeriod", "61.00")
                .containsEntry("paidOffAmount", "61.00").containsEntry("billUnpaidBalance", "0.00");
        Map<String, Object> payerB = payers.stream().filter(r -> "南京嘉创".equals(r.get("payer")))
                .findFirst().orElseThrow();
        assertThat(payerB).containsEntry("settledApplyAmount", "80.00").containsEntry("billCount", 0)
                .containsEntry("paidInPeriod", "0.00");
        Map<String, Object> onlyInv = entitySummary(fin, "?month=2026-11&invoicingEntity=开票主体甲");
        assertThat(listOf(onlyInv.get("byInvoicingEntity"))).extracting(r -> r.get("entity"))
                .containsExactly("开票主体甲");
        assertThat(listOf(onlyInv.get("byPayerEntity"))).hasSize(2);
        Map<String, Object> onlyPay = entitySummary(fin, "?month=2026-11&payerEntity=南京嘉创");
        assertThat(listOf(onlyPay.get("byPayerEntity"))).extracting(r -> r.get("payer"))
                .containsExactly("南京嘉创");
        assertThat(listOf(onlyPay.get("byInvoicingEntity"))).hasSize(2);
    }

    private void assertLedgerEntityFilters(String fin) {
        List<Map<String, Object>> byInv = ledgerRows(fin, "?month=2026-11&invoicingEntity=开票主体甲");
        assertThat(byInv).extracting(r -> r.get("proj")).containsExactly("PRJ-PERM-A");
        assertThat(byInv.get(0)).containsEntry("ourInvoiced", "106.00");
        List<Map<String, Object>> byPay = ledgerRows(fin, "?month=2026-11&payerEntity=南京嘉创");
        assertThat(byPay).extracting(r -> r.get("proj")).containsExactly("PRJ-PERM-B");
        assertThat(byPay.get(0)).containsEntry("supplierPayable", "80.00");
        assertThat(ledgerRows(fin, "?month=2026-11&tag=标签甲")).extracting(r -> r.get("proj"))
                .containsExactly("PRJ-PERM-A");
        assertThat(ledgerRows(fin, "?month=2026-11&owner=别人商务")).extracting(r -> r.get("proj"))
                .containsExactly("PRJ-PERM-B");
    }

    private void seedTwoProjects() {
        ledgerProject(9111, "PRJ-PERM-A", "权限项目甲", BIZ_NICK, "1", "[\"标签甲\"]", "行业甲");
        ledgerProjectAs(9112, "PRJ-PERM-B", "权限项目乙", "别家PM", "别人商务", "1", null, null);
        jdbc.update("update cus_customer set name = '敏感客户全称', short_name = '敏感简称', industry = '行业甲' "
                + "where id = 91880001");
        seedProjectA();
        seedProjectB();
    }

    private void seedProjectA() {
        savePeriod(cookie, "PRJ-PERM-A", "2026-11", "2026-11-01", "2026-11-30", lineOf(137));
        Map<String, Object> launched = launchInvoice(cookie, "PRJ-PERM-A", "INV-PERM-A", "2026-11-15",
                "106.00", "100.00", "6.00", "开票主体甲", "TAX-A");
        Map<String, Object> ar = (Map<String, Object>) launched.get("ar");
        confirmPay(cookie, String.valueOf(ar.get("id")), "2026-11-20");
        insertApply(9301, "SA-2611-PERMA", 9101, "台账供应商甲", 9111, "2026-11", 5, 1, "镇江嘉创", 3, "61");
        insertLine(9301, "语音转写", "条", "1", "61", "61", "0");
        insertLedgerBill(9501, "SB-2611-PERMA", 9101, "台账供应商甲", "2026-11", "61", 2, "镇江嘉创", 1);
        insertBillApply(9501, 9301);
        assertThat(code(registerPayment(cookie, "SB-2611-PERMA", "2026-11-20", 61))).isEqualTo("OK");
    }

    private void seedProjectB() {
        savePeriod(cookie, "PRJ-PERM-B", "2026-11", "2026-11-01", "2026-11-30", lineOf(200));
        Map<String, Object> launched = launchInvoice(cookie, "PRJ-PERM-B", "INV-PERM-B", "2026-11-16",
                "212.00", "200.00", "12.00", "开票主体乙", "TAX-B");
        Map<String, Object> ar = (Map<String, Object>) launched.get("ar");
        confirmPay(cookie, String.valueOf(ar.get("id")), "2026-11-21");
        insertApply(9302, "SA-2611-PERMB", 9102, "台账供应商乙", 9112, "2026-11", 5, 1, "镇江嘉创", 3, "80");
        insertLine(9302, "语音转写", "条", "1", "80", "80", "0");
        jdbc.update("update settle_apply set payer_name = '南京嘉创', payer_id = 2 where id = 9302");
    }
}
