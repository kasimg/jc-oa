package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 工单 03 · 客户与客户映射页签权限化 HTTP 级测试:
 * GET /api/customerTabs?tab=biz|all 与 GET /api/customers 同源收口 + custMap 显式点控制。
 */
public class CustomerTabsReadTest extends CustomerTestSupport {

    private static final String PW = "CustTabs123";
    private static final String BIZ_A = "林川客户签测";
    private static final String BIZ_B = "陈珊客户签测";
    private static final String ALL_NAME = "全量客户签测";
    private static final String NONE_NAME = "无签客户签测";

    private String bizACookie;
    private String allCookie;
    private String noneCookie;
    private String mapCookie;
    private String noMapCookie;

    @BeforeEach
    void seedFixture() {
        cleanFixtures();
        insertCustomerWithBiz("CTAB-A", "客户签测甲", BIZ_A, "[\"" + BIZ_A + "\"]");
        insertCustomerWithBiz("CTAB-B", "客户签测乙", BIZ_B, "[\"" + BIZ_B + "\"]");
        bizACookie = login(bindRole("ctab_biz_a_u", BIZ_A, "ctab_biz_a_r", "business", 1,
                "[\"act:customer.tab.biz\"]"));
        allCookie = login(bindRole("ctab_all_u", ALL_NAME, "ctab_all_r", "business", 1,
                "[\"act:customer.tab.all\"]"));
        noneCookie = login(bindRole("ctab_none_u", NONE_NAME, "ctab_none_r", "employee", 5,
                "[]"));
        mapCookie = login(bindRole("ctab_map_u", "映射有权限", "ctab_map_r", "employee", 5,
                "[\"act:customer.map.view\"]"));
        noMapCookie = login(bindRole("ctab_nomap_u", "映射无权限", "ctab_nomap_r", "employee", 5,
                "[]"));
    }

    @AfterEach
    void cleanFixtures() {
        jdbc.update("delete from cus_customer where code like 'CTAB-%'");
    }

    @Test
    @DisplayName("customerTabs biz 签: 仅返回 bizOwners/bizOwner 含本人的客户; hiddenColumns 同 customers")
    void bizTabMatchesBizOwner() {
        String body = get("/api/customerTabs?tab=biz", bizACookie);
        List<Map<String, Object>> rows = JsonPath.parse(body).read("$.data.rows");
        assertThat(rows).extracting(r -> r.get("code")).containsExactly("CTAB-A");
        Map<String, Object> tabHidden = JsonPath.parse(body).read("$.data.hiddenColumns");
        Map<String, Object> custHidden = JsonPath.parse(get("/api/customers", bizACookie))
                .read("$.data.hiddenColumns");
        assertThat(tabHidden).isEqualTo(custHidden);
    }

    @Test
    @DisplayName("customerTabs all 签: 返回全量客户, 与 /api/customers 同源")
    void allTabReturnsAllCustomers() {
        String body = get("/api/customerTabs?tab=all", allCookie);
        List<Map<String, Object>> allRows = JsonPath.parse(body).read("$.data.rows");
        assertThat(allRows).extracting(r -> r.get("code")).contains("CTAB-A", "CTAB-B");
        List<Map<String, Object>> legacyRows = JsonPath.parse(get("/api/customers", allCookie))
                .read("$.data.rows");
        assertThat(allRows).extracting(r -> r.get("id"))
                .containsExactlyElementsOf(legacyRows.stream().map(r -> r.get("id")).toList());
    }

    @Test
    @DisplayName("拒例: 无对应页签点报 CUS-0020; 非法/缺/空 tab 报 CUS-0019")
    void tabGatesReject() {
        assertThat(code(get("/api/customerTabs?tab=all", bizACookie))).isEqualTo("CUS-0020");
        assertThat(code(get("/api/customerTabs?tab=biz", noneCookie))).isEqualTo("CUS-0020");
        assertThat(code(get("/api/customerTabs?tab=all", noneCookie))).isEqualTo("CUS-0020");
        assertThat(code(get("/api/customerTabs?tab=foo", allCookie))).isEqualTo("CUS-0019");
        assertThat(code(get("/api/customerTabs", allCookie))).isEqualTo("CUS-0019");
        assertThat(code(get("/api/customerTabs?tab=", allCookie))).isEqualTo("CUS-0019");
    }

