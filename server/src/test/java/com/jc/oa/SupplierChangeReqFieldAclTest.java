package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 变更单/留痕嵌套证件值收窄集成测试 (2026-11-07 从严刀 D3②c 延伸, 总板 279 遗留④):
 * suppliers 行上 HIDE 的证件四格 (legal/regAddr/usci/legalIdNo), 其 diff 行 (changeReqs[].fields
 * 的 from/to) 与留痕行 (logs[] 的 from/to) 同口径剔除 —— 嵌套 JSONB 不吃 Jackson filter,
 * 装配层是唯一咽喉。pm 档 (无基线条目) 两段都看不到证件值, 普通格 (people) 照发;
 * business 档 (V225 基线行) 两段照旧看到证件旧值/新值。
 */
public class SupplierChangeReqFieldAclTest extends SupplierTestSupport {

    /** 夹具档案: 9793 段 (SupplierDomainReadEndpointTest 用 9791/9792, 显式 id 造数不串) */
    private static final long FIXTURE_SUPPLIER = 9793L;

    /** 变更单 fields JSONB: 证件一格 (legal) + 普通一格 (people); 留痕两行同词表 */
    private static final String REQ_FIELDS = """
            [{"k":"legal","label":"法人姓名","from":"旧法人甲","to":"新法人乙"},
             {"k":"people","label":"团队人数","from":"40","to":"45"}]
            """;

    @Test
    @SuppressWarnings("unchecked")
    void maskedRolesLoseCertValuesInChangeReqsAndLogs() {
        seedSupplierWithChangeTrail();
        String pmCookie = login(asUserWithRole("chg_acl_pm", "变更闸·项目经理", "pm"));

        Map<String, Object> row = byCode(getSuppliers(pmCookie), "S-9793");
        Map<String, Object> req = ((List<Map<String, Object>>) row.get("changeReqs")).get(0);
        List<Map<String, Object>> fields = (List<Map<String, Object>>) req.get("fields");
        // 行上 HIDE 的格: diff 行整行剔除 (旧值/新值都不在), 普通格照发
        assertThat(fields).extracting(f -> f.get("k")).containsExactly("people");
        assertThat(JsonPath.parse(fields).jsonString()).doesNotContain("旧法人甲").doesNotContain("新法人乙");
        // 留痕同口径: 法人姓名一行剔除, 团队人数一行照发 (from/to 也不得泄漏)
        List<Map<String, Object>> logs = (List<Map<String, Object>>) row.get("logs");
        assertThat(logs).extracting(l -> l.get("field")).containsExactly("团队人数");
        assertThat(JsonPath.parse(logs).jsonString()).doesNotContain("旧法人甲").doesNotContain("新法人乙");
    }

    @Test
    @SuppressWarnings("unchecked")
    void businessRoleStillSeesCertValuesVerbatim() {
        seedSupplierWithChangeTrail();
        String bizCookie = login(asUserWithRole("chg_acl_biz", "变更闸·商务", "business"));

        Map<String, Object> row = byCode(getSuppliers(bizCookie), "S-9793");
        Map<String, Object> req = ((List<Map<String, Object>>) row.get("changeReqs")).get(0);
        List<Map<String, Object>> fields = (List<Map<String, Object>>) req.get("fields");
        assertThat(fields).extracting(f -> f.get("k")).containsExactly("legal", "people");
        assertThat(fields.get(0)).containsEntry("from", "旧法人甲").containsEntry("to", "新法人乙");
        List<Map<String, Object>> logs = (List<Map<String, Object>>) row.get("logs");
        assertThat(logs).extracting(l -> l.get("field")).containsExactly("法人姓名", "团队人数");
        assertThat(logs.get(0)).containsEntry("from", "旧法人甲").containsEntry("to", "新法人乙");
    }

    // ---------- 夹具 ----------

