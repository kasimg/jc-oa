package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 对账看板导出与口径验收 (reconcile ticket 09 / T11/T12):
 * 导出与页面台账同筛选同金额 (可见项目/逐行发生额/期末余额/合计); 月度趋势跨月发生额累加、余额取期末;
 * 客户汇总与项目明细不混入供应商实际未付余额; 供应商汇总三组成 (未成单/已成单未打款/部分付款剩余) 准确且不拆分.
 */
class ReconcileDashboardExportTest extends ReconcileExportTestSupport {

    @BeforeEach
    void seedSuppliers() {
        insertSup(9101, "对账供应商甲", "张三", "4402****9101");
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        insertSup(9102, "对账供应商乙", "李四", "4402****9102");
        jdbc.update("update sup_contact set phone = '13800009102' where supplier_id = 9102");
        jdbc.update("delete from cus_customer where id = 91880002");
        jdbc.update("""
                insert into cus_customer (id, name, code, short_name, status, biz_owners, biz_owner)
                OVERRIDING SYSTEM VALUE values (91880002, '对账客户乙', 'C91880002', '乙简称', 0, '管理员', '管理员')
                """);
    }

    @AfterEach
    void cleanExtraCustomer() {
        jdbc.update("delete from cus_customer where id = 91880002");
    }

    @Test
    void exportMatchesLedgerRowsTotalsAndFiltersAcrossMonths() throws Exception {
        seedCrossMonthScenario();
        Map<String, Object> filters = Map.of("from", "2026-11", "to", "2026-12");
        List<Map<String, Object>> ledger = ledgerRows(cookie, "?from=2026-11&to=2026-12");
        try (XSSFWorkbook wb = workbook(exportOk(cookie, filters))) {
            assertThat(wb.getNumberOfSheets()).isEqualTo(4);
            Sheet project = wb.getSheet(SHEET_PROJECT);
            assertThat(headers(project)).contains("统计月", "项目编号", "客户", "项目应收", "供应商应付",
                    "供应商实付(项目口径)", "项目未付清结算金额")
                    .doesNotContain("供应商实际未付余额", "未成单已结算申请", "已成单未打款", "部分付款剩余");
            assertThat(projectKeys(project)).containsExactlyElementsOf(ledger.stream()
                    .map(r -> r.get("month") + "|" + r.get("proj")).toList());
            for (Map<String, Object> row : ledger) {
                assertProjectRowMatches(project, row);
            }
            int total = project.getLastRowNum();
            assertThat(str(project, total, "统计月")).isEqualTo("合计");
            assertThat(num(project, total, "项目应收")).isCloseTo(160.00, within(0.001));
            assertThat(num(project, total, "供应商应付")).isCloseTo(100.00, within(0.001));
            assertThat(num(project, total, "待结算金额")).isCloseTo(15.00, within(0.001));
            assertThat(num(project, total, "供应商实付(项目口径)")).isCloseTo(100.00, within(0.001));
            // 余额取期末 0 (不是 11 月 100 + 12 月 0 相加)
            assertThat(num(project, total, "项目未付清结算金额")).isCloseTo(0.00, within(0.001));
            assertAssertTrend(wb.getSheet(SHEET_TREND));
            assertCustomerSummary(wb.getSheet(SHEET_CUSTOMER));
            assertSupplierSummary(wb.getSheet(SHEET_SUPPLIER));
        }
        assertFiltersFollowPage(ledger);
    }