    @Test
    @DisplayName("老读口 /api/customers 同源收口: all=全量 / 仅 biz=本人商务 / 两签均无=[]")
    void legacyCustomersFollowsTabPoints() {
        List<Map<String, Object>> bizRows = JsonPath.parse(get("/api/customers", bizACookie))
                .read("$.data.rows");
        assertThat(bizRows).extracting(r -> r.get("code")).containsExactly("CTAB-A");
        List<Map<String, Object>> noneRows = JsonPath.parse(get("/api/customers", noneCookie))
                .read("$.data.rows");
        assertThat(noneRows).isEmpty();
    }

    @Test
    @DisplayName("撤点验证: 撤掉 act:customer.tab.all 后 tab=all 被拒且 /api/customers 不再返回他人客户")
    void revokingAllPointRestrictsRead() {
        String user = bindRole("ctab_revoke_u", BIZ_A, "ctab_revoke_r", "business", 1,
                "[\"act:customer.tab.biz\",\"act:customer.tab.all\"]");
        String session = login(user);
        List<Map<String, Object>> before = JsonPath.parse(get("/api/customers", session))
                .read("$.data.rows");
        assertThat(before).extracting(r -> r.get("code")).contains("CTAB-A", "CTAB-B");
        assertThat(code(get("/api/customerTabs?tab=all", session))).isEqualTo("OK");

        jdbc.update("""
                update sys_field_data set data = '{"base":"business","points":["act:customer.tab.biz"]}'::jsonb
                 where biz_object = 'sysadmin.role'
                   and biz_id in (select id from sys_role where role_key = 'ctab_revoke_r')
                """);
        assertThat(code(get("/api/customerTabs?tab=all", session))).isEqualTo("CUS-0020");
        List<Map<String, Object>> after = JsonPath.parse(get("/api/customers", session))
                .read("$.data.rows");
        assertThat(after).extracting(r -> r.get("code")).containsExactly("CTAB-A");
    }

    @Test
    @DisplayName("custMap 显式权限点控制: 持 act:customer.map.view 可见; 无点非供应商返回 []")
    void custMapControlledByExplicitPoint() {
        assertThat(JsonPath.<List<Object>>read(get("/api/custMap", mapCookie), "$.data.rows")).isNotNull();
        assertThat(JsonPath.<List<Object>>read(get("/api/custMap", noMapCookie), "$.data.rows")).isEmpty();
    }

    // ---------- 夹具 ----------

    private void insertCustomerWithBiz(String code, String name, String bizOwner, String bizOwnersJson) {
        jdbc.update("""
                insert into cus_customer (code, name, short_name, industry, biz_owner, biz_owners, status, created_at, updated_at)
                values (?, ?, ?, '', ?, ?::jsonb, 1, now(), now())
                """, code, name, name, bizOwner, bizOwnersJson);
    }

    private String bindRole(String username, String nickname, String roleKey, String base,
            int dataScope, String pointsJson) {
        Long uid = ensureUser(username, nickname, PW);
        jdbc.update("delete from sys_user_role where user_id = ?", uid);
        jdbc.update("delete from sys_user_role where role_id in (select id from sys_role where role_key = ?)",
                roleKey);
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id in "
                + "(select id from sys_role where role_key = ?)", roleKey);
        jdbc.update("delete from sys_role where role_key = ?", roleKey);
        jdbc.update("insert into sys_role (name, role_key, order_num, data_scope, status, is_preset) "
                + "values (?, ?, 996, ?, 0, false)", roleKey, roleKey, dataScope);
        jdbc.update("insert into sys_field_data (biz_object, biz_id, data) select 'sysadmin.role', r.id, "
                + "?::jsonb from sys_role r where r.role_key = ?",
                "{\"base\":\"" + base + "\",\"points\":" + pointsJson + "}", roleKey);
        jdbc.update("insert into sys_user_role (user_id, role_id) select ?, id from sys_role "
                + "where role_key = ?", uid, roleKey);
        return username;
    }

    private String login(String username) {
        return loginSession(username, PW);
    }

    private String get(String path, String session) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }
}
