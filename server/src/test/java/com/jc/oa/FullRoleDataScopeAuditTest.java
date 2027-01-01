package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * 全角色数据范围深度审计测试 (ADR 0027 + V483):
 * 覆盖 sys_role 全部种子角色（12 标准角色 + assetadmin + approval_staff）×
 * 合同/报销分签、15 个纯项目衍生台账、8 个独立读键。
 */
@Tag("data-safety")
public class FullRoleDataScopeAuditTest extends DataScopeTestSupport {

    private static final List<String> ALL_SEEDED_ROLES = List.of(
            "admin", "gm", "bdirector", "pdirector", "odirector",
            "business", "finance", "hr", "pm", "pa", "employee", "supplier",
            "assetadmin", "approval_staff");
    private static final Set<String> CONTRACT_ALL_ROLES = Set.of("admin", "gm", "bdirector", "pdirector", "odirector", "business", "finance", "hr");
    private static final Set<String> CONTRACT_OWNER_ROLES = Set.of("admin", "business", "bdirector", "pm", "pa", "employee", "assetadmin", "approval_staff");
    private static final Set<String> REIM_ALL_ROLES = CONTRACT_ALL_ROLES;
    private static final Set<String> REIM_MINE_ROLES = Set.of("admin", "gm", "bdirector", "pdirector", "odirector",
            "business", "finance", "hr", "pm", "pa", "employee", "assetadmin", "approval_staff");
    private static final Set<String> PROJECT_ALL_TAB_ROLES = Set.of("admin", "gm", "bdirector", "pdirector", "odirector", "finance", "business", "hr");
    private static final Set<String> PRICING_HISTORY_ALL_ROLES = Set.of("admin", "gm", "bdirector", "pdirector", "odirector", "business", "finance");
    private static final Set<String> ASSET_VIEW_ROLES = Set.of("admin", "gm", "bdirector", "odirector", "pdirector", "hr", "assetadmin");
    private static final Set<String> COACCT_VIEW_ROLES = Set.of("finance", "admin", "bdirector", "gm", "odirector");
    private static final List<String> DERIVED_15_PATHS = List.of(
            "/api/projectForecast", "/api/invoices", "/api/receipts", "/api/receivables", "/api/expenses",
            "/api/finCashExpense", "/api/costs", "/api/pricingHistory", "/api/reconInvoiceDiffs",
            "/api/reconcileExceptions", "/api/reconcileLedger", "/api/operatingOverview",
            "/api/settlePayableRows", "/api/urgeLogs", "/api/bizTimeline");
    private static final List<String> INDEPENDENT_8_PATHS = List.of(
            "/api/assetItems", "/api/assetLogs", "/api/assetRepairs", "/api/assetWarn",
            "/api/coAccounts", "/api/bankFlows", "/api/inquiries", "/api/settleSupplierBalances");

    private static final long SUP_A_ID = 9951L;
    private static final long SUP_B_ID = 9952L;
    private static final long CUST_1_ID = 9951L;
    private static final long CUST_2_ID = 9952L;
    private static final String PRJ_PM_CODE = "FRA-P-PM";
    private static final String PRJ_BIZ_CODE = "FRA-P-BIZ";
    private static final String PRJ_MEM_CODE = "FRA-P-MEM";
    private static final String PRJ_AST_CODE = "FRA-P-AST";
    private static final String C_PM_NO = "HT-FRA-PM";
    private static final String C_BIZ_NO = "HT-FRA-BIZ";
    private static final String C_MEM_NO = "HT-FRA-MEM";
    private static final String C_AST_NO = "HT-FRA-AST";
    private static final String R_PM_CODE = "BXM-FRA-PM";
    private static final String R_BIZ_CODE = "BXM-FRA-BIZ";
    private static final String R_MEM_CODE = "BXM-FRA-MEM";
    private static final String R_AST_CODE = "BXM-FRA-AST";

    @BeforeEach
    void setupFixture() throws IOException {
        getJson("/api/sysadmin/roles");
        cleanFixture();
        createRoleUsers(ALL_SEEDED_ROLES, "fra_", "审计_");
        insertSup(SUP_A_ID, "审计供应商甲", "审计地址", "1390000", userIds.get("supplier"));
        insertSup(SUP_B_ID, "审计供应商乙", "审计地址", "1390000", null);
        insertCustomer(CUST_1_ID, "FRA-C1", "审计客户甲", "甲简称",
                nicks.get("business"), "[\"" + nicks.get("business") + "\"]");
        insertCustomer(CUST_2_ID, "FRA-C2", "审计客户乙", "乙简称", "其他商务", "[\"其他商务\"]");
        seedProjects();
        seedContracts();
        seedReimbursements();
    }

