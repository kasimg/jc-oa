package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * 工单 01 基线回归测试: 12 个标准角色 × 客户/项目/结算申请/结算单的真 HTTP + Session Cookie 集成基线。
 */
@Tag("data-safety")
public class DataScopeRegressionBaselineTest extends DataScopeTestSupport {

    private static final List<String> ALL_12_ROLES = List.of(
            "admin", "gm", "bdirector", "pdirector", "odirector",
            "business", "finance", "pm", "pa", "hr", "employee", "supplier");
    private static final Set<String> ALL_SCOPE_ROLES = Set.of(
            "admin", "gm", "bdirector", "pdirector", "odirector", "business", "finance", "hr");
    private static final Set<String> SETTLE_ALL_POINT_ROLES = Set.of(
            "admin", "gm", "bdirector", "pdirector", "odirector", "business", "finance", "hr");
    private static final Set<String> PROJECT_ALL_TAB_ROLES = Set.of(
            "admin", "gm", "bdirector", "pdirector", "odirector", "finance", "business", "hr");

    private static final long SUP_A_ID = 9801L;
    private static final long SUP_B_ID = 9802L;
    private static final long CUST_1_ID = 9801L;
    private static final long CUST_2_ID = 9802L;
    private static final long PRJ_PM_ID = 9811L;
    private static final long PRJ_BIZ_ID = 9812L;
    private static final long PRJ_MEM_ID = 9813L;
    private static final long PRJ_AST_ID = 9814L;

    private static final String PRJ_PM_CODE = "BL01-P-PM";
    private static final String PRJ_BIZ_CODE = "BL01-P-BIZ";
    private static final String PRJ_MEM_CODE = "BL01-P-MEM";
    private static final String PRJ_AST_CODE = "BL01-P-AST";
    private static final String SA_PM = "BL01-SA-1";
    private static final String SA_BIZ = "BL01-SA-2";
    private static final String SA_MEM = "BL01-SA-3";
    private static final String SA_AST = "BL01-SA-4";
    private static final String SB_PM = "BL01-SB-1";
    private static final String SB_BIZ = "BL01-SB-2";
    private static final String SB_MEM = "BL01-SB-3";
    private static final String SB_AST = "BL01-SB-4";
    private static final String SB_UNLINKED = "BL01-SB-UNLINKED";

    @BeforeEach
    void setupBaselineFixture() throws IOException {
        getJson("/api/sysadmin/roles");
        cleanFixture();
        createRoleUsers(ALL_12_ROLES, "bl01_", "基线_");
        insertSup(SUP_A_ID, "基线供应商甲", "基线地址", "1380000", userIds.get("supplier"));
        insertSup(SUP_B_ID, "基线供应商乙", "基线地址", "1380000", null);
        insertCustomer(CUST_1_ID, "BL01-C1", "基线客户甲", "甲简称",
                nicks.get("business"), "[\"" + nicks.get("business") + "\"]");
        insertCustomer(CUST_2_ID, "BL01-C2", "基线客户乙", "乙简称", "其他商务", "[\"其他商务\"]");
        seedProjects();
        seedSettleApplies();
        seedSettleBills();
    }

    @Test
    @DisplayName("12 角色基线 · 客户读口与字段脱敏: all 可见 / pm&pa&employee&supplier 整键不发 / hr 掩码")
    void customersBaselineAcross12Roles() {
        for (String role : ALL_12_ROLES) {
            assertCustomerForRole(role);
            assertCustMapForRole(role);
        }
    }

    private void assertCustomerForRole(String role) {
        String body = getAs("/api/customers", cookies.get(role));
        if (ALL_SCOPE_ROLES.contains(role)) {
            List<Map<String, Object>> rows = fixtureRowsByField(body, "code", "BL01-C");
            assertThat(rows).as("role=%s customers", role)
                    .extracting(r -> r.get("code")).containsExactlyInAnyOrder("BL01-C1", "BL01-C2");
            assertThat(JsonPath.<Map<String, Object>>read(body, "$.data.hiddenColumns")).isNotNull();
            Map<String, Object> c1 = rows.stream().filter(r -> "BL01-C1".equals(r.get("code"))).findFirst().orElseThrow();
            if ("hr".equals(role)) {
                assertThat(c1.get("name")).as("hr 客户名 MASK 代号").isEqualTo("BL01-C1");
            }
            if (Set.of("admin", "bdirector", "business", "finance").contains(role)) {
                assertThat(c1.get("name")).as("role=%s 客户名 VISIBLE", role).isEqualTo("基线客户甲");
            }
        } else if ("supplier".equals(role)) {
            assertThat(rowsRaw(body)).as("role=%s customers supplier", role).isNull();
        } else {
            assertThat(JsonPath.<List<Object>>read(body, "$.data.rows")).as("role=%s customers no tab", role).isEmpty();
        }
    }