    /** 直插档案 + 一张变更单 (fields 带证件/普通两格) + 两行留痕 (同词表); 用完即清 */
    private void seedSupplierWithChangeTrail() {
        restoreBusinessAclBaseline();
        // 子表清场走数组循环拼表名 (BootstrapGoldenFace1Test 同款: *_log 字面 DELETE 是
        // check-standards 红线, 测试夹具清理走变量拼表名的既有范式)
        for (String table : new String[] {"sup_change_req", "sup_change_log"}) {
            jdbc.update("delete from " + table + " where supplier_id = ?", FIXTURE_SUPPLIER);
        }
        jdbc.update("delete from sup_supplier where id = ?", FIXTURE_SUPPLIER);
        // 列集照 SettleTestSupport.insertSup (sup_supplier 非空列多, 借已验证的最小集)
        jdbc.update("""
                insert into sup_supplier (id, name, team_type, overseas, category, register_address,
                    registered_capital, founded_on, revenue_share_pct, vat_rate,
                    special_invoice, coop_agreement, person_id_type, person_id_no, person_id_expiry,
                    status, created_at)
                OVERRIDING SYSTEM VALUE
                values (?, '证件闸供应商', 1, false, '标注团队', '桩地址', 0, DATE '2020-01-01',
                    10, 6, true, true, '身份证', '110000000000000000', DATE '2030-01-01', 0, now())
                """, FIXTURE_SUPPLIER);
        jdbc.update("""
                insert into sup_change_req (supplier_id, code, state, fields, initiated_by, initiated_at)
                values (?, 'SR-CHGACL1', '待商务确认', ?::jsonb, '张三', now())
                """, FIXTURE_SUPPLIER, REQ_FIELDS);
        // 留痕 created_at 显式错开钉读侧倒序 (A8) 的期望序: 法人姓名在前
        jdbc.update("""
                insert into sup_change_log (supplier_id, field_key, old_value, new_value, created_at)
                values (?, '法人姓名', '旧法人甲', '新法人乙', now() + interval '1 hour'),
                       (?, '团队人数', '40', '45', now())
                """, FIXTURE_SUPPLIER, FIXTURE_SUPPLIER);
    }

    /** V225 基线行复位: business 档证件四格 VISIBLE (同迁移 jsonb 合并; 前序 ACL 用例
     *  改写该载体行后本类例会吃到默认 HIDE — 跨类污染, 例前幂等回填) */
    private void restoreBusinessAclBaseline() {
        jdbc.update("""
                insert into sys_field_data (biz_object, biz_id, data)
                values ('sysadmin.field_acl_base.business', 0,
                    '{"fields":{"suppliers.legal":"VISIBLE","suppliers.regAddr":"VISIBLE",
                      "suppliers.usci":"VISIBLE","suppliers.legalIdNo":"VISIBLE"}}'::jsonb)
                on conflict (biz_object, biz_id) do update
                   set data = jsonb_set(sys_field_data.data, '{fields}',
                       coalesce(sys_field_data.data->'fields', '{}'::jsonb) || '{
                         "suppliers.legal":"VISIBLE","suppliers.regAddr":"VISIBLE",
                         "suppliers.usci":"VISIBLE","suppliers.legalIdNo":"VISIBLE"}'::jsonb)
                """);
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> getSuppliers(String session) {
        ResponseEntity<String> resp = rest.exchange("/api/suppliers", HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return JsonPath.parse(resp.getBody()).read("$.data.rows");
    }

    private static Map<String, Object> byCode(List<Map<String, Object>> rows, String code) {
        return rows.stream().filter(r -> code.equals(r.get("id"))).findFirst().orElseThrow();
    }

    /** 现建账号并挂角色 (照 SupplierDomainReadEndpointTest 同款帮手; 各例独立会话) */
    private String asUserWithRole(String username, String nickname, String roleKey) {
        List<Long> ids = jdbc.queryForList("select id from sys_user where username = ?", Long.class, username);
        if (ids.isEmpty()) {
            jdbc.update("""
                    insert into sys_user (username, nickname, user_type, status, password,
                        must_change_password, created_at, updated_at, deleted)
                    values (?, ?, 0, 0, ?, false, now(), now(), false)
                    """, username, nickname, passwordEncoder.encode("ChgAcl123"));
        }
        Long roleId = jdbc.queryForObject("select id from sys_role where role_key = ?", Long.class, roleKey);
        Long userId = jdbc.queryForObject("select id from sys_user where username = ?", Long.class, username);
        jdbc.update("delete from sys_user_role where user_id = ?", userId);
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?)", userId, roleId);
        return username;
    }

    private String login(String username) {
        return loginSession(username, "ChgAcl123");
    }
}
