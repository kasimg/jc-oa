package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.OaTime;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Ticket 12: 基地经营微调层（append-only 正负微调/必填原因/不改原单）、
 * 经营台账聚合/筛选/导出/来源追溯，及权限 1（baseoperating.view）逐人工资零暴露安全测试。
 */
@SuppressWarnings("unchecked")
@Tag("data-safety")
class BaseOperatingLedgerAdjustTest extends BaseOperatingPayrollPerfTestSupport {

    private static final String ADJ_LIST = "/api/base-operating/adjustment/list";
    private static final String ADJ_CREATE = "/api/base-operating/adjustment/create";
    private static final String LEDGER_GET = "/api/base-operating/ledger";
    private static final String LEDGER_EXPORT = "/api/base-operating/ledger/export";
    private static final String CAT_DELETE = "/api/base-operating/expense/category/delete";

    private String cookieExpenseA;
    private String cookiePaymentA;
    private String cookieViewAll;
    private long payBatchIdA;
    private long catSocialId;
    private long catRentId;
    private long settlementIdA;
    private long payableUnderpaidId;

    @BeforeEach
    void setupLedgerFixtures() {
        cleanLedgerData();
        toggleOperating(baseA, true);
        toggleOperating(baseB, true);
        LocalDate period = OaTime.today().minusMonths(1);
        year = period.getYear();
        month = period.getMonthValue();
        ym = YearMonth.of(year, month).toString();
        seedLedgerUsers();
        seedLedgerPayrollAndSettle();
        seedLedgerExpenses();
    }

    private void seedLedgerUsers() {
        insertEmp("bop_exp_a", "SEED-BOP-EXP1", "常州支出维护", DEPT_A, true);
        grantPoints("bop_exp_a", "bop_role_exp_a", "menu:base-operating",
                "act:baseoperating.view", "act:baseoperating.expense");
        cookieExpenseA = loginSession("bop_exp_a", PASSWORD);
        insertEmp("bop_payfin_a", "SEED-BOP-PAY1", "常州付款财务", DEPT_A, true);
        grantPoints("bop_payfin_a", "bop_role_payfin_a", "menu:base-operating",
                "act:baseoperating.view", "act:baseoperating.payment");
        cookiePaymentA = loginSession("bop_payfin_a", PASSWORD);
        insertEmp("bop_task_a", "SEED-BOP-TSK1", "常州任务员", DEPT_A, true);
        grantPoints("bop_task_a", "bop_role_task_a", "menu:base-operating",
                "act:baseoperating.view", "act:baseoperating.task");
        cookieTaskA = loginSession("bop_task_a", PASSWORD);
        insertEmp("bop_view_all", "SEED-BOP-VALL", "总部台账兼管", DEPT_HQ, true);
        grantPoints("bop_view_all", "bop_role_view_all", "menu:base-operating", "act:baseoperating.view");
        long viewAllUserId = userIdOf("bop_view_all");
        bopJdbc.update("delete from base_user_scope where user_id = ?", viewAllUserId);
        bopJdbc.update("insert into base_user_scope (user_id, scope_mode) values (?, 'ALL')", viewAllUserId);
        cookieViewAll = loginSession("bop_view_all", PASSWORD);
    }

    private void seedLedgerPayrollAndSettle() {
        bopJdbc.update("update hros_employee set bank_name = '工商银行', wage_card_no = '6222021234567890' where id = ?",
                empA1Id);
        long salGroupA = bindSalGroup(createAndSealAttGroup(List.of(empA1Id, empA2Id)));
        importArchiveXlsx(List.of(
                List.of("SEED-BOP-A1", "常州甲", LocalDate.of(year, month, 1).toString(), "6000"),
                List.of("SEED-BOP-A2", "常州乙", LocalDate.of(year, month, 1).toString(), "5000")));
        assertThat(code(postAs(cookiePayrollA, CALC_URL + baseA,
                Map.of("groupId", String.valueOf(salGroupA), "year", year, "month", month)))).isEqualTo("OK");
        assertThat(code(postAs(cookiePayrollA, CONFIRM_URL + baseA,
                Map.of("groupId", String.valueOf(salGroupA), "year", year, "month", month)))).isEqualTo("OK");
        String payResp = postAs(cookiePayrollA, PREFIX + "/pay-batch/create" + PARAM_BASE_ID + baseA, Map.of(
                "statYear", year, "statMonth", month, "employeeIds", List.of(String.valueOf(empA1Id))));
        payBatchIdA = Long.parseLong(String.valueOf(JsonPath.<Object>read(payResp, "$.data")));
        assertThat(code(postAs(cookiePayConfirm, PREFIX + "/pay-batch/confirm-pay" + PARAM_BASE_ID + baseA,
                Map.of("id", String.valueOf(payBatchIdA), "payDate", OaTime.today().toString())))).isEqualTo("OK");
        seedProjectPricing(false);
        assertThat(code(postAs(cookieTaskA, "/api/base-operating/internal-settlement/line/save", Map.of(
                "projectCode", PROJECT_CODE, "baseId", baseA, "attributionMonth", ym,
                "pricingDetailId", detail1Id, "approvedQty", "1000", "unitPrice", "0.50",
                "reason", "台账验证首录")))).isEqualTo("OK");
        settlementIdA = bopJdbc.queryForObject(
                "select id from base_internal_settlement where project_id = ? and base_id = ? "
                        + "and attribution_month = ? and deleted = false",
                Long.class, projectId, baseA, ym);
    }

