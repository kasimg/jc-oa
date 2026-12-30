package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.OaTime;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Ticket 12: 全仓 6 组粗粒度功能权限隔离、跨基地、跨本部两区 (zone=0/1 vs zone=2)、
 * 项目经理边界及供应商门户 fail-closed 综合回归测试。
 */
@Tag("data-safety")
class BaseOperatingFullPermissionMatrixTest extends BaseOperatingPayrollPerfTestSupport {

    @Autowired
    private PasswordEncoder testPasswordEncoder;

    private String cookieTaskOnlyA;
    private String cookieExpenseOnlyA;
    private String cookiePaymentOnlyA;
    private String cookiePmOwn;
    private String cookieSupplier;
    private String cookieHqConf;
    private long catId;

    @BeforeEach
    void setupMatrixFixtures() {
        cleanMatrixFixtures();
        toggleOperating(baseA, true);
        toggleOperating(baseB, true);
        LocalDate period = OaTime.today().minusMonths(1);
        year = period.getYear();
        month = period.getMonthValue();
        ym = YearMonth.of(year, month).toString();
        seedProjectPricing(false);
        catId = bopJdbc.queryForObject(
                "select id from base_expense_category where name = '办公消耗品' and deleted = false limit 1", Long.class);
        seedMatrixAccounts();
    }

    private void seedMatrixAccounts() {
        insertEmp("bop_m_task", "SEED-BOP-MT", "仅任务员", DEPT_A, true);
        grantPoints("bop_m_task", "bop_role_m_task", "menu:base-operating", "act:baseoperating.task");
        cookieTaskOnlyA = loginSession("bop_m_task", PASSWORD);
        insertEmp("bop_m_exp", "SEED-BOP-ME", "仅支出员", DEPT_A, true);
        grantPoints("bop_m_exp", "bop_role_m_exp", "menu:base-operating", "act:baseoperating.expense");
        cookieExpenseOnlyA = loginSession("bop_m_exp", PASSWORD);
        insertEmp("bop_m_pay", "SEED-BOP-MP", "仅付款员", DEPT_A, true);
        grantPoints("bop_m_pay", "bop_role_m_pay", "menu:base-operating", "act:baseoperating.payment");
        cookiePaymentOnlyA = loginSession("bop_m_pay", PASSWORD);
        insertEmp("bop_m_pm", "SEED-BOP-MPM", PM_NAME, DEPT_HQ, true);
        grantPoints("bop_m_pm", "bop_role_m_pm", "act:project.party", "act:project.price",
                "act:settle.apply", "act:basetask.manage");
        cookiePmOwn = loginSession("bop_m_pm", PASSWORD);
        insertEmp("bop_m_hqconf", "SEED-BOP-MHC", "总部保密区薪资", DEPT_HQ, true);
        grantPoints("bop_m_hqconf", "bop_role_m_hqconf", "menu:payrollConf", "act:payrollConf.view",
                "act:payrollConf.item.edit");
        cookieHqConf = loginSession("bop_m_hqconf", PASSWORD);
        bopJdbc.update("delete from sys_user where username = 's8901'");
        bopJdbc.update("insert into sys_user (username, nickname, password, user_type, status, deleted) "
                + "values ('s8901', '门户供应商', ?, 1, 0, false)", testPasswordEncoder.encode(PASSWORD));
        grantPoints("s8901", "bop_role_m_sup", "act:bill.upload");
        cookieSupplier = loginSession("s8901", PASSWORD);
    }

