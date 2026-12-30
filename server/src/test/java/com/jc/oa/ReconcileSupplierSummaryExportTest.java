package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * T12 供应商实际未付余额三组成只在供应商维度汇总验收 (ticket 09):
 * 未成单 30 + 已形成整单未付 50 + 部分付款剩余 60 = 140; 挂单前后实际未付不变组成变化;
 * 项目明细与项目未付清结算金额 (180) 不混入 140, 也不按比例拆分; 供应商汇总支持期间/项目/客户筛选.
 */
class ReconcileSupplierSummaryExportTest extends ReconcileExportTestSupport {

    @BeforeEach
    void seed() {
        insertSup(9101, "余额供应商", "张三", "4402****9101");
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        ledgerProject(9121, "PRJ-T12", "T12余额项目", BIZ_NICK);
        jdbc.update("update cus_customer set name = '余额客户', short_name = '余额简称', industry = '数据标注' "
                + "where id = 91880001");
        insertApply(9311, "SA-2612-U30", 9101, "余额供应商", 9121, "2026-11", 5, 1, "镇江嘉创", 3, "30");
        insertLine(9311, "语音转写", "条", "1", "30", "30", "0");
        insertApply(9312, "SA-2612-U50", 9101, "余额供应商", 9121, "2026-11", 5, 1, "镇江嘉创", 3, "50");
        insertLine(9312, "语音转写", "条", "1", "50", "50", "0");
        insertApply(9313, "SA-2612-U100", 9101, "余额供应商", 9121, "2026-11", 5, 1, "镇江嘉创", 3, "100");
        insertLine(9313, "语音转写", "条", "1", "100", "100", "0");
        insertLedgerBill(9511, "SB-2611-U50", 9101, "余额供应商", "2026-11", "50", 2, "镇江嘉创", 1);
        insertBillApply(9511, 9312);
        insertLedgerBill(9512, "SB-2611-U100", 9101, "余额供应商", "2026-11", "100", 8, "镇江嘉创", 1, true);
        jdbc.update("update settle_bill set paid_amount = 40 where id = 9512");
        insertLedgerBillPayment(9512, "2026-12-05", "40", "首笔", null);
        insertBillApply(9512, 9313);
    }

    @Test
    void supplierUnpaidCompositionOnlyInSupplierDimensionAndStableAcrossLinking() throws Exception {
        assertBalances("?month=2026-12", "30.00", "50.00", "110.00");
        Map<String, Object> period = Map.of("from", "2026-11", "to", "2026-12");
        try (XSSFWorkbook wb = workbook(exportOk(cookie, period))) {
            Sheet supplier = wb.getSheet(SHEET_SUPPLIER);
            int supRow = findRow(supplier, "供应商", "余额供应商");
            assertThat(num(supplier, supRow, "供应商实际未付余额")).isCloseTo(140.00, within(0.001));
            assertThat(num(supplier, supRow, "未成单已结算申请")).isCloseTo(30.00, within(0.001));
            assertThat(num(supplier, supRow, "已成单未打款")).isCloseTo(50.00, within(0.001));
            assertThat(num(supplier, supRow, "部分付款剩余")).isCloseTo(60.00, within(0.001));
            Sheet project = wb.getSheet(SHEET_PROJECT);
            assertThat(headers(project)).doesNotContain("供应商实际未付余额", "未成单已结算申请",
                    "已成单未打款", "部分付款剩余");
            int projRow = rowOf(project, "项目编号", "PRJ-T12");
            assertThat(num(project, projRow, "项目未付清结算金额")).isCloseTo(180.00, within(0.001));
            assertThat(num(project, projRow, "供应商应付")).isCloseTo(180.00, within(0.001));
            assertThat(num(project, projRow, "供应商实付(项目口径)")).isCloseTo(0.00, within(0.001));
            assertThat(num(project, project.getLastRowNum(), "项目未付清结算金额"))
                    .isCloseTo(180.00, within(0.001));
            assertThat(sheetText(project)).doesNotContain("140.00", "未成单已结算申请", "部分付款剩余");
            assertThat(sheetText(wb.getSheet(SHEET_CUSTOMER))).doesNotContain("140.00", "供应商实际未付余额");
        }

        // 未成单 30 挂单: 实际未付仍 140, 未成单与已成单组成变化, 项目未付清不变
        insertLedgerBill(9513, "SB-2612-U30", 9101, "余额供应商", "2026-12", "30", 6, "镇江嘉创", 1);
        insertBillApply(9513, 9311);
        assertBalances("?month=2026-12", "0.00", "80.00", "140.00");
        try (XSSFWorkbook wb = workbook(exportOk(cookie, period))) {
            Sheet supplier = wb.getSheet(SHEET_SUPPLIER);
            int supRow = findRow(supplier, "供应商", "余额供应商");
            assertThat(num(supplier, supRow, "供应商实际未付余额")).isCloseTo(140.00, within(0.001));
            assertThat(num(supplier, supRow, "未成单已结算申请")).isCloseTo(0.00, within(0.001));
            assertThat(num(supplier, supRow, "已成单未打款")).isCloseTo(80.00, within(0.001));
            assertThat(num(supplier, supRow, "部分付款剩余")).isCloseTo(60.00, within(0.001));
            Sheet project = wb.getSheet(SHEET_PROJECT);
            assertThat(num(project, rowOf(project, "项目编号", "PRJ-T12"), "项目未付清结算金额"))
                    .isCloseTo(180.00, within(0.001));
        }
    }