    private void seedLedgerExpenses() {
        catSocialId = bopJdbc.queryForObject(
                "select id from base_expense_category where name = '社保费用' and deleted = false limit 1", Long.class);
        catRentId = bopJdbc.queryForObject(
                "select id from base_expense_category where name = '房租' and deleted = false limit 1", Long.class);
        payableUnderpaidId = insertPayableExpense(baseA, "常州测试基地", catSocialId, "社保费用",
                "30000.00", ym, "BEX-T12-01", "少付测试单");
        assertThat(code(postAs(cookiePaymentA, "/api/base-operating/expense/payment/add", Map.of(
                "expenseId", payableUnderpaidId, "paidOn", OaTime.today().toString(),
                "amount", "28000.00", "payAccount", "招商基本户", "serialNo", "SER-T12-1")))).isEqualTo("OK");
        long settledId = insertPayableExpense(baseA, "常州测试基地", catRentId, "房租",
                "10000.00", ym, "BEX-T12-02", "对平测试单");
        assertThat(code(postAs(cookiePaymentA, "/api/base-operating/expense/payment/add", Map.of(
                "expenseId", settledId, "paidOn", OaTime.today().toString(),
                "amount", "10000.00", "payAccount", "招商基本户", "serialNo", "SER-T12-2")))).isEqualTo("OK");
        assertThat(code(postAs(cookieExpenseA, "/api/base-operating/expense/filing/create", Map.of(
                "baseId", baseA, "categoryId", catRentId, "amount", "3000.00",
                "occurredOn", LocalDate.of(year, month, 10).toString(),
                "attributionMonth", ym, "reason", "仅备案房租")))).isEqualTo("OK");
        insertPayableExpense(baseB, "盐城测试基地", catRentId, "房租",
                "8000.00", ym, "BEX-T12-B1", "乙基地机密支出");
    }

    @AfterEach
    void cleanLedgerData() {
        cleanTables("base_operating_adjustment", "base_expense_payment", "base_expense_log",
                "base_operating_expense", "base_internal_settlement_log",
                "base_internal_settlement_line", "base_internal_settlement",
                "base_payroll_perf_snapshot", "base_user_scope_item", "base_user_scope");
        for (String table : List.of("prj_pricing_base", "prj_pricing", "prj_pricing_line", "prj_customer_pricing")) {
            bopJdbc.update("delete from " + table + " where project_id in (select id from prj_project where code = ?)",
                    PROJECT_CODE);
        }
        bopJdbc.update("delete from base_expense_category where preset = false");
        bopJdbc.update("update base_expense_category set enabled = true, deleted = false");
    }

    @Test
    @DisplayName("经营微调层: 正负微调/必填原因/零额拒绝/append-only/不改原单与流水/引用保护")
    void adjustmentLayer_appendOnly_validation_andZeroMutationOfExpenses() {
        assertThat(statusOf(cookieViewOnly, ADJ_CREATE, Map.of(
                "baseId", baseA, "attributionMonth", ym, "categoryId", catSocialId,
                "amount", "-1200.00", "reason", "越权微调"))).isEqualTo(403);
        assertAdjustmentRejections();
        assertThat(code(postAs(cookieExpenseA, ADJ_CREATE, Map.of(
                "baseId", baseA, "attributionMonth", ym, "categoryId", catSocialId,
                "amount", "-1500.50", "reason", "剔除挂靠人员社保")))).isEqualTo("OK");
        assertThat(code(postAs(cookieExpenseA, ADJ_CREATE, Map.of(
                "baseId", baseA, "attributionMonth", ym, "categoryId", catRentId,
                "amount", "300.25", "reason", "补计公共分摊水电房租")))).isEqualTo("OK");
        String listResp = fetchAs(ADJ_LIST + "?baseId=" + baseA + "&month=" + ym, cookieViewOnly);
        assertThat(rows(listResp)).hasSize(2);
        assertThat(JsonPath.parse(listResp).read("$.data.adjustmentTotal", String.class)).isEqualTo("-1200.25");
        assertOriginalExpenseUnchanged();
        assertCategoryDeleteProtected();
    }

