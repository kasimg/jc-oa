package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Ticket 06 内部基地成本联动项目对账、总览、看板与经营核算真实库集成测试:
 * 1) 典型算例: 应收 100万 / 供应商应付 60万 / 其他应付 5万 / 内部基地成本 15万 ->
 *    项目应付 65万 / 双侧差额 40万 / 项目结余 20万 / 经营核算已知成本 80万 / 已确认结余 20万;
 * 2) 仅内部基地结算月份正常进月度台账并触发经营核算结算缺失月份;
 * 3) 追加/更正/软删除内部结算明细后实时生效且重算项目快照与留痕, 同源零容差;
 * 4) 对外付款池与供应商实际未付余额不受影响, 现行三项核算完成逻辑不变。
 */
@SuppressWarnings("unchecked")
class BaseOperatingInternalCostProjectReconcileTest extends OperatingTestSupport {

    private static final String PROJECT = "PRJ-OP-INT-06";
    private static final String PROJECT_NAME = "内部基地成本联动项目";
    private static final long PROJECT_ID = 9161L;
    private static final long DEPT_ID = 919601L;
    private static final String IS_SAVE = "/api/base-operating/internal-settlement/line/save";
    private static final String IS_DELETE = "/api/base-operating/internal-settlement/line/delete";

    private long baseId;
    private long detailId;
    private String opCookie;

    @BeforeEach
    void seedInternalCostFixture() {
        cleanInternalFixture();
        insertSup(9101, "联动外部供应商", "张三", "4402****9101");
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        ledgerProjectAs(PROJECT_ID, PROJECT, PROJECT_NAME, PM_NICK, BIZ_NICK, "1", null, "数据标注");
        jdbc.update("insert into hros_department (id, parent_id, name, category, status) "
                + "overriding system value values (?, null, '联动测试基地部', 7, 2)", DEPT_ID);
        jdbc.update("insert into base_info (dept_id, code, name, status, operating_enabled) "
                + "values (?, 'BASE-INT-06', '联动经营基地', 1, true)", DEPT_ID);
        baseId = jdbc.queryForObject("select id from base_info where code = 'BASE-INT-06'", Long.class);

        detailId = jdbc.queryForObject("select id from prj_pricing where project_id = ? "
                + "and supplier_id is null and deleted = false limit 1", Long.class, PROJECT_ID);
        jdbc.update("insert into prj_pricing_base (project_id, execution_detail_id, base_id, "
                + "ap_price, sort_no) values (?, ?, ?, 1.5000, 1)",
                PROJECT_ID, detailId, baseId);

        opCookie = baseSession("int_cost_op", "内部结算操作员", "finance",
                "[\"act:baseoperating.view\",\"act:baseoperating.task\","
                        + "\"act:reconcile.export\",\"act:operating.export\"]", 1);
        Long opUid = jdbc.queryForObject("select id from sys_user where username = 'int_cost_op'",
                Long.class);
        jdbc.update("delete from base_user_scope where user_id = ?", opUid);
        jdbc.update("insert into base_user_scope (user_id, scope_mode) values (?, 'ALL')", opUid);

        assertOk(savePeriod(cookie, PROJECT, "2026-11", "2026-11-01", "2026-11-30",
                lineOf(1000000)));
        seedSettledApply(9361, "SA-2611-INT06", 9101, "联动外部供应商", PROJECT_ID, "2026-11",
                "600000");
        String fin = financeSession("int_cost_fin");
        createExpense(fin, Map.of("kind", "project", "project", PROJECT,
                "attributionMonth", "2026-11", "occurredOn", "2026-11-15", "amount", "50000",
                "category", "技术服务费", "remark", "项目专项费用"));
    }

    @AfterEach
    void cleanInternalFixture() {
        cleanTables("base_internal_settlement_log", "base_internal_settlement_line",
                "base_internal_settlement", "prj_pricing_base");
        jdbc.update("delete from base_user_scope where user_id in "
                + "(select id from sys_user where username = 'int_cost_op')");
        jdbc.update("delete from base_info where code = 'BASE-INT-06'");
        jdbc.update("delete from hros_department where id = ?", DEPT_ID);
    }

    @Test
    void canonicalScenarioReconcileOperatingForecastAndExportStayZeroTolerance() throws Exception {
        String saveResp = postAs(opCookie, IS_SAVE, Map.of(
                "projectCode", PROJECT, "baseId", baseId, "attributionMonth", "2026-11",
                "pricingDetailId", detailId, "approvedQty", "100000", "unitPrice", "1.50",
                "reason", "典型算例 15 万内部基地结算"));
        assertThat(code(saveResp)).as(saveResp).isEqualTo("OK");

        assertCanonicalReconcileAndAp();
        assertCanonicalForecast();
        assertCanonicalOperatingAndExports();
    }