    @AfterEach
    void tearDownFixture() {
        cleanFixture();
    }

    @Test
    @DisplayName("全种子角色 · 合同老读口 (/api/contracts) 与分签 (/api/contractTabs)")
    void contractsAcrossAllSeededRoles() {
        for (String role : ALL_SEEDED_ROLES) {
            assertContractsForRole(role, cookies.get(role));
        }
    }

    private void assertContractsForRole(String role, String session) {
        String body = getAs("/api/contracts", session);
        if ("supplier".equals(role)) {
            assertThat(rowsRaw(body)).isNull();
            assertThat(rowsRaw(getAs("/api/contractTabs?tab=owner", session))).isNull();
            assertThat(rowsRaw(getAs("/api/contractTabs?tab=all", session))).isNull();
            return;
        }
        List<String> nos = fixtureValues(body, "no", "HT-FRA-");
        if (CONTRACT_ALL_ROLES.contains(role)) {
            assertThat(nos).containsExactlyInAnyOrder(C_PM_NO, C_BIZ_NO, C_MEM_NO, C_AST_NO);
            assertThat(fixtureValues(getAs("/api/contractTabs?tab=all", session), "no", "HT-FRA-"))
                    .containsExactlyInAnyOrder(C_PM_NO, C_BIZ_NO, C_MEM_NO, C_AST_NO);
        } else if ("pm".equals(role)) {
            assertThat(nos).containsExactly(C_PM_NO);
            assertThat(fixtureValues(getAs("/api/contractTabs?tab=owner", session), "no", "HT-FRA-"))
                    .containsExactly(C_PM_NO);
            assertThat(code(getAs("/api/contractTabs?tab=all", session))).isEqualTo("CUS-0022");
        } else if ("pa".equals(role)) {
            assertThat(nos).containsExactly(C_AST_NO);
            assertThat(fixtureValues(getAs("/api/contractTabs?tab=owner", session), "no", "HT-FRA-"))
                    .containsExactly(C_AST_NO);
            assertThat(code(getAs("/api/contractTabs?tab=all", session))).isEqualTo("CUS-0022");
        } else if ("employee".equals(role)) {
            assertThat(nos).containsExactly(C_MEM_NO);
            assertThat(fixtureValues(getAs("/api/contractTabs?tab=owner", session), "no", "HT-FRA-"))
                    .containsExactly(C_MEM_NO);
            assertThat(code(getAs("/api/contractTabs?tab=all", session))).isEqualTo("CUS-0022");
        } else if ("assetadmin".equals(role) || "approval_staff".equals(role)) {
            assertThat(nos).isEmpty();
            assertThat(code(getAs("/api/contractTabs?tab=all", session))).isEqualTo("CUS-0022");
        } else {
            assertThat(nos).isEmpty();
            assertThat(code(getAs("/api/contractTabs?tab=all", session))).isEqualTo("CUS-0022");
            assertThat(code(getAs("/api/contractTabs?tab=owner", session))).isEqualTo("CUS-0022");
        }
        String expectedOwnerCode = CONTRACT_OWNER_ROLES.contains(role) ? "OK" : "CUS-0022";
        assertThat(code(getAs("/api/contractTabs?tab=owner", session))).isEqualTo(expectedOwnerCode);
    }

    @Test
    @DisplayName("全种子角色 · 报销老读口 (/api/reimbursements) 与分签 (/api/reimTabs)")
    void reimbursementsAcrossAllSeededRoles() {
        for (String role : ALL_SEEDED_ROLES) {
            assertReimbursementsForRole(role, cookies.get(role));
        }
    }

