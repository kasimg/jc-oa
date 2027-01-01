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
 * 工单 04 验收测试 (ADR 0027):
 * 合同 (/api/contractTabs, /api/contracts) 与报销 (/api/reimTabs, /api/reimbursements)
 * 分签权限点驱动、老读口同源收口、撤点收窄、历史姓名兜底与供应商隔离边界。
 */
public class ContractReimTabsReadTest extends OaIntegrationTest {

    private static final String PW = "CrTabs123";
    private static final String OWNER_NAME = "合同报销负责人测";
    private static final String OTHER_NAME = "合同报销他人测";
    private static final String ALL_NAME = "合同报销全量测";
    private static final String NONE_NAME = "合同报销无点测";
    private static final String SUP_NAME = "合同报销供应商测";

    private static final long CUST_ID = 984001L;
    private static final long PRJ_ID = 984301L;
    private static final long C_OWNER_ID = 984101L;
    private static final long C_OTHER_ID = 984102L;
    private static final long R_UID_MATCH_ID = 984201L;
    private static final long R_UID_OTHER_SAME_NAME_ID = 984202L;
    private static final long R_LEGACY_NAME_ID = 984203L;
    private static final long R_OTHER_ID = 984204L;

    private Long ownerUid;
    private Long otherUid;
    private Long allUid;

    private String ownerCookie;
    private String allCookie;
    private String bothCookie;
    private String noneCookie;
    private String supCookie;

    @BeforeEach
    void seedFixture() {
        cleanup();
        seedAccounts();
        seedContracts();
        seedReims();
    }

    private void seedAccounts() {
        ownerUid = ensureUser("cr_tab_owner_u", OWNER_NAME, PW);
        otherUid = ensureUser("cr_tab_other_u", OTHER_NAME, PW);
        allUid = ensureUser("cr_tab_all_u", ALL_NAME, PW);
        ownerCookie = login(bindRole("cr_tab_owner_u", OWNER_NAME, "cr_tab_owner_r", "pm", 5,
                "[\"act:contract.tab.owner\",\"act:reim.tab.mine\",\"act:project.tab.pm\"]"));
        allCookie = login(bindRole("cr_tab_all_u", ALL_NAME, "cr_tab_all_r", "finance", 1,
                "[\"act:contract.tab.all\",\"act:reim.tab.all\"]"));
        bothCookie = login(bindRole("cr_tab_both_u", OWNER_NAME, "cr_tab_both_r", "business", 1,
                "[\"act:contract.tab.owner\",\"act:contract.tab.all\",\"act:reim.tab.mine\",\"act:reim.tab.all\"]"));
        noneCookie = login(bindRole("cr_tab_none_u", NONE_NAME, "cr_tab_none_r", "employee", 5, "[]"));
        supCookie = login(bindRole("cr_tab_sup_u", SUP_NAME, "cr_tab_sup_r", "supplier", 5,
                "[\"act:contract.tab.owner\",\"act:contract.tab.all\",\"act:reim.tab.mine\",\"act:reim.tab.all\"]"));
    }

    private void seedContracts() {
        jdbc.update("""
                insert into cus_customer (id, name, code, status, biz_owners, biz_owner)
                OVERRIDING SYSTEM VALUE values (?, '工单04测客户', 'CUS-T04-1', 0, '管理员', '管理员')
                """, CUST_ID);
        jdbc.update("""
                insert into prj_project (id, code, name, status, customer_id, pm, pms, biz_owners, biz_owner,
                    members, assistants, start_on, created_at, updated_at)
                OVERRIDING SYSTEM VALUE values (?, 'T04-P-1', '工单04项目', 1, ?, ?, ?::jsonb, ?::jsonb,
                    ?, '[]'::jsonb, '[]'::jsonb, current_date, now(), now())
                """, PRJ_ID, CUST_ID, OWNER_NAME, "[\"" + OWNER_NAME + "\"]",
                "[\"" + OWNER_NAME + "\"]", OWNER_NAME);
        jdbc.update("""
                insert into cus_contract (id, no, name, kind, customer_id, amount, tax_rate, owner, project_ids,
                    created_at, updated_at)
                OVERRIDING SYSTEM VALUE values (?, 'HT-T04-OWNER', '负责人合同', '单项合同', ?, 10000, 6, ?,
                    ?::jsonb, now(), now())
                """, C_OWNER_ID, CUST_ID, OWNER_NAME, "[\"T04-P-1\"]");
        jdbc.update("""
                insert into cus_contract (id, no, name, kind, customer_id, amount, tax_rate, owner, project_ids,
                    created_at, updated_at)
                OVERRIDING SYSTEM VALUE values (?, 'HT-T04-OTHER', '他人合同', '单项合同', ?, 20000, 6, ?,
                    ?::jsonb, now(), now())
                """, C_OTHER_ID, CUST_ID, OTHER_NAME, "[\"T04-P-1\"]");
    }

