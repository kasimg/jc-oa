package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.Map;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.junit.jupiter.api.Tag;

/**
 * 对账看板导出权限/范围/脱敏验收 (reconcile ticket 09 / T19):
 * 导出端点写点 reconcile.export; 财务全量可见; 仅执行侧权限 PM 只导出本项目且隐藏客户侧列/金额
 * (不进表头/行/合计), 无供应商余额读键时供应商 sheet 无数据; 无点角色写闸 403; 供应商会话服务端拒绝;
 * 隐藏数据 (客户全称/客户侧金额/别家项目/供应商余额) 不得从导出文件任何 sheet 泄露.
 */
@SuppressWarnings("unchecked")
@Tag("data-safety") class ReconcileDashboardPermissionTest extends ReconcileExportTestSupport {

    @BeforeEach
    void seedBase() {
        insertSup(9101, "台账供应商甲", "张三", "4402****9101");
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        insertSup(9102, "台账供应商乙", "李四", "4402****9102");
        jdbc.update("update sup_contact set phone = '13800009102' where supplier_id = 9102");
    }

    @Test
    void exportReusesPointScopeAndFieldMasking() throws Exception {
        seedProjects();
        String fin = baseSession("exp_fin", "导出财务", "finance",
                "[\"act:reconcile.export\",\"act:project.tab.all\",\"act:settle.balance.view\"]", 1);
        String pm = baseSession("exp_pm", PM_NICK, "pm",
                "[\"act:reconcile.export\",\"act:project.tab.pm\"]", 5);
        assertFinanceExport(fin);
        assertPmExport(pm);
        String noPoint = baseSession("exp_nopoint", "无点财务", "finance", "[]", 1);
        assertDenied(noPoint);
        String sup = baseSession("exp_sup", "导出供应商", "supplier",
                "[\"act:reconcile.export\"]", 1);
        ResponseEntity<byte[]> supResp = exportAs(sup, Map.of("month", "2026-11"));
        assertThat(supResp.getStatusCode().value()).as("supplier session HTTP").isEqualTo(200);
        assertThat(new String(supResp.getBody())).as("supplier session code").contains("AUTH-403");
    }

    private void assertFinanceExport(String session) throws Exception {
        try (XSSFWorkbook wb = workbook(exportOk(session, Map.of("month", "2026-11")))) {
            assertThat(wb.getNumberOfSheets()).isEqualTo(4);
            Sheet project = wb.getSheet(SHEET_PROJECT);
            assertThat(headers(project)).contains("客户", "项目应收", "我方开票金额", "客户回款",
                    "客户结算减实付", "回款减实付", "双侧结算差额", "项目结余");
            assertThat(projectKeys(project)).containsExactly("2026-11|PRJ-EXP-A", "2026-11|PRJ-EXP-B");
            int a = rowOf(project, "项目编号", "PRJ-EXP-A");
            assertThat(str(project, a, "客户")).isEqualTo("敏感客户全称");
            assertThat(num(project, a, "项目应收")).isCloseTo(137.00, within(0.001));
            assertThat(num(project, a, "我方开票金额")).isCloseTo(106.00, within(0.001));
            assertThat(num(project, a, "供应商应付")).isCloseTo(61.00, within(0.001));
            assertThat(num(project, a, "项目应付")).isCloseTo(61.00, within(0.001));
            assertThat(num(project, a, "项目未付清结算金额")).isCloseTo(0.00, within(0.001));
            int b = rowOf(project, "项目编号", "PRJ-EXP-B");
            assertThat(str(project, b, "客户")).isEqualTo("敏感客户全称");
            assertThat(num(project, b, "项目应收")).isCloseTo(200.00, within(0.001));
            assertThat(num(project, b, "供应商应付")).isCloseTo(80.00, within(0.001));
            assertThat(num(project, b, "项目未付清结算金额")).isCloseTo(80.00, within(0.001));
            int total = project.getLastRowNum();
            assertThat(str(project, total, "统计月")).isEqualTo("合计");
            assertThat(num(project, total, "项目应收")).isCloseTo(337.00, within(0.001));
            assertThat(num(project, total, "供应商应付")).isCloseTo(141.00, within(0.001));
            assertThat(num(project, total, "项目未付清结算金额")).isCloseTo(80.00, within(0.001));
            assertFinanceCustomerAndSupplier(wb);
        }
    }

    private void assertFinanceCustomerAndSupplier(XSSFWorkbook wb) {
        Sheet customer = wb.getSheet(SHEET_CUSTOMER);
        assertThat(headers(customer)).contains("客户", "项目数", "项目应收")
                .doesNotContain("供应商实际未付余额");
        int cRow = rowOf(customer, "客户", "敏感客户全称");
        assertThat(num(customer, cRow, "项目数")).isCloseTo(2.0, within(0.001));
        assertThat(num(customer, cRow, "项目应收")).isCloseTo(337.00, within(0.001));
        assertThat(num(customer, cRow, "项目未付清结算金额")).isCloseTo(80.00, within(0.001));

        Sheet supplier = wb.getSheet(SHEET_SUPPLIER);
        assertThat(headers(supplier)).contains("供应商", "未成单已结算申请", "已成单未打款",
                "部分付款剩余", "供应商实际未付余额");
        int supA = rowOf(supplier, "供应商", "台账供应商甲");
        assertThat(num(supplier, supA, "供应商实际未付余额")).isCloseTo(0.00, within(0.001));
        int supB = rowOf(supplier, "供应商", "台账供应商乙");
        assertThat(num(supplier, supB, "未成单已结算申请")).isCloseTo(80.00, within(0.001));
        assertThat(num(supplier, supB, "供应商实际未付余额")).isCloseTo(80.00, within(0.001));
        assertThat(num(supplier, supplier.getLastRowNum(), "供应商实际未付余额"))
                .isCloseTo(80.00, within(0.001));
        assertThat(sheetText(wb.getSheet(SHEET_PROJECT))).contains("敏感客户全称", "137.00", "106.00");
    }