    private void assertReimbursementsForRole(String role, String session) {
        String body = getAs("/api/reimbursements", session);
        if ("supplier".equals(role)) {
            assertThat(rowsRaw(body)).isNull();
            assertThat(rowsRaw(getAs("/api/reimTabs?tab=mine", session))).isNull();
            assertThat(rowsRaw(getAs("/api/reimTabs?tab=all", session))).isNull();
            return;
        }
        List<String> ids = fixtureValues(body, "id", "BXM-FRA-");
        if (REIM_ALL_ROLES.contains(role)) {
            assertThat(ids).containsExactlyInAnyOrder(R_PM_CODE, R_BIZ_CODE, R_MEM_CODE, R_AST_CODE);
            assertThat(fixtureValues(getAs("/api/reimTabs?tab=all", session), "id", "BXM-FRA-"))
                    .containsExactlyInAnyOrder(R_PM_CODE, R_BIZ_CODE, R_MEM_CODE, R_AST_CODE);
        } else if ("pm".equals(role)) {
            assertThat(ids).containsExactly(R_PM_CODE);
            assertThat(code(getAs("/api/reimTabs?tab=all", session))).isEqualTo("REIM-0010");
        } else if ("pa".equals(role)) {
            assertThat(ids).containsExactly(R_AST_CODE);
            assertThat(code(getAs("/api/reimTabs?tab=all", session))).isEqualTo("REIM-0010");
        } else if ("employee".equals(role)) {
            assertThat(ids).containsExactly(R_MEM_CODE);
            assertThat(code(getAs("/api/reimTabs?tab=all", session))).isEqualTo("REIM-0010");
        } else if ("assetadmin".equals(role) || "approval_staff".equals(role)) {
            assertThat(ids).isEmpty();
            assertThat(code(getAs("/api/reimTabs?tab=all", session))).isEqualTo("REIM-0010");
        } else {
            assertThat(ids).isEmpty();
            assertThat(code(getAs("/api/reimTabs?tab=all", session))).isEqualTo("REIM-0010");
            assertThat(code(getAs("/api/reimTabs?tab=mine", session))).isEqualTo("REIM-0010");
        }
        if (Set.of("pm", "pa", "employee").contains(role)) {
            assertThat(fixtureValues(getAs("/api/reimTabs?tab=mine", session), "id", "BXM-FRA-"))
                    .containsExactly(ids.get(0));
        }
        String expectedMineCode = REIM_MINE_ROLES.contains(role) ? "OK" : "REIM-0010";
        assertThat(code(getAs("/api/reimTabs?tab=mine", session))).isEqualTo(expectedMineCode);
    }

    @Test
    @DisplayName("全种子角色 · 15 个纯项目衍生台账零 500 + projectForecast 精确行集 + supplier 隔离")
    void derived15LedgersAcrossAllSeededRoles() {
        for (String role : ALL_SEEDED_ROLES) {
            for (String path : DERIVED_15_PATHS) {
                assertDerivedLedger(role, path, getAs(path, cookies.get(role)));
            }
        }
    }

    private void assertDerivedLedger(String role, String path, String body) {
        Object rows = rowsRaw(body);
        if ("supplier".equals(role)) {
            if ("/api/bizTimeline".equals(path)) {
                assertThat(rows).isInstanceOf(List.class);
            } else {
                assertThat(rows).as("supplier %s must be denied", path).isNull();
            }
            return;
        }
        if ("/api/pricingHistory".equals(path) && !PRICING_HISTORY_ALL_ROLES.contains(role) && !"pm".equals(role)) {
            assertThat(rows).as("role=%s pricingHistory must be denied (rows null)", role).isNull();
            return;
        }
        if ("/api/urgeLogs".equals(path)
                && Set.of("pm", "pa", "employee", "assetadmin", "approval_staff").contains(role)) {
            assertThat(rows).as("role=%s urgeLogs must be null (MINE_DROP)", role).isNull();
            return;
        }
        assertThat(rows).as("role=%s path=%s rows should be List", role, path).isInstanceOf(List.class);
        if ("/api/projectForecast".equals(path)) {
            List<String> projects = fixtureValues(body, "project", "FRA-P-");
            if (PROJECT_ALL_TAB_ROLES.contains(role)) {
                assertThat(projects).containsExactlyInAnyOrder(PRJ_PM_CODE, PRJ_BIZ_CODE, PRJ_MEM_CODE, PRJ_AST_CODE);
            } else if ("pm".equals(role)) {
                assertThat(projects).containsExactly(PRJ_PM_CODE);
            } else if ("pa".equals(role)) {
                assertThat(projects).containsExactly(PRJ_AST_CODE);
            } else if ("employee".equals(role)) {
                assertThat(projects).containsExactly(PRJ_MEM_CODE);
            } else {
                assertThat(projects).isEmpty();
            }
        }
        if ("/api/pricingHistory".equals(path) && "pm".equals(role)) {
            assertThat(fixtureValues(body, "project", "FRA-P-")).doesNotContain(PRJ_BIZ_CODE);
        }
    }

