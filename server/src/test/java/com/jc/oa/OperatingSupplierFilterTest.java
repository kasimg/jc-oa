package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 经营看板供应商/核算状态筛选透传验收 (ticket 09 review):
 * 供应商筛选作用于总览/汇总/分析项目行与供应商应付/实付/未付清, 不只作用于供应商维度聚合;
 * 无供应商筛选保持原有全量口径; 下钻台账同样支持供应商与经营核算状态筛选.
 */
@SuppressWarnings("unchecked")
class OperatingSupplierFilterTest extends OperatingTestSupport {

    private static final String PROJ_A = "PRJ-OP-SUPF-A";
    private static final String PROJ_B = "PRJ-OP-SUPF-B";

    @BeforeEach
    void seedBase() {
        insertSup(9101, "筛选供应商甲", "张三", "4402****9101");
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        insertSup(9102, "筛选供应商乙", "李四", "4402****9102");
        jdbc.update("update sup_contact set phone = '13800009102' where supplier_id = 9102");
        ledgerProjectAs(9111, PROJ_A, "筛选项目甲", PM_NICK, BIZ_NICK, "1", null, "数据标注");
        ledgerProjectAs(9112, PROJ_B, "筛选项目乙", PM_NICK, BIZ_NICK, "1", null, "数据标注");
        assertOk(savePeriod(cookie, PROJ_A, "2026-11", "2026-11-01", "2026-11-30", lineOf(1000)));
        assertOk(savePeriod(cookie, PROJ_B, "2026-11", "2026-11-01", "2026-11-30", lineOf(2000)));
        seedSettledApply(9301, "SA-2611-SFA1", 9101, "筛选供应商甲", 9111, "2026-11", "400");
        seedSettledApply(9302, "SA-2611-SFA2", 9101, "筛选供应商甲", 9111, "2026-11", "100");
        seedSettledApply(9303, "SA-2611-SFB1", 9102, "筛选供应商乙", 9111, "2026-11", "200");
        seedSettledApply(9304, "SA-2611-SFB2", 9102, "筛选供应商乙", 9112, "2026-11", "300");
        insertLedgerBill(9501, "SB-2611-SFA1", 9101, "筛选供应商甲", "2026-11", "400", 2,
                "镇江嘉创", 1);
        insertBillApply(9501, 9301);
        insertLedgerBillPayment(9501, "2026-11-20", "400", "全款", null);
        jdbc.update("update settle_bill set status = 3, paid_amount = 400, paid_at = now() "
                + "where id = 9501");
        assertOk(setOriginal(PROJ_A, "revenue", "3000", "收入预算"));
        assertOk(setOriginal(PROJ_B, "revenue", "4000", "收入预算"));
        jdbc.update("update prj_project set status = 2 where id = 9112");
        assertOk(confirmItem(PROJ_B, "revenue", "收入已确认"));
        assertOk(confirmItem(PROJ_B, "supplier_cost", "成本已确认"));
        assertOk(confirmItem(PROJ_B, "other_expense", "无其他费用"));
    }

    @Test
    void supplierFilterAppliesToOverviewSummaryAnalysisAndLedgerRows() {
        assertNoSupplierBaseline();
        assertSupplierA();
        assertSupplierB();
        assertLedgerSupplierA();
    }

    private void assertNoSupplierBaseline() {
        Map<String, Object> allA = overviewRow(cookie, "month=2026-11", PROJ_A);
        assertThat(metricsOf(allA, "period")).containsEntry("supplierPayable", "700.00")
                .containsEntry("supplierPaid", "400.00").containsEntry("projectUnsettled", "300.00");
        Map<String, Object> allSum = summaryOf(cookie, "month=2026-11");
        assertThat(allSum).containsEntry("projectCount", 2);
        assertThat(metricsOf(allSum, "period")).containsEntry("supplierPayable", "1000.00")
                .containsEntry("supplierPaid", "400.00").containsEntry("projectUnsettled", "600.00");
    }