    private void assertCustMapForRole(String role) {
        String mapBody = getAs("/api/custMap", cookies.get(role));
        if (ALL_SCOPE_ROLES.contains(role)) {
            assertThat(rowsRaw(mapBody)).as("role=%s custMap visible", role).isNotNull();
        } else if ("supplier".equals(role)) {
            assertThat(rowsRaw(mapBody)).as("role=%s custMap denied supplier", role).isNull();
        } else {
            assertThat(JsonPath.<List<Object>>read(mapBody, "$.data.rows")).as("role=%s custMap empty", role).isEmpty();
        }
    }

    @Test
    @DisplayName("12 角色基线 · 项目老读口与 5 签权限点: 持 tab.all 全 4 / 单签按业务关系 / 无签空集 / supplier 按 parties")
    void projectsAndTabsBaselineAcross12Roles() {
        for (String role : ALL_12_ROLES) {
            assertProjectsForRole(role);
        }
        assertThat(fixtureValues(getAs("/api/projectTabs?tab=pm", cookies.get("pm")), "id", "BL01-P-"))
                .containsExactly(PRJ_PM_CODE);
        assertThat(fixtureValues(getAs("/api/projectTabs?tab=biz", cookies.get("business")), "id", "BL01-P-"))
                .containsExactly(PRJ_BIZ_CODE);
        assertThat(fixtureValues(getAs("/api/projectTabs?tab=assistant", cookies.get("pa")), "id", "BL01-P-"))
                .containsExactly(PRJ_AST_CODE);
        assertThat(fixtureValues(getAs("/api/projectTabs?tab=member", cookies.get("admin")), "id", "BL01-P-"))
                .isEmpty();
        assertThat(fixtureValues(getAs("/api/projectTabs?tab=member", cookies.get("employee")), "id", "BL01-P-"))
                .containsExactly(PRJ_MEM_CODE);
    }

    private void assertProjectsForRole(String role) {
        String body = getAs("/api/projects", cookies.get(role));
        List<String> ids = fixtureValues(body, "id", "BL01-P-");
        if (PROJECT_ALL_TAB_ROLES.contains(role)) {
            assertThat(ids).containsExactlyInAnyOrder(PRJ_PM_CODE, PRJ_BIZ_CODE, PRJ_MEM_CODE, PRJ_AST_CODE);
        } else if ("pm".equals(role)) {
            assertThat(ids).containsExactly(PRJ_PM_CODE);
        } else if ("pa".equals(role)) {
            assertThat(ids).containsExactly(PRJ_AST_CODE);
        } else if ("employee".equals(role)) {
            assertThat(ids).containsExactly(PRJ_MEM_CODE);
        } else if ("supplier".equals(role)) {
            assertThat(ids).containsExactlyInAnyOrder(PRJ_PM_CODE, PRJ_MEM_CODE);
        }
        assertThat(JsonPath.<Map<String, Object>>read(body, "$.data.hiddenColumns")).isNotNull();
        String allTab = getAs("/api/projectTabs?tab=all", cookies.get(role));
        if ("supplier".equals(role)) {
            assertThat(deniedOrNullRows(allTab, "PRJ-0067")).isTrue();
        } else if (PROJECT_ALL_TAB_ROLES.contains(role)) {
            assertThat(fixtureValues(allTab, "id", "BL01-P-"))
                    .containsExactlyInAnyOrder(PRJ_PM_CODE, PRJ_BIZ_CODE, PRJ_MEM_CODE, PRJ_AST_CODE);
        } else {
            assertThat(code(allTab)).isEqualTo("PRJ-0067");
        }
    }