    @Test
    @DisplayName("全种子角色 · 8 个独立读键显式查看点严格对齐 V483 + supplier 白名单")
    void independent8KeysAcrossAllSeededRoles() {
        for (String role : ALL_SEEDED_ROLES) {
            for (String path : INDEPENDENT_8_PATHS) {
                Object rows = rowsRaw(getAs(path, cookies.get(role)));
                boolean expectList = switch (path) {
                    case "/api/assetItems", "/api/assetLogs", "/api/assetRepairs", "/api/assetWarn" ->
                            ASSET_VIEW_ROLES.contains(role);
                    case "/api/coAccounts", "/api/bankFlows" -> COACCT_VIEW_ROLES.contains(role);
                    case "/api/inquiries" -> PRICING_HISTORY_ALL_ROLES.contains(role);
                    case "/api/settleSupplierBalances" ->
                            "supplier".equals(role) || PRICING_HISTORY_ALL_ROLES.contains(role);
                    default -> throw new IllegalStateException("unexpected path " + path);
                };
                if (expectList) {
                    assertThat(rows).as("role=%s path=%s expected List", role, path).isInstanceOf(List.class);
                } else {
                    assertThat(rows).as("role=%s path=%s expected null", role, path).isNull();
                }
            }
        }
    }

    private void seedProjects() {
        insertProjectWithPricing(9961L, PRJ_PM_CODE, "审计项目PM", CUST_1_ID,
                nicks.get("pm"), "[\"" + nicks.get("pm") + "\"]", "[\"其他商务\"]", "其他商务", "[\"其他成员\"]", "[]", SUP_A_ID);
        insertProjectWithPricing(9962L, PRJ_BIZ_CODE, "审计项目商务", CUST_1_ID,
                "其他经理", "[\"其他经理\"]", "[\"" + nicks.get("business") + "\"]", nicks.get("business"), "[\"其他成员\"]", "[]", SUP_B_ID);
        insertProjectWithPricing(9963L, PRJ_MEM_CODE, "审计项目成员", CUST_2_ID,
                "其他经理", "[\"其他经理\"]", "[\"其他商务\"]", "其他商务", "[\"" + nicks.get("employee") + "\"]", "[]", SUP_A_ID);
        insertProjectWithPricing(9964L, PRJ_AST_CODE, "审计项目助理", CUST_2_ID,
                "其他经理", "[\"其他经理\"]", "[\"其他商务\"]", "其他商务", "[\"其他成员\"]", "[\"" + nicks.get("pa") + "\"]", SUP_B_ID);
    }

    private void seedContracts() {
        insertContract(9971L, C_PM_NO, "审计合同PM", nicks.get("pm"), PRJ_PM_CODE);
        insertContract(9972L, C_BIZ_NO, "审计合同商务", nicks.get("business"), PRJ_BIZ_CODE);
        insertContract(9973L, C_MEM_NO, "审计合同员工", nicks.get("employee"), PRJ_MEM_CODE);
        insertContract(9974L, C_AST_NO, "审计合同助理", nicks.get("pa"), PRJ_AST_CODE);
    }

    private void insertContract(long id, String no, String name, String owner, String projectCode) {
        jdbc.update("""
                insert into cus_contract (id, no, name, kind, customer_id, amount, tax_rate, owner, project_ids,
                    created_at, updated_at)
                OVERRIDING SYSTEM VALUE values (?, ?, ?, '单项合同', ?, 10000, 6, ?, ?::jsonb, now(), now())
                """, id, no, name, CUST_1_ID, owner, "[\"" + projectCode + "\"]");
    }

    private void seedReimbursements() {
        insertReim(9981L, R_PM_CODE, userIds.get("pm"), nicks.get("pm"), 9961L);
        insertReim(9982L, R_BIZ_CODE, userIds.get("business"), nicks.get("business"), 9962L);
        insertReim(9983L, R_MEM_CODE, userIds.get("employee"), nicks.get("employee"), 9963L);
        insertReim(9984L, R_AST_CODE, userIds.get("pa"), nicks.get("pa"), 9964L);
    }

    private void insertReim(long id, String code, Long uid, String personName, long projectId) {
        jdbc.update("""
                insert into reim_reimbursement (id, code, user_id, person_name, dept, amount,
                    reason, fee_type, state, invoice_count, ver, project_id, created_at, updated_at)
                OVERRIDING SYSTEM VALUE values (?, ?, ?, ?, '技术部', 100,
                    '全角色审计', 2, 0, 1, 1, ?, now(), now())
                """, id, code, uid, personName, projectId);
    }

    private void cleanFixture() {
        jdbc.update("delete from reim_reimbursement where id between 9980 and 9989");
        jdbc.update("delete from cus_contract where id between 9970 and 9979");
        jdbc.update("delete from prj_pricing where project_id between 9960 and 9969");
        jdbc.update("delete from prj_project where id between 9960 and 9969");
        jdbc.update("delete from cus_customer where id between 9950 and 9959");
        jdbc.update("delete from sup_contact where id between 9950 and 9959");
        jdbc.update("delete from sup_supplier where id between 9950 and 9959");
    }
}