    private void seedCrossMonthScenario() {
        ledgerProject(9111, "PRJ-T09-A", "T09项目甲", BIZ_NICK, "1", "[\"长期\"]", "数据标注");
        ledgerProject(9112, "PRJ-T09-B", "T09项目乙", BIZ_NICK, "1", "[\"重点\"]", "采集");
        jdbc.update("update cus_customer set name = '对账客户甲', short_name = '甲简称', industry = '数据标注' "
                + "where id = 91880001");
        jdbc.update("update prj_project set customer_id = 91880002 where id = 9112");
        jdbc.update("update cus_customer set industry = '采集' where id = 91880002");
        savePeriod(cookie, "PRJ-T09-A", "2026-11", "2026-11-01", "2026-11-30", lineOf(100));
        savePeriod(cookie, "PRJ-T09-B", "2026-11", "2026-11-01", "2026-11-30", lineOf(60));
        Map<String, Object> invA = launchInvoice(cookie, "PRJ-T09-A", "INV-T09-A", "2026-11-15",
                "106.00", "100.00", "6.00", "开票主体甲", "TAX-A");
        confirmPay(cookie, String.valueOf(((Map<?, ?>) invA.get("ar")).get("id")), "2026-11-20");
        Map<String, Object> invB = launchInvoiceForCustomer("91880002", cookie, "PRJ-T09-B", "INV-T09-B",
                "2026-11-16", "63.60", "60.00", "3.60", "开票主体乙", "TAX-B");
        confirmPay(cookie, String.valueOf(((Map<?, ?>) invB.get("ar")).get("id")), "2026-11-21");
        insertApply(9301, "SA-2611-T09A", 9101, "对账供应商甲", 9111, "2026-11", 5, 1, "镇江嘉创", 3, "60");
        insertLine(9301, "语音转写", "条", "1", "60", "60", "0");
        insertApply(9303, "SA-2611-T09P", 9101, "对账供应商甲", 9111, "2026-11", 2, 1, "镇江嘉创", 3, "15");
        insertLine(9303, "语音转写", "条", "1", "15", "15", "0");
        insertApply(9302, "SA-2611-T09B", 9101, "对账供应商甲", 9112, "2026-11", 5, 1, "镇江嘉创", 3, "40");
        insertLine(9302, "语音转写", "条", "1", "40", "40", "0");
        insertLedgerBill(9501, "SB-2611-T09", 9101, "对账供应商甲", "2026-11", "100", 2, "镇江嘉创", 1);
        insertBillApply(9501, 9301);
        insertBillApply(9501, 9302);
        insertLedgerBillPayment(9501, "2026-11-28", "30", "首笔", null);
        insertLedgerBillPayment(9501, "2026-12-10", "70", "尾款", null);
        jdbc.update("update settle_bill set status = 3, paid_amount = 100, paid_at = now() where id = 9501");
    }

    private void assertProjectRowMatches(Sheet sheet, Map<String, Object> row) {
        int r = findProjectRow(sheet, String.valueOf(row.get("month")), String.valueOf(row.get("proj")));
        assertThat(str(sheet, r, "项目名称")).isEqualTo(row.get("projectName"));
        assertThat(str(sheet, r, "客户")).isEqualTo(row.get("customerName"));
        assertThat(str(sheet, r, "行业")).isEqualTo(row.get("industry"));
        assertThat(str(sheet, r, "负责人")).isEqualTo(row.get("owner"));
        assertThat(str(sheet, r, "客户结算")).isEqualTo(row.get("customerSettlementState"));
        assertMoney(sheet, r, "项目应收", row.get("projectReceivable"), row.get("customerSettled"));
        assertMoney(sheet, r, "我方开票金额", row.get("ourInvoiced"), true);
        assertMoney(sheet, r, "客户回款", row.get("customerReceived"), true);
        assertMoney(sheet, r, "供应商应付", row.get("supplierPayable"), true);
        assertMoney(sheet, r, "待结算金额", row.get("pendingTotal"), true);
        assertMoney(sheet, r, "供应商实付(项目口径)", row.get("supplierPaid"), true);
        assertMoney(sheet, r, "客户结算减实付", row.get("customerSettleMinusPaid"), row.get("customerSettled"));
        assertMoney(sheet, r, "双侧结算差额", row.get("dualDiff"), row.get("customerSettled"));
        assertMoney(sheet, r, "项目应付", row.get("projectPayable"), true);
        assertMoney(sheet, r, "项目结余", row.get("projectBalance"), row.get("customerSettled"));
        assertMoney(sheet, r, "项目未付清结算金额", row.get("projectUnsettled"), true);
    }

