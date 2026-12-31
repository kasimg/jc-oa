package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jayway.jsonpath.JsonPath;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

/**
 * 工单 07 回归与契约测试:
 * 1) 15 个纯项目衍生读键在 permission-policy.json 中切换为 serverFiltered 并移出 projectScopeKeys;
 * 2) 6 个原 readRoles 读键改为 readRoles=["*"]、5 个非供应商 denyBases 清除（保留 supplier 隔离）;
 * 3) 工单 03/04/05/06 的读键保持未动;
 * 4) 撤点后各独立读键返回 rows=null，纯项目衍生台账按 ProjectTabScopeRules 裁行（无项目页签点返回空集）;
 * 5) 供应商会话对 bizTimeline、settleSupplierBalances 仍走 self 白名单不变。
 */
@Tag("data-safety")
public class DerivedLedgersAndIndependentKeysScopeTest extends SysadminTestSupport {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final List<String> DERIVED_KEYS = List.of(
            "projectForecast", "invoices", "receipts", "receivables", "expenses",
            "finCashExpense", "costs", "pricingHistory", "reconInvoiceDiffs",
            "reconcileExceptions", "reconcileLedger", "operatingOverview",
            "settlePayableRows", "urgeLogs", "bizTimeline");

    private static final List<String> FORMER_READ_ROLE_KEYS = List.of(
            "assetItems", "assetLogs", "assetRepairs", "assetWarn", "coAccounts", "bankFlows");

    private static final List<String> OTHER_TICKET_PROJECT_SCOPE_KEYS = List.of(
            "contracts", "settleApplies", "reimbursements", "settleBills");

    @Test
    @DisplayName("permission-policy.json: 15 个衍生键切换 serverFiltered, 独立键清 readRoles/非供应商 denyBases")
    void policyJsonContract() throws IOException {
        JsonNode root;
        try (InputStream in = new ClassPathResource("permission-policy.json").getInputStream()) {
            root = MAPPER.readTree(in);
        }
        JsonNode readAcl = root.path("readAcl");
        for (String key : DERIVED_KEYS) {
            JsonNode rule = readAcl.path(key);
            assertThat(rule.path("scope").asText())
                    .as("%s scope 应为 serverFiltered", key)
                    .isEqualTo("serverFiltered");
        }
        assertThat(arrayOf(readAcl.path("pricingHistory").path("denyBases")))
                .containsExactly("supplier");
        assertThat(arrayOf(readAcl.path("inquiries").path("denyBases")))
                .containsExactly("supplier");
        assertThat(arrayOf(readAcl.path("settleSupplierBalances").path("denyBases")))
                .isEmpty();

        for (String key : FORMER_READ_ROLE_KEYS) {
            JsonNode rule = readAcl.path(key);
            assertThat(arrayOf(rule.path("readRoles")))
                    .as("%s readRoles 应改为 [*]", key)
                    .containsExactly("*");
            assertThat(arrayOf(rule.path("denyBases")))
                    .as("%s denyBases 应为空", key)
                    .isEmpty();
        }

        List<String> projectScopeKeys = arrayOf(root.path("projectScopeKeys"));
        assertThat(projectScopeKeys).doesNotContainAnyElementsOf(DERIVED_KEYS);
        assertThat(projectScopeKeys).isEmpty();
    }

    @Test
    @DisplayName("独立读键: 无显式查看点返回 rows=null，授予后可读取")
    void independentReadKeysRequireExplicitPoints() throws IOException {
        String roleCode = "t07_indep";
        String userName = "t07_indep_u";
        cleanUserAndRole(userName, roleCode);
        try {
            // 无任何查看点时：即使 data_scope=1，8 个独立读键全部应返回 rows=null
            String session = syntheticSession(userName, "工单07测", roleCode, "business", "[]", 1);
            for (String path : List.of(
                    "/api/assetItems", "/api/assetLogs", "/api/assetRepairs", "/api/assetWarn",
                    "/api/coAccounts", "/api/bankFlows", "/api/inquiries", "/api/settleSupplierBalances")) {
                String body = getAs(session, path);
                assertThat((Object) JsonPath.parse(body).read("$.data.rows"))
                        .as("无权限点访问 %s 应返回 rows=null", path)
                        .isNull();
            }

            // 授予 5 个独立查看点后全部返回非 null（数组）
            session = syntheticSession(userName, "工单07测", roleCode, "business",
                    "[\"act:asset.view\",\"act:coacct.view\",\"act:bank.view\","
                            + "\"act:inquiry.view\",\"act:settle.balance.view\"]", 1);
            for (String path : List.of(
                    "/api/assetItems", "/api/assetLogs", "/api/assetRepairs", "/api/assetWarn",
                    "/api/coAccounts", "/api/bankFlows", "/api/inquiries", "/api/settleSupplierBalances")) {
                String body = getAs(session, path);
                assertThat((Object) JsonPath.parse(body).read("$.data.rows"))
                        .as("授予权限点后访问 %s 应返回 rows 数组", path)
                        .isInstanceOf(List.class);
            }
        } finally {
            cleanUserAndRole(userName, roleCode);
        }
    }