    private void assertPmExport(String session) throws Exception {
        try (XSSFWorkbook wb = workbook(exportOk(session, Map.of("month", "2026-11")))) {
            Sheet project = wb.getSheet(SHEET_PROJECT);
            assertThat(headers(project)).contains("统计月", "项目编号", "客户", "供应商应付",
                    "项目应付", "项目未付清结算金额")
                    .doesNotContain("项目应收", "我方开票金额", "客户回款", "客户结算减实付",
                            "回款减实付", "双侧结算差额", "项目结余");
            assertThat(projectKeys(project)).containsExactly("2026-11|PRJ-EXP-A");
            int a = rowOf(project, "项目编号", "PRJ-EXP-A");
            assertThat(str(project, a, "客户")).isEqualTo("敏感简称");
            assertThat(num(project, a, "供应商应付")).isCloseTo(61.00, within(0.001));
            assertThat(num(project, a, "项目应付")).isCloseTo(61.00, within(0.001));
            assertThat(num(project, a, "项目未付清结算金额")).isCloseTo(0.00, within(0.001));
            assertThat(num(project, project.getLastRowNum(), "供应商应付"))
                    .isCloseTo(61.00, within(0.001));
            Sheet customer = wb.getSheet(SHEET_CUSTOMER);
            assertThat(headers(customer)).doesNotContain("项目应收", "我方开票金额", "客户回款",
                    "项目结余", "供应商实际未付余额");
            assertThat(sheetText(customer)).contains("敏感简称").doesNotContain("敏感客户全称");
            Sheet supplier = wb.getSheet(SHEET_SUPPLIER);
            assertThat(supplier.getLastRowNum()).as("PM 无供应商余额读键, 仅表头无数据").isZero();
            assertThat(sheetText(supplier)).doesNotContain("台账供应商甲", "台账供应商乙", "80.00",
                    "61.00");
            assertThat(allText(wb)).doesNotContain("敏感客户全称", "137.00", "106.00", "PRJ-EXP-B",
                    "200.00", "212.00", "别家", "台账供应商甲", "台账供应商乙");
        }
    }

    private void assertDenied(String session) {
        ResponseEntity<byte[]> resp = exportAs(session, Map.of("month", "2026-11"));
        assertThat(resp.getStatusCode().value()).as("无 export 点写闸 403").isEqualTo(403);
        assertThat(new String(resp.getBody())).contains("AUTH-403");
        assertThat(resp.getBody().length > 2 && resp.getBody()[0] == (byte) 'P').isFalse();
    }

    private void seedProjects() {
        ledgerProject(9111, "PRJ-EXP-A", "导出项目甲", BIZ_NICK, "1", "[\"标签甲\"]", "行业甲");
        ledgerProjectAs(9112, "PRJ-EXP-B", "导出项目乙", "别家PM", "别人商务", "1", null, null);
        jdbc.update("update cus_customer set name = '敏感客户全称', short_name = '敏感简称', "
                + "industry = '行业甲' where id = 91880001");
        savePeriod(cookie, "PRJ-EXP-A", "2026-11", "2026-11-01", "2026-11-30", lineOf(137));
        savePeriod(cookie, "PRJ-EXP-B", "2026-11", "2026-11-01", "2026-11-30", lineOf(200));
        confirmInvoice(cookie, "PRJ-EXP-A", "INV-EXP-A", "106.00", "100.00", "6.00",
                "开票主体甲", "TAX-A");
        confirmInvoice(cookie, "PRJ-EXP-B", "INV-EXP-B", "212.00", "200.00", "12.00",
                "开票主体乙", "TAX-B");
        insertApply(9301, "SA-2611-EXPA", 9101, "台账供应商甲", 9111, "2026-11", 5, 1,
                "镇江嘉创", 3, "61");
        insertLine(9301, "语音转写", "条", "1", "61", "61", "0");
        insertLedgerBill(9501, "SB-2611-EXPA", 9101, "台账供应商甲", "2026-11", "61", 2,
                "镇江嘉创", 1);
        insertBillApply(9501, 9301);
        assertThat(code(registerPayment(cookie, "SB-2611-EXPA", "2026-11-20", 61))).isEqualTo("OK");
        insertApply(9302, "SA-2611-EXPB", 9102, "台账供应商乙", 9112, "2026-11", 5, 1,
                "南京嘉创", 3, "80");
        insertLine(9302, "语音转写", "条", "1", "80", "80", "0");
    }

    private void confirmInvoice(String session, String proj, String invoiceNo, String amount,
            String excl, String tax, String seller, String taxId) {
        Map<String, Object> inv = launchInvoice(session, proj, invoiceNo, "2026-11-15",
                amount, excl, tax, seller, taxId);
        confirmPay(session, String.valueOf(((Map<?, ?>) inv.get("ar")).get("id")), "2026-11-20");
    }
}