    private void assertMoney(Sheet sheet, int r, String title, Object raw, Object settledObj) {
        if (Boolean.FALSE.equals(settledObj) && raw == null) {
            assertThat(str(sheet, r, title)).as(title).isEqualTo("未结算");
            return;
        }
        assertThat(raw).as(title).isNotNull();
        assertThat(num(sheet, r, title)).as(title).isCloseTo(
                new BigDecimal(String.valueOf(raw)).doubleValue(), within(0.001));
    }

    private void assertAssertTrend(Sheet trend) {
        int nov = findRow(trend, "月份", "2026-11");
        assertThat(num(trend, nov, "项目应收")).isCloseTo(160.00, within(0.001));
        assertThat(num(trend, nov, "我方开票金额")).isCloseTo(169.60, within(0.001));
        assertThat(num(trend, nov, "供应商应付")).isCloseTo(100.00, within(0.001));
        assertThat(num(trend, nov, "供应商实付(项目口径)")).isCloseTo(0.00, within(0.001));
        assertThat(num(trend, nov, "项目未付清结算金额")).isCloseTo(100.00, within(0.001));
        int dec = findRow(trend, "月份", "2026-12");
        assertThat(str(trend, dec, "项目应收")).isEqualTo("未结算");
        assertThat(num(trend, dec, "供应商实付(项目口径)")).isCloseTo(100.00, within(0.001));
        assertThat(num(trend, dec, "项目未付清结算金额")).isCloseTo(0.00, within(0.001));
        int total = trend.getLastRowNum();
        assertThat(str(trend, total, "月份")).isEqualTo("合计");
        assertThat(num(trend, total, "项目应收")).isCloseTo(160.00, within(0.001));
        assertThat(num(trend, total, "供应商实付(项目口径)")).isCloseTo(100.00, within(0.001));
        assertThat(num(trend, total, "项目未付清结算金额")).isCloseTo(0.00, within(0.001));
    }

    private void assertCustomerSummary(Sheet sheet) {
        assertThat(headers(sheet)).contains("客户", "项目数", "项目应收", "供应商实付(项目口径)", "项目未付清结算金额")
                .doesNotContain("供应商实际未付余额");
        int b = findRow(sheet, "客户", "对账客户乙");
        int a = findRow(sheet, "客户", "对账客户甲");
        for (int r = 1; r <= lastDataRow(sheet, true); r++) {
            assertThat(str(sheet, r, "客户")).isNotBlank();
        }
        assertThat(b).isLessThan(a);
        assertThat(num(sheet, a, "项目应收")).isCloseTo(100.00, within(0.001));
        assertThat(num(sheet, a, "供应商实付(项目口径)")).isCloseTo(60.00, within(0.001));
        assertThat(num(sheet, a, "项目未付清结算金额")).isCloseTo(0.00, within(0.001));
        assertThat(num(sheet, b, "项目应收")).isCloseTo(60.00, within(0.001));
        assertThat(num(sheet, b, "供应商实付(项目口径)")).isCloseTo(40.00, within(0.001));
        int total = sheet.getLastRowNum();
        assertThat(num(sheet, total, "项目数")).isCloseTo(2.0, within(0.001));
        assertThat(num(sheet, total, "项目应收")).isCloseTo(160.00, within(0.001));
        assertThat(num(sheet, total, "供应商实付(项目口径)")).isCloseTo(100.00, within(0.001));
        assertThat(num(sheet, total, "项目未付清结算金额")).isCloseTo(0.00, within(0.001));
    }