    private void assertSupplierA() {
        List<Map<String, Object>> ov = overviewRows(cookie, "month=2026-11&supplier=S-9101");
        assertThat(ov).extracting(r -> r.get("proj")).containsExactly(PROJ_A);
        assertThat(metricsOf(ov.get(0), "period")).containsEntry("supplierPayable", "500.00")
                .containsEntry("supplierPaid", "400.00").containsEntry("projectUnsettled", "100.00");
        Map<String, Object> sum = summaryOf(cookie, "month=2026-11&supplier=S-9101");
        assertThat(sum).containsEntry("projectCount", 1)
                .containsEntry("supplierPaidCash", "400.00")
                .containsEntry("supplierActualUnpaid", "100.00");
        assertThat(metricsOf(sum, "period")).containsEntry("supplierPayable", "500.00")
                .containsEntry("supplierPaid", "400.00").containsEntry("projectUnsettled", "100.00");
        Map<String, Object> pnl = analysisRow(cookie,
                "view=projectPnl&dimension=project&month=2026-11&supplier=S-9101", PROJ_A);
        assertThat(metricsOf(pnl, "current")).containsEntry("supplierPayable", "500.00")
                .containsEntry("supplierPaid", "400.00").containsEntry("projectUnsettled", "100.00");
        List<Map<String, Object>> pnlRows = analysisRows(cookie,
                "view=projectPnl&dimension=project&month=2026-11&supplier=S-9101");
        assertThat(pnlRows).extracting(r -> r.get("proj")).containsExactly(PROJ_A);
        List<Map<String, Object>> supplierRows = analysisRows(cookie,
                "view=supplierSpend&dimension=supplier&month=2026-11&supplier=S-9101");
        assertThat(supplierRows).extracting(r -> r.get("dimKey")).containsExactly("S-9101");
        assertThat(metricsOf(supplierRows.get(0), "current"))
                .containsEntry("supplierPayable", "500.00")
                .containsEntry("supplierPaid", "400.00")
                .containsEntry("supplierActualUnpaid", "100.00");
    }

    private void assertSupplierB() {
        List<Map<String, Object>> ovB = overviewRows(cookie, "month=2026-11&supplier=S-9102");
        assertThat(ovB).extracting(r -> r.get("proj")).containsExactlyInAnyOrder(PROJ_A, PROJ_B);
        Map<String, Object> aB = ovB.stream().filter(r -> PROJ_A.equals(r.get("proj")))
                .findFirst().orElseThrow();
        assertThat(metricsOf(aB, "period")).containsEntry("supplierPayable", "200.00")
                .containsEntry("supplierPaid", "0.00").containsEntry("projectUnsettled", "200.00");
    }

    private void assertLedgerSupplierA() {
        List<Map<String, Object>> ledger = ledgerRows(cookie, "?month=2026-11&supplier=S-9101");
        assertThat(ledger).extracting(r -> r.get("proj")).containsExactly(PROJ_A);
        assertThat(ledger.get(0)).containsEntry("supplierPayable", "500.00")
                .containsEntry("supplierPaid", "400.00").containsEntry("projectUnsettled", "100.00");
    }

    @Test
    void accountingStateFilterAppliesToReconcileLedgerForDrill() {
        List<Map<String, Object>> running = ledgerRows(cookie,
                "?month=2026-11&accountingState=running");
        assertThat(running).extracting(r -> r.get("proj")).containsExactly(PROJ_A);
        List<Map<String, Object>> completed = ledgerRows(cookie,
                "?month=2026-11&accountingState=completed");
        assertThat(completed).extracting(r -> r.get("proj")).containsExactly(PROJ_B);
        String bad = getAs(cookie, "/api/reconcileLedger?month=2026-11&accountingState=unknown");
        assertThat(code(bad)).isEqualTo("STL-0005");
    }
}