    private void assertAdjustmentRejections() {
        assertThat(code(postAs(cookieExpenseA, ADJ_CREATE, Map.of(
                "baseId", baseA, "attributionMonth", ym, "categoryId", catSocialId,
                "amount", "0.00", "reason", "零额")))).isEqualTo("BASEOP-1061");
        assertThat(code(postAs(cookieExpenseA, ADJ_CREATE, Map.of(
                "baseId", baseA, "attributionMonth", ym, "categoryId", catSocialId,
                "amount", "-500.00", "reason", "   ")))).isEqualTo("BASEOP-1062");
        assertThat(code(postAs(cookieExpenseA, ADJ_CREATE, Map.of(
                "baseId", baseA, "attributionMonth", "2026-13", "categoryId", catSocialId,
                "amount", "-500.00", "reason", "非法月")))).isEqualTo("BASEOP-1017");
        assertThat(code(postAs(cookieExpenseA, ADJ_CREATE, Map.of(
                "baseId", baseB, "attributionMonth", ym, "categoryId", catSocialId,
                "amount", "-500.00", "reason", "跨基地")))).isEqualTo("BASEOP-1001");
        assertThat(code(postAs(cookieExpenseA, ADJ_CREATE, Map.of(
                "baseId", baseC, "attributionMonth", ym, "categoryId", catSocialId,
                "amount", "-500.00", "reason", "未启用基地")))).isEqualTo("BASEOP-1002");
    }

    private void assertOriginalExpenseUnchanged() {
        BigDecimal expAmt = bopJdbc.queryForObject(
                "select amount from base_operating_expense where id = ?", BigDecimal.class, payableUnderpaidId);
        BigDecimal paidAmt = bopJdbc.queryForObject(
                "select sum(amount) from base_expense_payment where expense_id = ?", BigDecimal.class, payableUnderpaidId);
        assertThat(expAmt).isEqualByComparingTo("30000.00");
        assertThat(paidAmt).isEqualByComparingTo("28000.00");
    }

    private void assertCategoryDeleteProtected() {
        String catResp = postAs(cookieExpenseA, "/api/base-operating/expense/category/save",
                Map.of("name", "临时微调分类", "sortNum", 95));
        long customCatId = Long.parseLong(String.valueOf(JsonPath.<Object>read(catResp, "$.data.id")));
        assertThat(code(postAs(cookieExpenseA, ADJ_CREATE, Map.of(
                "baseId", baseA, "attributionMonth", ym, "categoryId", customCatId,
                "amount", "100.00", "reason", "分类引用保护测试")))).isEqualTo("OK");
        assertThat(code(postAs(cookieExpenseA, CAT_DELETE, Map.of("id", customCatId)))).isEqualTo("BASEOP-1013");
    }

    @Test
    @DisplayName("经营台账聚合/筛选/导出/差额筛/无结余看板 & 权限1逐人工资零暴露")
    void ledgerSummaryFilterExport_andZeroPerEmployeeSalaryExposureForViewPoint() {
        assertThat(code(postAs(cookieExpenseA, ADJ_CREATE, Map.of(
                "baseId", baseA, "attributionMonth", ym, "categoryId", catSocialId,
                "amount", "-1500.00", "reason", "剔除挂靠社保")))).isEqualTo("OK");
        String ledgerResp = fetchAs(LEDGER_GET + "?month=" + ym, cookieViewOnly);
        assertThat(code(ledgerResp)).as(ledgerResp).isEqualTo("OK");
        assertLedgerSummaryAndSalaryIsolation(ledgerResp);
        assertLedgerFiltersExportAndTrace();
    }