    private void seedReims() {
        jdbc.update("""
                insert into reim_reimbursement (id, code, user_id, person_name, dept, amount,
                    reason, fee_type, state, invoice_count, ver, project_id, created_at, updated_at)
                OVERRIDING SYSTEM VALUE values (?, 'BXM-T04-UID', ?, ?, '技术部', 100,
                    'userId命中', 2, 0, 1, 1, ?, now(), now())
                """, R_UID_MATCH_ID, ownerUid, "改名前旧姓名", PRJ_ID);
        jdbc.update("""
                insert into reim_reimbursement (id, code, user_id, person_name, dept, amount,
                    reason, fee_type, state, invoice_count, ver, created_at, updated_at)
                OVERRIDING SYSTEM VALUE values (?, 'BXM-T04-WRONGBY', ?, ?, '技术部', 200,
                    'userId为他人同名', 2, 0, 1, 1, now(), now())
                """, R_UID_OTHER_SAME_NAME_ID, otherUid, OWNER_NAME);
        jdbc.update("""
                insert into reim_reimbursement (id, code, user_id, person_name, dept, amount,
                    reason, fee_type, state, invoice_count, ver, project_id, created_at, updated_at)
                OVERRIDING SYSTEM VALUE values (?, 'BXM-T04-LEGACY', ?, ?, '技术部', 300,
                    '本人userId+姓名命中', 2, 0, 1, 1, ?, now(), now())
                """, R_LEGACY_NAME_ID, ownerUid, OWNER_NAME, PRJ_ID);
        jdbc.update("""
                insert into reim_reimbursement (id, code, user_id, person_name, dept, amount,
                    reason, fee_type, state, invoice_count, ver, project_id, created_at, updated_at)
                OVERRIDING SYSTEM VALUE values (?, 'BXM-T04-OTHER', ?, ?, '财务部', 400,
                    '他人单', 2, 0, 1, 1, ?, now(), now())
                """, R_OTHER_ID, otherUid, OTHER_NAME, PRJ_ID);
    }

