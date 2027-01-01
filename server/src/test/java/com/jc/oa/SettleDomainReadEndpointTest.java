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
 * 结算域读端点 HTTP 级测试 (B6, 照 B5 样板三件套): GET /api/settleApplies、GET /api/settleBills、
 * GET /api/urgeLogs —— 壳形状 {rows, hiddenColumns} + 行裁语义 + 端点≡聚合对拍;
 * 三键行包勘察全键活零可砍 (Q-6 出口), 端点直发现有 View 全量 → 与聚合 tables 同键逐字节一致;
 * 行内 supplierName 为 Q-C 供应商显示格 (悬空回空串); mine 语义三键各形:
 * settleApplies 行裁 (proj ∈ 可见项目集), settleBills 项目并集裁行 (2026-12-17), urgeLogs 整键不发 (MINE_DROP),
 * supplier self 白名单 sup/pm 行谓词端点同链。
 */
public class SettleDomainReadEndpointTest extends SettleTestSupport {

    @Test
    @SuppressWarnings("unchecked")
    void endpointsServeRowsWithSupplierNameMatchingAggregateByteForByte() {
        // 三键全量直发两口一源: 端点 rows ≡ bootstrap tables.<键> 逐字节 (supplierName 随行)
        insertSup(9101, "端点冒烟供应商", "桩联系人", "4402****0001");
        long projId = insertProject(9102, "PRJ-EP6", "端点冒烟项目");
        insertApply(9301, "SA-2609-901", 9101, "桩供应商名", projId, "2026-09", 1, 1, "镇江嘉创", 2, "1000");
        insertBill(9401, "SB-2609-901", 9101, "桩供应商名", "2026-09", "1000", "500", "500", 1, null, null);
        jdbc.update("""
                insert into settle_urge_log (code, month, target, channels, note, operator_name, created_at)
                values ('UG-2609-901', '2026-09', 'S-9101', '["站内消息"]', '请尽快', ?, now())
                """, SMOKE_NAME);
        // B9b 登记: 原端点≡聚合逐字节对拍循环随聚合壳退役删除 —— 端点行为零改动,
        // 字节级形状由金片存真 + 本文件形状格承载
        // Q-C 显示格形状钉: 申请/结算单行内 supplierName = 供应商主档 name 反查
        List<Map<String, Object>> aps = JsonPath.parse(get("/api/settleApplies", cookie)).read("$.data.rows");
        assertThat(aps.get(0)).containsEntry("supplierName", "端点冒烟供应商");
        List<Map<String, Object>> bls = JsonPath.parse(get("/api/settleBills", cookie)).read("$.data.rows");
        assertThat(bls.get(0)).containsEntry("supplierName", "端点冒烟供应商");
        // 壳另一半: hiddenColumns 与聚合 columnAcl 同语义 (形状钉)
        assertThat(JsonPath.<Map<String, Object>>read(get("/api/settleApplies", cookie), "$.data.hiddenColumns")).isNotNull();
    }

    @Test
    @SuppressWarnings("unchecked")
    void employeeMineTrimmedAndDropKeys() {
        // 测试库只跑 Flyway: 角色行是 V4 旧键 (staff), seed 改名链这里手工补 (B5 同款)
        jdbc.execute("update sys_role set role_key = 'employee' where role_key = 'staff'");
        insertSup(9101, "端点员工供应商", "桩联系人", "4402****0002");
        long projId = insertProject(9102, "PRJ-EP6E", "端点员工项目");
        insertApply(9302, "SA-2609-902", 9101, "桩供应商名", projId, "2026-09", 1, 1, "镇江嘉创", 2, "100");
        insertBill(9402, "SB-2609-902", 9101, "桩供应商名", "2026-09", "100", "100", "0", 1, null, null);
        String empCookie = login(asUserWithRole("settle_read_emp", "结算读端点·员工", "employee"), "SettleRead123");
        // settleApplies mine 行裁: 员工不挂行裁组 → 键在行空 (0 行合法, 与 AR 同判)
        assertThat(JsonPath.<List<Object>>read(get("/api/settleApplies", empCookie), "$.data.rows")).isEmpty();
        // settleBills 无 bill.all -> 回退项目页签可见项目并集裁行, 员工无项目归属 → 空集 (ADR 0028)
        assertThat(JsonPath.<List<Object>>read(get("/api/settleBills", empCookie), "$.data.rows")).isEmpty();
        // urgeLogs 零漂移: 无 act:project.tab.all 的角色整键不发 rows=null (旧 MINE_DROP_KEYS)
        assertThat(JsonPath.<Object>read(get("/api/urgeLogs", empCookie), "$.data.rows")).isNull();
    }