    @AfterEach
    void cleanMatrixFixtures() {
        cleanTables("base_operating_adjustment", "base_expense_payment", "base_expense_log",
                "base_operating_expense", "base_internal_settlement_log",
                "base_internal_settlement_line", "base_internal_settlement",
                "base_payroll_perf_snapshot", "base_user_scope_item", "base_user_scope");
        for (String table : List.of("prj_pricing_base", "prj_pricing", "prj_pricing_line", "prj_customer_pricing")) {
            bopJdbc.update("delete from " + table + " where project_id in (select id from prj_project where code = ?)",
                    PROJECT_CODE);
        }
        bopJdbc.update("delete from sys_user_role where user_id in (select id from sys_user where username = 's8901')");
        bopJdbc.update("delete from sys_user where username = 's8901'");
        bopJdbc.update("delete from sys_role_menu where role_id in "
                + "(select id from sys_role where role_key = 'bop_role_m_sup')");
        bopJdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' "
                + "and biz_id in (select id from sys_role where role_key = 'bop_role_m_sup')");
        bopJdbc.update("delete from sys_role where role_key = 'bop_role_m_sup'");
    }

    @Test
    @DisplayName("6 组权限互不越界: view / task / expense / payment / payroll / payconfirm")
    void sixGroupsStrictSegregation() {
        assertViewAndTaskGroups();
        assertExpensePaymentAndPayrollGroups();
    }

    private void assertViewAndTaskGroups() {
        assertThat(code(fetchAs("/api/base-operating/ledger?baseId=" + baseA, cookieViewOnly))).isEqualTo("OK");
        assertThat(code(fetchAs("/api/base-operating/roster?baseId=" + baseA, cookieViewOnly))).isEqualTo("OK");
        assertThat(code(fetchAs(PREFIX + "/items" + PARAM_BASE_ID + baseA, cookieViewOnly))).isEqualTo("BASEOP-1007");
        assertThat(statusOf(cookieViewOnly, "/api/base-operating/adjustment/create", Map.of(
                "baseId", baseA, "attributionMonth", ym, "categoryId", catId, "amount", "10", "reason", "x")))
                .isEqualTo(403);
        assertThat(statusOf(cookieViewOnly, "/api/base-operating/tasks/save", Map.of(
                "projectCode", PROJECT_CODE, "baseId", baseA, "pricingDetailId", detail1Id))).isEqualTo(403);
        assertThat(code(fetchAs("/api/base-operating/tasks/list?baseId=" + baseA, cookieTaskOnlyA))).isEqualTo("OK");
        assertThat(code(postAs(cookieTaskOnlyA, "/api/base-operating/internal-settlement/line/save", Map.of(
                "projectCode", PROJECT_CODE, "baseId", baseA, "attributionMonth", ym,
                "pricingDetailId", detail1Id, "approvedQty", "10", "unitPrice", "0.50")))).isEqualTo("OK");
        assertThat(code(fetchAs("/api/base-operating/ledger?baseId=" + baseA, cookieTaskOnlyA))).isEqualTo("BASEOP-1007");
        assertThat(code(fetchAs("/api/base-operating/roster?baseId=" + baseA, cookieTaskOnlyA))).isEqualTo("BASEOP-1007");
        assertThat(code(fetchAs("/api/base-operating/expense/list?baseId=" + baseA, cookieTaskOnlyA)))
                .isEqualTo("BASEOP-1007");
    }

    private void assertExpensePaymentAndPayrollGroups() {
        assertThat(code(fetchAs("/api/base-operating/adjustment/list?baseId=" + baseA, cookieExpenseOnlyA)))
                .isEqualTo("OK");
        assertThat(code(postAs(cookieExpenseOnlyA, "/api/base-operating/adjustment/create", Map.of(
                "baseId", baseA, "attributionMonth", ym, "categoryId", catId,
                "amount", "-50.00", "reason", "权限3微调")))).isEqualTo("OK");
        assertThat(code(fetchAs("/api/base-operating/ledger?baseId=" + baseA, cookieExpenseOnlyA)))
                .isEqualTo("BASEOP-1007");
        assertThat(statusOf(cookieExpenseOnlyA, "/api/base-operating/expense/payment/add", Map.of(
                "expenseId", 1L, "paidOn", OaTime.today().toString(),
                "amount", "10", "payAccount", "工行", "serialNo", "S1"))).isEqualTo(403);
        assertThat(code(fetchAs("/api/base-operating/expense/ap-todo?baseId=" + baseA, cookiePaymentOnlyA)))
                .isEqualTo("OK");
        assertThat(code(fetchAs("/api/base-operating/ledger?baseId=" + baseA, cookiePaymentOnlyA)))
                .isEqualTo("BASEOP-1007");
        assertThat(statusOf(cookiePaymentOnlyA, "/api/base-operating/ledger/export", Map.of("baseId", baseA)))
                .isEqualTo(403);
        assertThat(statusOf(cookiePaymentOnlyA, PREFIX + "/pay-batch/confirm-pay" + PARAM_BASE_ID + baseA,
                Map.of("id", "1", "payDate", OaTime.today().toString()))).isEqualTo(403);
        assertThat(code(fetchAs("/api/base-operating/ledger?baseId=" + baseA, cookiePayrollA))).isEqualTo("BASEOP-1007");
        assertThat(code(fetchAs("/api/base-operating/ledger?baseId=" + baseA, cookiePayConfirm)))
                .isEqualTo("BASEOP-1007");
        assertThat(statusOf(cookiePayrollA, PREFIX + "/pay-batch/confirm-pay" + PARAM_BASE_ID + baseA,
                Map.of("id", "1", "payDate", OaTime.today().toString()))).isEqualTo(403);
        assertThat(code(fetchAs(PREFIX + "/pay-batches" + PARAM_BASE_ID + baseA, cookiePayConfirm))).isEqualTo("OK");
        assertThat(code(fetchAs(PREFIX + "/items" + PARAM_BASE_ID + baseA, cookiePayConfirm))).isEqualTo("BASEOP-1007");
    }

    @Test
    @DisplayName("跨基地 / 跨区 (本部普通与保密区) / 项目经理 / 供应商 fail-closed 边界")
    void crossBase_crossZone_pmBoundary_andSupplierDenied() {
        for (String path : List.of(
                "/api/base-operating/ledger?baseId=" + baseB,
                "/api/base-operating/adjustment/list?baseId=" + baseB,
                "/api/base-operating/expense/list?baseId=" + baseB,
                "/api/base-operating/tasks/list?baseId=" + baseB,
                PREFIX + "/items" + PARAM_BASE_ID + baseB)) {
            String cookie = path.contains("/payroll/") ? cookiePayrollA
                    : path.contains("/expense/") ? cookieExpenseOnlyA
                    : path.contains("/tasks/") ? cookieTaskOnlyA : cookieViewOnly;
            assertThat(code(fetchAs(path, cookie))).as(path).isEqualTo("BASEOP-1001");
        }
        assertCrossZonePmAndSupplier();
    }

    private void assertCrossZonePmAndSupplier() {
        assertThat(statusOf(cookiePayrollA, "/api/payroll/item/save",
                Map.of("name", "越权本部项", "category", 1))).isEqualTo(403);
        assertThat(statusOf(cookiePayrollA, "/api/payroll-confidential/item/save",
                Map.of("name", "越权保密项", "category", 1))).isEqualTo(403);
        assertThat(rest.exchange("/api/payroll-confidential/items", HttpMethod.GET,
                new HttpEntity<>(cookieHeader(cookiePayrollA)), String.class).getStatusCode().value())
                .isEqualTo(403);
        Object archivesRows = JsonPath.parse(fetchAs("/api/payroll/archives", cookiePayrollA))
                .read("$.data.rows", Object.class);
        assertThat(archivesRows == null
                || ((List<?>) ((Map<?, ?>) archivesRows).get("rows")).isEmpty()).isTrue();
        assertThat(code(fetchAs(PREFIX + "/items" + PARAM_BASE_ID + baseA, cookieHqPayroll))).isEqualTo("BASEOP-1007");
        assertThat(code(fetchAs(PREFIX + "/items" + PARAM_BASE_ID + baseA, cookieHqConf))).isEqualTo("BASEOP-1007");
        assertThat(code(fetchAs("/api/base-operating/internal-settlement/list?projectCode=" + PROJECT_CODE,
                cookiePmOwn))).isEqualTo("OK");
        assertThat(code(fetchAs("/api/base-operating/ledger?baseId=" + baseA, cookiePmOwn))).isEqualTo("BASEOP-1007");
        assertThat(code(fetchAs("/api/base-operating/roster?baseId=" + baseA, cookiePmOwn))).isEqualTo("BASEOP-1007");
        assertThat(code(fetchAs("/api/base-operating/bases", cookieSupplier))).isEqualTo("BASEOP-1007");
        assertThat(code(fetchAs("/api/base-operating/ledger?baseId=" + baseA, cookieSupplier))).isEqualTo("BASEOP-1007");
        assertThat(statusOf(cookieSupplier, "/api/base-operating/ledger/export", Map.of("baseId", baseA)))
                .isEqualTo(403);
    }
}