    @Test
    @DisplayName("12 角色基线 · 结算申请老读口与 4 签: all 全 4 / mine 连带 / supplier 仅本家")
    void settleAppliesAndMyTabsBaselineAcross12Roles() {
        for (String role : ALL_12_ROLES) {
            List<String> ids = fixtureValues(getAs("/api/settleApplies", cookies.get(role)), "id", "BL01-SA-");
            if (ALL_SCOPE_ROLES.contains(role)) {
                assertThat(ids).containsExactlyInAnyOrder(SA_PM, SA_BIZ, SA_MEM, SA_AST);
            } else if ("pm".equals(role)) {
                assertThat(ids).containsExactly(SA_PM);
            } else if ("pa".equals(role)) {
                assertThat(ids).containsExactly(SA_AST);
            } else if ("employee".equals(role)) {
                assertThat(ids).containsExactly(SA_MEM);
            } else if ("supplier".equals(role)) {
                assertThat(ids).containsExactlyInAnyOrder(SA_PM, SA_MEM);
            }
            String allTab = getAs("/api/mySettleApplies?tab=all", cookies.get(role));
            if ("supplier".equals(role)) {
                assertThat(deniedOrNullRows(allTab, "STL-0037")).isTrue();
            } else if (SETTLE_ALL_POINT_ROLES.contains(role)) {
                assertThat(fixtureValues(allTab, "id", "BL01-SA-"))
                        .containsExactlyInAnyOrder(SA_PM, SA_BIZ, SA_MEM, SA_AST);
            } else {
                assertThat(code(allTab)).isEqualTo("STL-0037");
            }
        }
        assertThat(fixtureValues(getAs("/api/mySettleApplies?tab=mine", cookies.get("pm")), "id", "BL01-SA-"))
                .containsExactly(SA_PM);
        assertThat(fixtureValues(getAs("/api/mySettleApplies?tab=biz", cookies.get("business")), "id", "BL01-SA-"))
                .containsExactly(SA_BIZ);
        assertThat(fixtureValues(getAs("/api/mySettleApplies?tab=mine", cookies.get("employee")), "id", "BL01-SA-"))
                .containsExactly(SA_MEM);
    }

    @Test
    @DisplayName("12 角色基线 · 结算单并集裁行: all 含未挂单共 5 / mine 按项目并集且无 projectIds / supplier 仅本家")
    void settleBillsBaselineAcross12Roles() {
        for (String role : ALL_12_ROLES) {
            String body = getAs("/api/settleBills", cookies.get(role));
            List<Map<String, Object>> rows = fixtureRowsByField(body, "id", "BL01-SB-");
            List<String> ids = rows.stream().map(r -> String.valueOf(r.get("id"))).toList();
            if (ALL_SCOPE_ROLES.contains(role)) {
                assertThat(ids).containsExactlyInAnyOrder(SB_PM, SB_BIZ, SB_MEM, SB_AST, SB_UNLINKED);
            } else if ("pm".equals(role)) {
                assertThat(ids).containsExactly(SB_PM);
            } else if ("pa".equals(role)) {
                assertThat(ids).containsExactly(SB_AST);
            } else if ("employee".equals(role)) {
                assertThat(ids).containsExactly(SB_MEM);
            } else if ("supplier".equals(role)) {
                assertThat(ids).containsExactlyInAnyOrder(SB_PM, SB_MEM);
            }
            if (!rows.isEmpty()) {
                assertThat(rows.get(0)).as("role=%s projectIds 不上 wire", role).doesNotContainKey("projectIds");
            }
        }
    }

    @Test
    @DisplayName("供应商 self 白名单与核心写闸基线: 非白名单整键不发 / pm 越权改项目被拒 PRJ-0001")
    void supplierWhitelistAndWriteGatesBaseline() {
        String supCookie = cookies.get("supplier");
        for (String key : List.of("customers", "custMap", "contracts", "reimbursements", "urgeLogs",
                "projectTabs", "mySettleApplies", "inquiries", "pricingHistory")) {
            String path = switch (key) {
                case "projectTabs" -> "/api/projectTabs?tab=pm";
                case "mySettleApplies" -> "/api/mySettleApplies?tab=mine";
                default -> "/api/" + key;
            };
            String respBody = getAs(path, supCookie);
            if (JsonPath.parse(respBody).read("$.data") == null) {
                assertThat(code(respBody)).isIn("OK", "PRJ-0067", "STL-0037");
            } else {
                assertThat(rowsRaw(respBody)).as("supplier %s must be null", key).isNull();
            }
        }
        assertThat(code(postAs("/api/project/update", cookies.get("pm"),
                Map.of("id", PRJ_BIZ_CODE, "name", "越权修改尝试", "started", "2026-10-01")))).isEqualTo("PRJ-0001");
        assertThat(code(postAs("/api/settle/biz-return-preview", cookies.get("business"),
                Map.of("reason", "基线测试", "items", List.of(Map.of("id", SA_PM)))))).isEqualTo("STL-0076");
    }