    private void assertCanonicalReconcileAndAp() {
        Map<String, Object> ledger = ledgerRow(cookie, "?month=2026-11", PROJECT, "2026-11");
        assertThat(ledger).containsEntry("projectReceivable", "1000000.00")
                .containsEntry("supplierPayable", "600000.00")
                .containsEntry("otherPayable", "50000.00")
                .containsEntry("projectPayable", "650000.00")
                .containsEntry("dualDiff", "400000.00")
                .containsEntry("internalBaseCost", "150000.00")
                .containsEntry("projectBalance", "200000.00")
                .containsEntry("projectUnsettled", "600000.00");

        Map<String, Object> detail = detail(cookie, PROJECT, "2026-11");
        assertThat((Map<String, Object>) detail.get("row"))
                .containsEntry("internalBaseCost", "150000.00")
                .containsEntry("projectBalance", "200000.00");

        String supBalRaw = getAs(opCookie, "/api/settleSupplierBalances?month=2026-11&project=" + PROJECT);
        assertThat(code(supBalRaw)).isEqualTo("OK");
        List<Map<String, Object>> supRows = JsonPath.parse(supBalRaw).read("$.data.rows");
        assertThat(supRows).hasSize(1);
        assertThat(supRows.get(0)).containsEntry("actualUnpaidBalance", "600000.00");
    }

    private void assertCanonicalForecast() {
        assertOk(setOriginal(PROJECT, "revenue", "1000000", "原预计收入"));
        assertOk(setOriginal(PROJECT, "expense", "750000", "原预计支出"));
        assertOk(adjustRemaining(PROJECT, "revenue", "100000", "追加收入预估"));
        assertOk(adjustRemaining(PROJECT, "expense", "20000", "剩余支出预估"));
        Map<String, Object> fc = forecastRow(cookie, PROJECT);
        assertThat(fc).containsEntry("supplierCostAmount", "600000.00")
                .containsEntry("otherExpenseAmount", "50000.00")
                .containsEntry("internalBaseCostAmount", "150000.00")
                .containsEntry("expenseConfirmedAmount", "800000.00")
                .containsEntry("expenseLatestAmount", "820000.00")
                .containsEntry("expectedBalanceAmount", "280000.00")
                .containsEntry("confirmedBalanceAmount", "200000.00")
                .containsEntry("accountingState", "running");

        jdbc.update("update prj_project set status = 2 where id = ?", PROJECT_ID);
        assertOk(confirmItem(PROJECT, "revenue", "收入确认"));
        assertOk(confirmItem(PROJECT, "supplier_cost", "供应商确认"));
        assertOk(confirmItem(PROJECT, "other_expense", "其他费用确认"));
        assertThat(forecastRow(cookie, PROJECT)).containsEntry("accountingState", "completed");
    }

    private void assertCanonicalOperatingAndExports() throws Exception {
        Map<String, Object> ov = overviewRow(cookie, "month=2026-11", PROJECT);
        assertThat(metricsOf(ov, "period")).containsEntry("projectPayable", "650000.00")
                .containsEntry("dualDiff", "400000.00")
                .containsEntry("internalBaseCost", "150000.00")
                .containsEntry("projectBalance", "200000.00")
                .containsEntry("expenseCashPaid", "0.00")
                .containsEntry("reimCashPaid", "0.00");
        assertThat(forecastOf(ov)).containsEntry("internalBaseCostAmount", "150000.00")
                .containsEntry("expenseConfirmedAmount", "800000.00");

        Map<String, Object> sum = summaryOf(cookie, "month=2026-11");
        assertThat(sum).containsEntry("supplierActualUnpaid", "600000.00");
        assertThat(metricsOf(sum, "period")).containsEntry("internalBaseCost", "150000.00")
                .containsEntry("projectBalance", "200000.00");

        Map<String, Object> costProj = analysisRow(cookie,
                "view=costComposition&dimension=project&month=2026-11", PROJECT);
        assertThat(metricsOf(costProj, "current")).containsEntry("internalBaseCost", "150000.00");
        Map<String, Object> costSupItem = analysisRow(cookie,
                "view=costComposition&dimension=supplier&month=2026-11", "internalBase");
        assertThat(costSupItem).containsEntry("dimLabel", "内部基地成本");
        assertThat(metricsOf(costSupItem, "current")).containsEntry("internalBaseCost", "150000.00");

        assertExportContains("/api/reconcile/export", Map.of("month", "2026-11", "project", PROJECT),
                "内部基地成本", "150,000.00", "200,000.00");
        assertExportContains("/api/operating/export",
                Map.of("view", "overview", "periodType", "month", "month", "2026-11",
                        "project", PROJECT),
                "内部基地成本", "150,000.00", "200,000.00");
    }