    @Test
    void supplierSelfWhitelistTrimsRowsOnEndpoint() {
        // supplier self 白名单: sup 行谓词 settleApplies/settleBills 只放行自己; urgeLogs 不在白名单整键不发
        insertSup(9101, "端点自己供应商", "自己联系人", "4402****0003");
        // 第二家手动插 (insertSup 的桩手机号恒定, 两家会撞 uk_sup_contact_phone; 列形状照 insertSup)
        jdbc.update("""
                insert into sup_supplier (id, name, team_type, overseas, category, register_address,
                    registered_capital, founded_on, revenue_share_pct, vat_rate,
                    special_invoice, coop_agreement, person_id_type, person_id_no, person_id_expiry,
                    status, created_at)
                OVERRIDING SYSTEM VALUE
                values (9103, '端点别人供应商', 1, false, '标注团队', '桩地址', 0, DATE '2020-01-01',
                    10, 6, true, true, '身份证', '110000000000000001', DATE '2030-01-01', 0, now())
                """);
        jdbc.update("""
                insert into sup_contact (id, supplier_id, name, phone, contact_role, is_main, created_at)
                OVERRIDING SYSTEM VALUE values (9103, 9103, '别人联系人', '13900000000', 1, true, now())
                """);
        long projId = insertProject(9102, "PRJ-EP6S", "端点自白项目");
        insertApply(9303, "SA-2609-903", 9101, "桩供应商名", projId, "2026-09", 5, 1, "镇江嘉创", 2, "200");
        insertApply(9304, "SA-2609-904", 9103, "桩供应商名", projId, "2026-09", 5, 1, "镇江嘉创", 2, "300");
        insertBill(9403, "SB-2609-903", 9101, "桩供应商名", "2026-09", "200", "200", "0", 2, null, null);
        jdbc.update("""
                insert into settle_urge_log (code, month, target, channels, note, operator_name, created_at)
                values ('UG-2609-903', '2026-09', 'S-9101', '["站内消息"]', '催我', ?, now()),
                       ('UG-2609-904', '2026-09', '面6张三', '["站内消息"]', '催 PM 的行不发', ?, now())
                """, SMOKE_NAME, SMOKE_NAME);
        String supCookie = login(asSupplierUser(), "SettleRead123");
        assertThat(JsonPath.<List<Object>>read(get("/api/settleApplies", supCookie), "$.data.rows"))
                .extracting(r -> ((Map<String, Object>) r).get("id"))
                .containsExactly("SA-2609-903");
        assertThat(JsonPath.<List<Object>>read(get("/api/settleBills", supCookie), "$.data.rows"))
                .extracting(r -> ((Map<String, Object>) r).get("id"))
                .containsExactly("SB-2609-903");
        // 2026-12-22 供应商权限读面收口: urgeLogs 移出 supplier self 白名单 — 整键不发 rows=null
        assertThat(JsonPath.<Object>read(get("/api/urgeLogs", supCookie), "$.data.rows")).isNull();
    }

    // ---------- 夹具 ----------

    private String get(String path, String session) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    /** 供应商档用户 (无角色 + sup_contact.user_id 挂载, sid=S-9101; face5 supplier 档同法), 登录由调用方做 */
    private String asSupplierUser() {
        List<Long> ids = jdbc.queryForList("select id from sys_user where username = ?", Long.class, "settle_read_sup");
        if (ids.isEmpty()) {
            jdbc.update("""
                    insert into sys_user (username, nickname, user_type, status, password,
                        must_change_password, created_at, updated_at, deleted)
                    values ('settle_read_sup', '结算读端点·供应商', 0, 0, ?, false, now(), now(), false)
                    """, passwordEncoder.encode("SettleRead123"));
        } else {
            jdbc.update("update sys_user set password = ? where username = ?",
                    passwordEncoder.encode("SettleRead123"), "settle_read_sup");
        }
        Long userId = jdbc.queryForObject("select id from sys_user where username = 'settle_read_sup'", Long.class);
        jdbc.update("delete from sys_user_role where user_id = ?", userId);
        jdbc.update("delete from sup_contact where user_id = ?", userId);
        jdbc.update("update sup_contact set user_id = ? where supplier_id = 9101 and is_main = true", userId);
        return "settle_read_sup";
    }

    private String asUserWithRole(String username, String nickname, String roleKey) {
        List<Long> ids = jdbc.queryForList("select id from sys_user where username = ?", Long.class, username);
        if (ids.isEmpty()) {
            jdbc.update("""
                    insert into sys_user (username, nickname, user_type, status, password,
                        must_change_password, created_at, updated_at, deleted)
                    values (?, ?, 0, 0, ?, false, now(), now(), false)
                    """, username, nickname, passwordEncoder.encode("SettleRead123"));
        } else {
            jdbc.update("update sys_user set password = ? where id = ?",
                    passwordEncoder.encode("SettleRead123"), ids.get(0));
        }
        Long roleId = jdbc.queryForObject("select id from sys_role where role_key = ?", Long.class, roleKey);
        Long userId = jdbc.queryForObject("select id from sys_user where username = ?", Long.class, username);
        jdbc.update("delete from sys_user_role where user_id = ?", userId);
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?)", userId, roleId);
        return username;
    }

    private String login(String username, String password) {
        return loginSession(username, password);
    }
}
