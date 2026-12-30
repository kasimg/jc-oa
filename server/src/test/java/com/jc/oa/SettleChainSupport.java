package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.OaTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/** 结算链硬化测试夹具 (作废/红冲/入链闸/拆批/轮次归档共用): 响应体解析、多角色会话、申请体与行构造 */
abstract class SettleChainSupport extends SettleTestSupport {

    protected static final String PWD = SMOKE_PASSWORD;

    @AfterEach
    void resetChainClock() {
        OaTime.pinForTest(null);
    }

    @SuppressWarnings("unchecked")
    protected String postAs(String session, String path, Object body) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).as(path).isEqualTo(200);
        return resp.getBody();
    }

    protected ResponseEntity<String> rawPost(String session, String path, Object body) {
        return rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), String.class);
    }

    @SuppressWarnings("unchecked")
    protected Map<String, Object> data(String body) {
        return JsonPath.parse(body).read("$.data");
    }

    @SuppressWarnings("unchecked")
    protected List<Map<String, Object>> dataList(String body) {
        return JsonPath.parse(body).read("$.data");
    }

    /** 供应商会话: 建号 + 挂本家联系人 + 授 supplier 角色 (方便读投影/写归属) */
    protected String supplierSession(String username, String nickname, long supId) {
        Long userId = ensureUser(username, nickname, PWD);
        jdbc.update("update sup_contact set user_id = ? where supplier_id = ? and is_main = true", userId, supId);
        jdbc.update("""
                insert into sys_user_role (user_id, role_id)
                select u.id, r.id from sys_user u, sys_role r
                where u.username = ? and r.role_key = 'supplier'
                on conflict (user_id, role_id) do nothing
                """, username);
        return loginSession(username, PWD);
    }

    /** 供应商基线自建角色会话 (点集走自建角色载体, 挂本家联系人; 用于需写闸点的供应商会话) */
    protected String supplierRoleSession(String username, String nickname, long supId, String pointsJson) {
        String session = roleSession(username, "supplier", pointsJson);
        jdbc.update("update sup_contact set user_id = (select id from sys_user where username = ?) "
                + "where supplier_id = ? and is_main = true", username, supId);
        return session;
    }

    /** 自建角色会话 (指定基线与点集 JSON, 如 ["act:settle.finApprove"]), 用于写闸与权限测试 */
    protected String roleSession(String username, String base, String pointsJson) {
        Long uid = ensureUser(username, "链测·" + username, PWD);
        String roleKey = "chain_" + username;
        jdbc.update("delete from sys_user_role where user_id = ?", uid);
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' "
                + "and biz_id in (select id from sys_role where role_key = ?)", roleKey);
        jdbc.update("delete from sys_role where role_key = ?", roleKey);
        jdbc.update("insert into sys_role (name, role_key, order_num, data_scope, status, is_preset) "
                + "values (?, ?, 996, 1, 0, false)", roleKey, roleKey);
        jdbc.update("insert into sys_field_data (biz_object, biz_id, data) select 'sysadmin.role', id, "
                + "?::jsonb from sys_role where role_key = ?",
                "{\"base\":\"" + base + "\",\"points\":" + pointsJson + "}", roleKey);
        jdbc.update("insert into sys_user_role (user_id, role_id) select ?, id from sys_role "
                + "where role_key = ?", uid, roleKey);
        return loginSession(username, PWD);
    }

    protected static Map<String, Object> line(String type, int qty, Number price) {
        return line(type, qty, price, 0);
    }

    protected static Map<String, Object> line(String type, int qty, Number price, Number bonus) {
        return Map.of("type", type, "unit", "条", "qty", qty, "price", price,
                "amount", "", "bonus", bonus, "note", "");
    }

    protected static Map<String, Object> applyBody(String proj, String sup, String month, String payMonth,
            String way, boolean draft, List<Map<String, Object>> lines) {
        return Map.ofEntries(
                Map.entry("proj", proj), Map.entry("sup", sup), Map.entry("month", month),
                Map.entry("payMonth", payMonth), Map.entry("payer", "镇江嘉创"), Map.entry("way", way),
                Map.entry("note", ""), Map.entry("asDraft", draft), Map.entry("lines", lines));
    }

    protected static Map<String, Object> applyBody(String sup, boolean draft, List<Map<String, Object>> lines) {
        return applyBody("PRJ-HD", sup, "2026-09", "2026-10", "月末全付", draft, lines);
    }

    protected long messageCount(String msgType, String codeLike) {
        Long n = jdbc.queryForObject(
                "select count(*) from sys_message where msg_type = ? and content like ?",
                Long.class, msgType, "%" + codeLike + "%");
        return n == null ? 0 : n;
    }

    /** 余额读口单行 (缺行即失败) */
    @SuppressWarnings("unchecked")
    protected Map<String, Object> balance(String query) {
        String body = get("/api/settleSupplierBalances" + query);
        assertThat(code(body)).as(body).isEqualTo("OK");
        List<Map<String, Object>> rows = JsonPath.parse(body).read("$.data.rows");
        assertThat(rows).hasSize(1);
        return rows.get(0);
    }

    /** 固定结算单成单日 (created_at) 用于期末口径场景 */
    protected void setBillCreatedOn(long billId, String date) {
        jdbc.update("update settle_bill set created_at = ?::timestamptz, updated_at = ?::timestamptz "
                + "where id = ?", date + " 10:00:00+08", date + " 10:00:00+08", billId);
    }
}