    @AfterEach
    void cleanup() {
        jdbc.update("delete from reim_reimbursement where id in (?, ?, ?, ?)",
                R_UID_MATCH_ID, R_UID_OTHER_SAME_NAME_ID, R_LEGACY_NAME_ID, R_OTHER_ID);
        jdbc.update("delete from cus_contract where id in (?, ?)", C_OWNER_ID, C_OTHER_ID);
        jdbc.update("delete from prj_project where id = ?", PRJ_ID);
        jdbc.update("delete from cus_customer where id = ?", CUST_ID);
        for (String roleKey : List.of("cr_tab_owner_r", "cr_tab_all_r", "cr_tab_both_r", "cr_tab_none_r", "cr_tab_sup_r")) {
            jdbc.update("delete from sys_user_role where role_id in (select id from sys_role where role_key = ?)", roleKey);
            jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id in "
                    + "(select id from sys_role where role_key = ?)", roleKey);
            jdbc.update("delete from sys_role where role_key = ?", roleKey);
        }
        jdbc.update("delete from sys_user where username like 'cr_tab_%'");
    }

    @Test
    @DisplayName("合同分签与老读口: owner 仅见本人负责, all 全量, 无点空集, 非法/越权码正确, hiddenColumns 同口径")
    void contractTabsAndLegacyEndpoint() {
        String ownerBody = get("/api/contractTabs?tab=owner", ownerCookie);
        // 无 all 点角色分签回退旧「关联项目」可见集 (ADR 0028): 项目关联的合同均可见
        assertThat(contractNos(ownerBody)).containsExactlyInAnyOrder("HT-T04-OWNER", "HT-T04-OTHER");
        Map<String, Object> tabHidden = JsonPath.parse(ownerBody).read("$.data.hiddenColumns");
        Map<String, Object> legacyHidden = JsonPath.parse(get("/api/contracts", ownerCookie)).read("$.data.hiddenColumns");
        assertThat(tabHidden).isEqualTo(legacyHidden);

        assertThat(code(get("/api/contractTabs?tab=all", ownerCookie))).isEqualTo("CUS-0022");
        assertThat(code(get("/api/contractTabs?tab=owner", allCookie))).isEqualTo("CUS-0022");
        assertThat(code(get("/api/contractTabs?tab=bad", ownerCookie))).isEqualTo("CUS-0021");
        assertThat(code(get("/api/contractTabs", ownerCookie))).isEqualTo("CUS-0021");
        assertThat(code(get("/api/contractTabs?tab=", ownerCookie))).isEqualTo("CUS-0021");

        assertThat(contractNos(get("/api/contractTabs?tab=all", allCookie)))
                .contains("HT-T04-OWNER", "HT-T04-OTHER");
        assertThat(contractNos(get("/api/contracts", allCookie)))
                .contains("HT-T04-OWNER", "HT-T04-OTHER");
        assertThat(contractNos(get("/api/contracts", ownerCookie)))
                .containsExactlyInAnyOrder("HT-T04-OWNER", "HT-T04-OTHER");
        assertThat(contractNos(get("/api/contracts", noneCookie))).isEmpty();
    }

    @Test
    @DisplayName("报销分签与老读口: mine 优先 userId 且空 userId 姓名兜底, 他人同名不命中, 无点空集")
    void reimTabsAndLegacyEndpoint() {
        String mineBody = get("/api/reimTabs?tab=mine", ownerCookie);
        // 无 all 点角色分签回退旧「关联项目」可见集 (ADR 0028): 关联项目的报销均可见 (含他人发起)
        assertThat(reimCodes(mineBody))
                .containsExactlyInAnyOrder("BXM-T04-UID", "BXM-T04-LEGACY", "BXM-T04-OTHER");
        Map<String, Object> tabHidden = JsonPath.parse(mineBody).read("$.data.hiddenColumns");
        Map<String, Object> legacyHidden = JsonPath.parse(get("/api/reimbursements", ownerCookie)).read("$.data.hiddenColumns");
        assertThat(tabHidden).isEqualTo(legacyHidden);

        assertThat(code(get("/api/reimTabs?tab=all", ownerCookie))).isEqualTo("REIM-0010");
        assertThat(code(get("/api/reimTabs?tab=mine", allCookie))).isEqualTo("REIM-0010");
        assertThat(code(get("/api/reimTabs?tab=bad", ownerCookie))).isEqualTo("REIM-0009");
        assertThat(code(get("/api/reimTabs", ownerCookie))).isEqualTo("REIM-0009");
        assertThat(code(get("/api/reimTabs?tab=", ownerCookie))).isEqualTo("REIM-0009");

        assertThat(reimCodes(get("/api/reimTabs?tab=all", allCookie)))
                .contains("BXM-T04-UID", "BXM-T04-WRONGBY", "BXM-T04-LEGACY", "BXM-T04-OTHER");
        assertThat(reimCodes(get("/api/reimbursements", allCookie)))
                .contains("BXM-T04-UID", "BXM-T04-WRONGBY", "BXM-T04-LEGACY", "BXM-T04-OTHER");
        assertThat(reimCodes(get("/api/reimbursements", ownerCookie)))
                .containsExactlyInAnyOrder("BXM-T04-UID", "BXM-T04-LEGACY", "BXM-T04-OTHER");
        assertThat(reimCodes(get("/api/reimbursements", noneCookie))).isEmpty();
    }

    @Test
    @DisplayName("撤点收窄: 撤销 act:contract.tab.all / act:reim.tab.all 后 tab=all 被拒且老读口收窄为个人签")
    void revokeAllPointNarrowsLegacyEndpoint() {
        assertThat(contractNos(get("/api/contracts", bothCookie))).contains("HT-T04-OWNER", "HT-T04-OTHER");
        assertThat(reimCodes(get("/api/reimbursements", bothCookie)))
                .contains("BXM-T04-UID", "BXM-T04-WRONGBY", "BXM-T04-LEGACY", "BXM-T04-OTHER");

        jdbc.update("""
                update sys_field_data f
                   set data = jsonb_set(f.data, '{points}', '["act:contract.tab.owner","act:reim.tab.mine"]'::jsonb, true)
                  from sys_role r
                 where f.biz_object = 'sysadmin.role' and f.biz_id = r.id and r.role_key = 'cr_tab_both_r'
                """);

        assertThat(code(get("/api/contractTabs?tab=all", bothCookie))).isEqualTo("CUS-0022");
        assertThat(code(get("/api/reimTabs?tab=all", bothCookie))).isEqualTo("REIM-0010");
        assertThat(contractNos(get("/api/contracts", bothCookie))).isEmpty();
        assertThat(reimCodes(get("/api/reimbursements", bothCookie))).isEmpty();
    }

    @Test
    @DisplayName("供应商隔离: 即使挂载全部页签权限点, contractTabs 与 reimTabs 均被 denyBases=supplier 拦截")
    void supplierIsDeniedOnTabsEndpoints() {
        for (String path : List.of(
                "/api/contractTabs?tab=owner",
                "/api/contractTabs?tab=all",
                "/api/reimTabs?tab=mine",
                "/api/reimTabs?tab=all")) {
            Object rows = JsonPath.parse(get(path, supCookie)).read("$.data.rows");
            assertThat(rows).as("supplier denied on %s", path).isNull();
        }
    }

    // ---------- helpers ----------

    private List<String> contractNos(String body) {
        List<Map<String, Object>> rows = JsonPath.parse(body).read("$.data.rows");
        return rows.stream().map(r -> String.valueOf(r.get("no"))).toList();
    }

    private List<String> reimCodes(String body) {
        List<Map<String, Object>> rows = JsonPath.parse(body).read("$.data.rows");
        return rows.stream().map(r -> String.valueOf(r.get("id"))).toList();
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
                + "jsonb_build_object('base', ?, 'money', true, 'points', ?::jsonb) "
                + "from sys_role r where r.role_key = ?", base, pointsJson, roleKey);
        jdbc.update("insert into sys_user_role (user_id, role_id) select ?, id from sys_role where role_key = ?",
                uid, roleKey);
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