    @Test
    void supplierSummaryPeriodPaymentAndComponentsFollowActualFormedDateInExport() throws Exception {
        insertSup(9102, "导出余额供应商", "李四", "4402****9102");
        ledgerProject(9122, "PRJ-CUT", "期末口径项目", BIZ_NICK);
        insertApply(9321, "SA-2612-CUT", 9102, "导出余额供应商", 9122, "2026-11", 5, 1,
                "镇江嘉创", 3, "100");
        insertLine(9321, "语音转写", "条", "1", "100", "100", "0");
        insertLedgerBill(9521, "SB-2612-CUT", 9102, "导出余额供应商", "2026-12", "100", 2,
                "镇江嘉创", 1);
        jdbc.update("update settle_bill set created_at = ?::timestamptz where id = 9521",
                "2026-11-20 10:00:00+08");
        jdbc.update("update settle_bill set paid_amount = 30 where id = 9521");
        insertLedgerBillPayment(9521, "2026-11-25", "30", "提前付款", null);
        insertBillApply(9521, 9321);

        List<Map<String, Object>> page = supplierBalances(cookie, "?month=2026-11&supplier=S-9102");
        assertThat(page).singleElement().satisfies(r -> assertThat(r)
                .containsEntry("settledTotal", "100.00").containsEntry("paidInPeriod", "30.00")
                .containsEntry("unbilledSettled", "0.00").containsEntry("formedUnpaid", "0.00")
                .containsEntry("partialRemaining", "70.00")
                .containsEntry("actualUnpaidBalance", "70.00"));
        try (XSSFWorkbook wb = workbook(exportOk(cookie, Map.of("month", "2026-11")))) {
            Sheet supplier = wb.getSheet(SHEET_SUPPLIER);
            int row = findRow(supplier, "供应商", "导出余额供应商");
            assertThat(num(supplier, row, "已结算申请金额")).isCloseTo(100.00, within(0.001));
            assertThat(num(supplier, row, "本期实际付款")).isCloseTo(30.00, within(0.001));
            assertThat(num(supplier, row, "未成单已结算申请")).isCloseTo(0.00, within(0.001));
            assertThat(num(supplier, row, "已成单未打款")).isCloseTo(0.00, within(0.001));
            assertThat(num(supplier, row, "部分付款剩余")).isCloseTo(70.00, within(0.001));
            assertThat(num(supplier, row, "供应商实际未付余额")).isCloseTo(70.00, within(0.001));
        }
    }

    @Test
    void exportSupplierSheetHonorsPayerFilterAndIntegerProjectCount() throws Exception {
        insertSup(9102, "打款主体供应商乙", "李四", "4402****9102");
        jdbc.update("update sup_contact set phone = '13800009102' where supplier_id = 9102");
        ledgerProject(9122, "PRJ-PAY", "打款主体项目", BIZ_NICK);
        insertApply(9322, "SA-2612-PAY", 9102, "打款主体供应商乙", 9122, "2026-11", 5, 1,
                "毕节嘉创", 3, "20");
        insertLine(9322, "语音转写", "条", "1", "20", "20", "0");
        try (XSSFWorkbook wb = workbook(exportOk(cookie,
                Map.of("month", "2026-11", "payerEntity", "毕节嘉创")))) {
            Sheet supplier = wb.getSheet(SHEET_SUPPLIER);
            assertThat(sheetText(supplier)).contains("打款主体供应商乙").doesNotContain("余额供应商");
            assertThat(num(supplier, findRow(supplier, "供应商", "打款主体供应商乙"),
                    "已结算申请金额")).isCloseTo(20.00, within(0.001));
        }
        try (XSSFWorkbook wb = workbook(exportOk(cookie, Map.of("month", "2026-11")))) {
            Sheet customer = wb.getSheet(SHEET_CUSTOMER);
            int row = findRow(customer, "客户", "余额客户");
            Cell count = customer.getRow(row).getCell(col(customer, "项目数"));
            assertThat(count.getCellStyle().getDataFormatString()).isEqualTo("0");
            assertThat(cellText(count)).isEqualTo("2");
            int total = customer.getLastRowNum();
            assertThat(str(customer, total, "项目数")).matches("\\d+");
        }
    }

    private void assertBalances(String query, String unbilled, String formed, String billUnpaid) {
        Map<String, Object> all = supplierBalances(cookie, query).get(0);
        assertThat(all).containsEntry("actualUnpaidBalance", "140.00")
                .containsEntry("unbilledSettled", unbilled).containsEntry("formedUnpaid", formed)
                .containsEntry("partialRemaining", "60.00").containsEntry("billUnpaidBalance", billUnpaid)
                .containsEntry("settledTotal", "180.00").containsEntry("paidInPeriod", "40.00");
        // 项目筛选: 命中本项目; 客户筛选: 按项目所属客户; 不存在的项目/客户返回空
        assertThat(supplierBalances(cookie, "?month=2026-12&project=PRJ-T12")).hasSize(1);
        assertThat(supplierBalances(cookie, "?month=2026-12&project=PRJ-NONE")).isEmpty();
        assertThat(supplierBalances(cookie, "?month=2026-12&customer=余额客户")).hasSize(1);
        assertThat(supplierBalances(cookie, "?month=2026-12&customer=不存在的客户")).isEmpty();
        List<Map<String, Object>> rows = supplierBalances(cookie, "?month=2026-12");
        assertThat(rows).hasSize(1);
    }

    private static int findRow(Sheet sheet, String title, String value) {
        int col = col(sheet, title);
        for (int r = 1; r <= sheet.getLastRowNum(); r++) {
            if (value.equals(str(sheet, r, title))) {
                return r;
            }
        }
        throw new AssertionError("sheet " + sheet.getSheetName() + " 找不到 " + title + "=" + value);
    }
}