    private void assertLedgerSummaryAndSalaryIsolation(String ledgerResp) {
        Map<String, Object> summary = JsonPath.parse(ledgerResp).read("$.data.summary", Map.class);
        assertThat(summary).doesNotContainKeys("netBalance", "operatingBalance", "baseBalance");
        assertThat(String.valueOf(summary.get("internalSettlementTotal"))).isEqualTo("500.00");
        assertThat(String.valueOf(summary.get("payrollSealedTotal"))).isEqualTo("11000.00");
        assertThat(String.valueOf(summary.get("payrollPaidBatchTotal"))).isEqualTo("6000.00");
        assertThat(String.valueOf(summary.get("payableApprovedTotal"))).isEqualTo("40000.00");
        assertThat(String.valueOf(summary.get("netPaidTotal"))).isEqualTo("38000.00");
        assertThat(String.valueOf(summary.get("filingTotal"))).isEqualTo("3000.00");
        assertThat(String.valueOf(summary.get("adjustmentTotal"))).isEqualTo("-1500.00");
        assertThat(ledgerResp).doesNotContain("乙基地机密支出").doesNotContain("BEX-T12-B1")
                .doesNotContain("常州甲").doesNotContain("常州乙").doesNotContain("盐城丙")
                .doesNotContain("SEED-BOP-A1").doesNotContain("6222021234567890")
                .doesNotContain("itemValues").doesNotContain("基本工资");
        List<Map<String, Object>> payrollRows = rows(ledgerResp).stream()
                .filter(r -> String.valueOf(r.get("recordType")).startsWith("PAYROLL_")).toList();
        assertThat(payrollRows).extracting(r -> Integer.parseInt(String.valueOf(r.get("headcount"))))
                .containsExactlyInAnyOrder(2, 1);
    }

    private void assertLedgerFiltersExportAndTrace() {
        List<Map<String, Object>> diffRows = rows(fetchAs(
                LEDGER_GET + "?baseId=" + baseA + "&month=" + ym + "&hasDiff=true", cookieViewOnly));
        assertThat(diffRows).hasSize(1);
        assertThat(String.valueOf(diffRows.get(0).get("diffAmount"))).isEqualTo("-2000.00");
        String catResp = fetchAs(LEDGER_GET + "?baseId=" + baseA + "&month=" + ym + "&categoryId=" + catSocialId,
                cookieViewOnly);
        assertThat(rows(catResp)).hasSize(2);
        assertThat(JsonPath.parse(catResp).read("$.data.summary.internalSettlementTotal", String.class))
                .isEqualTo("0.00");
        String exportResp = postAs(cookieViewOnly, LEDGER_EXPORT, Map.of("baseId", baseA, "month", ym));
        String csvText = JsonPath.parse(exportResp).read("$.data.csvText", String.class);
        assertThat(csvText).startsWith("\uFEFF").contains("内部结算", "薪酬封账", "工资发放批", "经营微调")
                .doesNotContain("常州甲", "常州乙", "6222021234567890", "乙基地机密支出");
        assertThat(fetchAs(LEDGER_GET + "?month=" + ym, cookieViewAll)).contains("BEX-T12-B1", "BEX-T12-01");
        assertThat(code(fetchAs("/api/base-operating/internal-settlement/detail?settlementId=" + settlementIdA,
                cookieViewOnly))).isEqualTo("OK");
        assertThat(code(fetchAs("/api/base-operating/expense/detail?id=" + payableUnderpaidId,
                cookieViewOnly))).isEqualTo("OK");
        assertThat(code(fetchAs(PREFIX + "/monthlies?baseId=" + baseA, cookieViewOnly))).isEqualTo("BASEOP-1007");
        assertThat(code(fetchAs(PREFIX + "/pay-batch/detail?baseId=" + baseA + "&id=" + payBatchIdA,
                cookieViewOnly))).isEqualTo("BASEOP-1007");
    }

    private long insertPayableExpense(long targetBaseId, String targetBaseName, long categoryId,
            String categoryName, String amount, String attributionMonth, String expCode, String reason) {
        bopJdbc.update("""
                insert into base_operating_expense
                  (code, base_id, base_name, category_id, category_name, need_payment, amount,
                   occurred_on, attribution_month, reason, attachments, payer_entity, payee_name,
                   payee_bank, payee_account, applicant_user_id, applicant_name, approved_at,
                   follow_up_stopped, voided, deleted)
                values (?, ?, ?, ?, ?, true, ?, current_date, ?, ?, '[]'::jsonb,
                        '常州分公司', '外部收款方', '工行', '62220001', ?, '经办人', now(),
                        false, false, false)
                """, expCode, targetBaseId, targetBaseName, categoryId, categoryName,
                new BigDecimal(amount), attributionMonth, reason, userIdOf("bop_pay_a1"));
        return bopJdbc.queryForObject(
                "select id from base_operating_expense where code = ? and deleted = false", Long.class, expCode);
    }
}