    @Test
    void internalOnlyMonthEditAndSoftDeleteReflectRealTimeWithZeroTolerance() {
        String novSave = postAs(opCookie, IS_SAVE, Map.of(
                "projectCode", PROJECT, "baseId", baseId, "attributionMonth", "2026-11",
                "pricingDetailId", detailId, "approvedQty", "100000", "unitPrice", "1.50",
                "reason", "11月 15 万"));
        assertThat(code(novSave)).isEqualTo("OK");
        long novLineId = Long.parseLong(JsonPath.parse(novSave).read("$.data.lines[0].id"));

        String octSave = postAs(opCookie, IS_SAVE, Map.of(
                "projectCode", PROJECT, "baseId", baseId, "attributionMonth", "2026-10",
                "pricingDetailId", detailId, "approvedQty", "20000", "unitPrice", "1.50",
                "reason", "仅内部结算月份 3 万"));
        assertThat(code(octSave)).isEqualTo("OK");
        long octLineId = Long.parseLong(JsonPath.parse(octSave).read("$.data.lines[0].id"));

        assertInternalOnlyOctMonth();
        assertEditAndSoftDeleteRealTime(novLineId, octLineId);
    }

    private void assertInternalOnlyOctMonth() {
        Map<String, Object> octLedger = ledgerRow(cookie, "?from=2026-10&to=2026-11", PROJECT, "2026-10");
        assertThat(octLedger).containsEntry("customerSettled", false)
                .containsEntry("projectReceivable", null)
                .containsEntry("supplierPayable", "0.00")
                .containsEntry("otherPayable", "0.00")
                .containsEntry("projectPayable", "0.00")
                .containsEntry("internalBaseCost", "30000.00")
                .containsEntry("projectBalance", null);

        Map<String, Object> fcWithOct = forecastRow(cookie, PROJECT);
        assertThat(fcWithOct).containsEntry("settlementMissing", true)
                .containsEntry("internalBaseCostAmount", "180000.00")
                .containsEntry("expenseConfirmedAmount", "830000.00");
        assertThat((List<String>) fcWithOct.get("missingSettlementMonths")).contains("2026-10");
    }

    private void assertEditAndSoftDeleteRealTime(long novLineId, long octLineId) {
        String edited = postAs(opCookie, IS_SAVE, Map.of(
                "lineId", novLineId, "projectCode", PROJECT, "baseId", baseId,
                "attributionMonth", "2026-11", "pricingDetailId", detailId,
                "approvedQty", "120000", "unitPrice", "1.50", "reason", "更正 11 月至 18 万"));
        assertThat(code(edited)).isEqualTo("OK");
        assertThat(ledgerRow(cookie, "?month=2026-11", PROJECT, "2026-11"))
                .containsEntry("internalBaseCost", "180000.00")
                .containsEntry("projectBalance", "170000.00");
        assertThat(forecastRow(cookie, PROJECT))
                .containsEntry("internalBaseCostAmount", "210000.00")
                .containsEntry("expenseConfirmedAmount", "860000.00");
        String snapJson = jdbc.queryForObject(
                "select result_json::text from prj_accounting_snapshot where project_id = ?",
                String.class, PROJECT_ID);
        Map<String, Object> snap = JsonPath.parse(snapJson).read("$", Map.class);
        assertThat(snap).containsEntry("internalBaseCostAmount", "210000.00")
                .containsEntry("expenseConfirmedAmount", "860000.00");

        String deleted = postAs(opCookie, IS_DELETE, Map.of(
                "lineId", octLineId, "reason", "撤销 10 月内部结算"));
        assertThat(code(deleted)).isEqualTo("OK");
        assertThat(ledgerRows(cookie, "?month=2026-10&project=" + PROJECT)).isEmpty();
        Map<String, Object> fcAfterDel = forecastRow(cookie, PROJECT);
        assertThat(fcAfterDel).containsEntry("settlementMissing", false)
                .containsEntry("internalBaseCostAmount", "180000.00")
                .containsEntry("expenseConfirmedAmount", "830000.00")
                .containsEntry("confirmedBalanceAmount", "170000.00");
        assertThat((List<String>) fcAfterDel.get("missingSettlementMonths")).isEmpty();

        BigDecimal baseLineSum = jdbc.queryForObject(
                "select coalesce(sum(line_amount), 0) from base_internal_settlement_line "
                        + "where project_id = ? and deleted = false",
                BigDecimal.class, PROJECT_ID);
        assertThat(baseLineSum).isEqualByComparingTo("180000.00");
    }

    private void assertExportContains(String path, Map<String, Object> body, String... expected)
            throws Exception {
        ResponseEntity<byte[]> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(opCookie)), byte[].class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        StringBuilder sb = new StringBuilder();
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(resp.getBody()))) {
            DataFormatter fmt = new DataFormatter();
            for (int s = 0; s < wb.getNumberOfSheets(); s++) {
                Sheet sheet = wb.getSheetAt(s);
                for (int r = 0; r <= sheet.getLastRowNum(); r++) {
                    Row row = sheet.getRow(r);
                    if (row == null) {
                        continue;
                    }
                    for (int c = 0; c < row.getLastCellNum(); c++) {
                        sb.append(fmt.formatCellValue(row.getCell(c))).append('\t');
                    }
                    sb.append('\n');
                }
            }
        }
        String text = sb.toString();
        for (String item : expected) {
            assertThat(text).contains(item);
        }
    }
}