    private void assertSupplierSummary(Sheet sheet) {
        assertThat(headers(sheet)).contains("供应商编号", "供应商", "打款主体", "未成单已结算申请",
                "已成单未打款", "部分付款剩余", "供应商实际未付余额");
        int row = findRow(sheet, "供应商", "对账供应商甲");
        assertThat(num(sheet, row, "已结算申请金额")).isCloseTo(100.00, within(0.001));
        assertThat(num(sheet, row, "本期实际付款")).isCloseTo(100.00, within(0.001));
        assertThat(num(sheet, row, "未成单已结算申请")).isCloseTo(0.00, within(0.001));
        assertThat(num(sheet, row, "已成单未打款")).isCloseTo(0.00, within(0.001));
        assertThat(num(sheet, row, "部分付款剩余")).isCloseTo(0.00, within(0.001));
        assertThat(num(sheet, row, "供应商实际未付余额")).isCloseTo(0.00, within(0.001));
    }

    private void assertFiltersFollowPage(List<Map<String, Object>> fullLedger) throws Exception {
        try (XSSFWorkbook wb = workbook(exportOk(cookie, Map.of("month", "2026-11")))) {
            Sheet project = wb.getSheet(SHEET_PROJECT);
            List<Map<String, Object>> nov = ledgerRows(cookie, "?month=2026-11");
            assertThat(projectKeys(project)).containsExactlyElementsOf(nov.stream()
                    .map(r -> r.get("month") + "|" + r.get("proj")).toList());
            // 11 月末: 结算单未付 70 (部分付款剩余), 12 月付清不回写 11 月
            assertThat(num(project, project.getLastRowNum(), "项目未付清结算金额"))
                    .isCloseTo(100.00, within(0.001));
            int supRow = findRow(wb.getSheet(SHEET_SUPPLIER), "供应商", "对账供应商甲");
            assertThat(num(wb.getSheet(SHEET_SUPPLIER), supRow, "供应商实际未付余额"))
                    .isCloseTo(70.00, within(0.001));
            assertThat(num(wb.getSheet(SHEET_SUPPLIER), supRow, "部分付款剩余"))
                    .isCloseTo(70.00, within(0.001));
        }
        try (XSSFWorkbook wb = workbook(exportOk(cookie,
                Map.of("month", "2026-11", "project", "PRJ-T09-B")))) {
            List<Map<String, Object>> onlyB = ledgerRows(cookie, "?month=2026-11&project=PRJ-T09-B");
            assertThat(onlyB).hasSize(1);
            Sheet project = wb.getSheet(SHEET_PROJECT);
            assertThat(projectKeys(project)).containsExactly("2026-11|PRJ-T09-B");
            assertThat(num(project, project.getLastRowNum(), "项目应收")).isCloseTo(60.00, within(0.001));
            assertThat(num(project, project.getLastRowNum(), "项目未付清结算金额")).isCloseTo(40.00, within(0.001));
        }
        try (XSSFWorkbook wb = workbook(exportOk(cookie,
                Map.of("month", "2026-11", "customer", "对账客户甲")))) {
            Sheet project = wb.getSheet(SHEET_PROJECT);
            assertThat(projectKeys(project)).containsExactly("2026-11|PRJ-T09-A");
            assertThat(num(project, project.getLastRowNum(), "项目应收")).isCloseTo(100.00, within(0.001));
            assertThat(fullLedger).hasSize(4);
        }
    }

    private static int findProjectRow(Sheet sheet, String month, String proj) {
        for (int r = 1; r <= lastDataRow(sheet, true); r++) {
            if (month.equals(str(sheet, r, "统计月")) && proj.equals(str(sheet, r, "项目编号"))) {
                return r;
            }
        }
        throw new AssertionError("找不到项目行 " + month + "|" + proj);
    }

    private static int findRow(Sheet sheet, String title, String value) {
        col(sheet, title);
        for (int r = 1; r <= sheet.getLastRowNum(); r++) {
            if (value.equals(str(sheet, r, title))) {
                return r;
            }
        }
        throw new AssertionError("sheet " + sheet.getSheetName() + " 找不到 " + title + "=" + value);
    }
}