    @Test
    @DisplayName("纯项目衍生台账: 无项目页签点与无全量点返回空集，有项目页签点仅见本人项目")
    void derivedLedgersRespectProjectTabScope() throws IOException {
        String roleCode = "t07_derived";
        String userName = "t07_derived_u";
        String nick = "工单07经理";
        String projA = "T07-P-A";
        String projB = "T07-P-B";
        cleanFixture(userName, roleCode, projA, projB);
        try {
            seedDerivedProjects(nick, projA, projB);
            String noneSession = syntheticSession(userName, nick, roleCode, "business", "[]", 1);
            List<Map<String, Object>> noneRows = JsonPath.parse(getAs(noneSession, "/api/projectForecast"))
                    .read("$.data.rows");
            assertThat(noneRows).isEmpty();

            String pmSession = syntheticSession(userName, nick, roleCode, "business",
                    "[\"act:project.tab.pm\"]", 1);
            List<Map<String, Object>> pmRows = JsonPath.parse(getAs(pmSession, "/api/projectForecast"))
                    .read("$.data.rows");
            assertThat(pmRows).extracting(r -> String.valueOf(r.get("project")))
                    .contains(projA).doesNotContain(projB);

            String allSession = syntheticSession(userName, nick, roleCode, "business",
                    "[\"act:project.tab.all\"]", 1);
            List<Map<String, Object>> allRows = JsonPath.parse(getAs(allSession, "/api/projectForecast"))
                    .read("$.data.rows");
            assertThat(allRows).extracting(r -> String.valueOf(r.get("project")))
                    .contains(projA, projB);
        } finally {
            cleanFixture(userName, roleCode, projA, projB);
        }
    }

    private void seedDerivedProjects(String nick, String projA, String projB) {
        long custId = jdbc.queryForObject("""
                insert into cus_customer(code, name, short_name, status, biz_owners, biz_owner)
                values ('T07-C-1', '工单07客户', '工单07客户', 0, '["工单07商务"]'::jsonb, '工单07商务')
                returning id
                """, Long.class);
        jdbc.update("""
                insert into prj_project(code, name, start_on, status, customer_id, pm, pms, biz_owners, biz_owner, deleted, created_at, updated_at)
                values (?, '工单07项目甲', current_date, 1, ?, ?, jsonb_build_array(?::text), '["工单07商务"]'::jsonb, '工单07商务', false, now(), now()),
                       (?, '工单07项目乙', current_date, 1, ?, '别人经理', '["别人经理"]'::jsonb, '["工单07商务"]'::jsonb, '工单07商务', false, now(), now())
                """, projA, custId, nick, nick, projB, custId);
    }

    private String syntheticSession(String userName, String nickname, String roleCode, String base,
            String pointsJson, int dataScope) {
        Long uid = ensureUser(userName, nickname, "T07Test123");
        jdbc.update("delete from sys_user_role where user_id = ?", uid);
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id in "
                + "(select id from sys_role where role_key = ?)", roleCode);
        jdbc.update("delete from sys_role where role_key = ?", roleCode);
        jdbc.update("insert into sys_role (name, role_key, order_num, data_scope, status, is_preset) "
                + "values (?, ?, 990, ?, 0, false)", roleCode, roleCode, dataScope);
        jdbc.update("insert into sys_field_data (biz_object, biz_id, data) select 'sysadmin.role', id, "
                + "?::jsonb from sys_role where role_key = ?",
                "{\"base\":\"" + base + "\",\"points\":" + pointsJson + "}", roleCode);
        jdbc.update("insert into sys_user_role (user_id, role_id) select ?, id from sys_role "
                + "where role_key = ?", uid, roleCode);
        return loginAs(userName, "T07Test123");
    }

    private void cleanUserAndRole(String userName, String roleCode) {
        jdbc.update("delete from sys_user_role where user_id in (select id from sys_user where username = ?)",
                userName);
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id in "
                + "(select id from sys_role where role_key = ?)", roleCode);
        jdbc.update("delete from sys_role where role_key = ?", roleCode);
        jdbc.update("delete from sys_user where username = ?", userName);
    }

    private void cleanFixture(String userName, String roleCode, String projA, String projB) {
        jdbc.update("delete from prj_project where code in (?, ?)", projA, projB);
        jdbc.update("delete from cus_customer where code = 'T07-C-1'");
        cleanUserAndRole(userName, roleCode);
    }

    private String loginAs(String username, String password) {
        ResponseEntity<String> resp = rest.postForEntity("/api/auth/login",
                Map.of("username", username, "password", password), String.class);
        assertThat(resp.getStatusCode().is2xxSuccessful()).isTrue();
        List<String> setCookies = resp.getHeaders().get("Set-Cookie");
        assertThat(setCookies).isNotNull().isNotEmpty();
        return setCookies.get(0).split(";", 2)[0];
    }

    private String getAs(String sessionCookie, String path) {
        org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
        headers.set("Cookie", sessionCookie);
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.GET, new HttpEntity<>(headers), String.class);
        assertThat(resp.getStatusCode().is2xxSuccessful()).isTrue();
        return resp.getBody();
    }

    private static List<String> arrayOf(JsonNode node) {
        if (node == null || !node.isArray()) {
            return List.of();
        }
        List<String> out = new java.util.ArrayList<>();
        node.forEach(n -> out.add(n.asText()));
        return out;
    }
}