    private void seedProjects() {
        insertProjectWithPricing(PRJ_PM_ID, PRJ_PM_CODE, "基线项目PM", CUST_1_ID,
                nicks.get("pm"), "[\"" + nicks.get("pm") + "\"]", "[\"其他商务\"]", "其他商务", "[\"其他成员\"]", "[]", SUP_A_ID);
        insertProjectWithPricing(PRJ_BIZ_ID, PRJ_BIZ_CODE, "基线项目商务", CUST_1_ID,
                "其他经理", "[\"其他经理\"]", "[\"" + nicks.get("business") + "\"]", nicks.get("business"), "[\"其他成员\"]", "[]", SUP_B_ID);
        insertProjectWithPricing(PRJ_MEM_ID, PRJ_MEM_CODE, "基线项目成员", CUST_2_ID,
                "其他经理", "[\"其他经理\"]", "[\"其他商务\"]", "其他商务", "[\"" + nicks.get("pm") + "\",\"" + nicks.get("employee") + "\"]", "[]", SUP_A_ID);
        insertProjectWithPricing(PRJ_AST_ID, PRJ_AST_CODE, "基线项目助理", CUST_2_ID,
                "其他经理", "[\"其他经理\"]", "[\"其他商务\"]", "其他商务", "[\"其他成员\"]", "[\"" + nicks.get("pa") + "\"]", SUP_B_ID);
    }

    private void seedSettleApplies() {
        insertApply(9821L, SA_PM, SUP_A_ID, "基线供应商甲", PRJ_PM_ID, "基线项目PM", userIds.get("pm"), nicks.get("pm"), 1);
        insertApply(9822L, SA_BIZ, SUP_B_ID, "基线供应商乙", PRJ_BIZ_ID, "基线项目商务", userIds.get("business"), nicks.get("business"), 1);
        insertApply(9823L, SA_MEM, SUP_A_ID, "基线供应商甲", PRJ_MEM_ID, "基线项目成员", userIds.get("employee"), nicks.get("employee"), 5);
        insertApply(9824L, SA_AST, SUP_B_ID, "基线供应商乙", PRJ_AST_ID, "基线项目助理", userIds.get("pa"), nicks.get("pa"), 5);
    }

    private void insertApply(long id, String code, long supId, String supName, long projectId, String projectName,
            Long createdBy, String initName, int status) {
        jdbc.update("""
                insert into settle_apply (id, code, project_id, project_name, supplier_id, supplier_name,
                    period, pay_month, pay_way, payer_id, payer_name, status, version, amount_total,
                    bonus_total, initiator_name, created_by, created_at, updated_at)
                OVERRIDING SYSTEM VALUE
                values (?, ?, ?, ?, ?, ?, '2026-10', '2026-10', 3, 1, '镇江嘉创', ?, 1, 100, 0, ?, ?, now(), now())
                """, id, code, projectId, projectName, supId, supName, status, initName, createdBy);
    }

    private void seedSettleBills() {
        insertBill(9831L, SB_PM, SUP_A_ID, "基线供应商甲", "2026-10", 9821L);
        insertBill(9832L, SB_BIZ, SUP_B_ID, "基线供应商乙", "2026-10", 9822L);
        insertBill(9833L, SB_MEM, SUP_A_ID, "基线供应商甲", "2026-11", 9823L);
        insertBill(9834L, SB_AST, SUP_B_ID, "基线供应商乙", "2026-11", 9824L);
        insertBill(9835L, SB_UNLINKED, SUP_B_ID, "基线供应商乙", "2026-12", null);
    }

    private void insertBill(long id, String code, long supId, String supName, String payMonth, Long applyId) {
        jdbc.update("""
                insert into settle_bill (id, code, supplier_id, supplier_name, payer_id, payer_name,
                    pay_month, periods, amount, status, stamp_count, invoice_count, generated_by_name,
                    account_id, bank_snapshot, account_snapshot, amount_mid, amount_end, paid_amount,
                    cost_node_id, created_by, created_at, updated_at)
                OVERRIDING SYSTEM VALUE
                values (?, ?, ?, ?, 1, '镇江嘉创', ?, ?::jsonb, 100, 2, 0, 0, '基线生成', 1,
                    '工商银行基线分行', '6222****0001', 0, 100, 0,
                    (select id from exp_node where code = 'E2-4'), ?, now(), now())
                """, id, code, supId, supName, payMonth, "[\"" + payMonth + "\"]", userIds.get("admin"));
        if (applyId != null) {
            jdbc.update("insert into settle_bill_apply (bill_id, apply_id) values (?, ?)", id, applyId);
        }
    }

    private void cleanFixture() {
        jdbc.update("delete from settle_bill_apply where bill_id between 9830 and 9839");
        jdbc.update("delete from settle_bill where id between 9830 and 9839");
        jdbc.update("delete from settle_apply where id between 9820 and 9829");
        jdbc.update("delete from prj_pricing where project_id between 9810 and 9819");
        jdbc.update("delete from prj_project where id between 9810 and 9819");
        jdbc.update("delete from cus_customer where id between 9800 and 9809");
        jdbc.update("delete from sup_contact where id between 9800 and 9809");
        jdbc.update("delete from sup_supplier where id between 9800 and 9809");
    }
}
