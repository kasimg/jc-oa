package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 结算单上传归属闸集成测试 (2026-11-07 从严刀, STL-0032): /bill-upload 供应商会话只能为本供应商上传 ——
 * A 替 B 传单号被拒且 B 的单子分毫不动 (拒在状态闸之前, 别家单子无论什么状态同码同文, 不泄露材料齐套进度);
 * 身份链断 (挂 supplier 角色但 sid 解析不出) 给谁都拒; A 给自己正常; admin (内部角色) 通路不变。
 * 判据单源 {@code RoleView.supplierSession()} (与成单资格闸同式, SettleBillGenValidator 对照)。
 */
class SettleBillUploadGateTest extends SettleTestSupport {

    private static final String PWD = SMOKE_PASSWORD;
    /** 供应商 A 会话账号: 建号 + 挂 9101 档联系人 + 授 supplier 角色 (写闸 bases=["supplier"]) */
    private static final String SUP_A = "uploadgate_sup_a";

    @BeforeEach
    void seedTwoSuppliersAndBills() {
        insertSup(9101, "单测供应商", "张三", "4402****9101");
        // 双供应商同例: insertSup 桩联系人手机号同值 (uk_sup_contact_phone), 先改 A 再插 B (SettleBillSelfGenTest 同款)
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        insertSup(9102, "单测供应商乙", "李四", "4402****9102");
        // 测试库只跑 Flyway, supplier 载体无 bill.upload 点 (bill.gen 有, 既有成单用例为证) ——
        // 点集合并补灌 (jsonb 追加不覆写既有点, SettleNodeGateD2Test.seedRolePoints 同款)
        jdbc.update("""
                insert into sys_field_data (biz_object, biz_id, data)
                select 'sysadmin.role', r.id, '{"base":"supplier","points":["act:bill.upload"]}'::jsonb
                from sys_role r where r.role_key = 'supplier'
                on conflict (biz_object, biz_id) do update set data = jsonb_set(
                    sys_field_data.data, '{points}',
                    coalesce(sys_field_data.data->'points', '[]'::jsonb) || '["act:bill.upload"]'::jsonb)
                """);
        insertBill(9501, "SB-2607-S9101", 9101, "单测供应商", "2026-07", "1000", "1000", "0", 0, null, null);
        insertBill(9502, "SB-2607-S9102", 9102, "单测供应商乙", "2026-07", "2000", "2000", "0", 0, null, null);
        insertBill(9503, "SB-2606-S9102", 9102, "单测供应商乙", "2026-06", "3000", "3000", "0", 1, null, null);
    }

    @Test
    @DisplayName("A 替 B 上传 (待上传单与待财务单同码同文) 且 B 的单子分毫不动; 身份链断给谁都拒")
    void rejectionLegs() {
        String overreach = supPost("/api/settle/bill-upload", Map.of("id", "SB-2607-S9102", "who", "李四"));
        assertThat(code(overreach)).isEqualTo("STL-0032");
        Map<String, Object> untouched = jdbc.queryForMap(
                "select status, stamp_count, invoice_count, version from settle_bill where code = 'SB-2607-S9102' "
                        + "and supplier_id = 9102");
        assertThat(untouched).containsEntry("status", 0).containsEntry("stamp_count", 0)
                .containsEntry("invoice_count", 0).containsEntry("version", 1);
        assertThat(jdbc.queryForObject(
                "select count(*) from settle_bill_log where bill_id = (select id from settle_bill where code = 'SB-2607-S9102')",
                Integer.class)).isEqualTo(0);
        // 状态闸本就拒的单 (9503 待财务确认) → 同码同文 (闸在状态闸之前, 不泄露单据状态)
        String wrongState = supPost("/api/settle/bill-upload", Map.of("id", "SB-2606-S9102"));
        assertThat(code(wrongState)).isEqualTo("STL-0032");
        assertThat(message(wrongState)).isEqualTo(message(overreach));
        // 身份链断 (挂 supplier 角色, 非 s00xx 且无联系人挂载) → 给谁都 STL-0032, 与越权同码同文
        ensureUser("uploadgate_nosid", "上传身份链断", PWD);
        jdbc.update("update sys_user set user_type = 1 where username = 'uploadgate_nosid'");
        jdbc.update("""
                insert into sys_user_role (user_id, role_id)
                select u.id, r.id from sys_user u, sys_role r
                where u.username = 'uploadgate_nosid' and r.role_key = 'supplier'
                on conflict (user_id, role_id) do nothing
                """);
        String broken = postAs(loginSession("uploadgate_nosid", PWD), "/api/settle/bill-upload",
                Map.of("id", "SB-2607-S9101"));
        assertThat(code(broken)).isEqualTo("STL-0032");
        assertThat(message(broken)).isEqualTo(message(overreach));
        assertThat(jdbc.queryForObject(
                "select stamp_count from settle_bill where code = 'SB-2607-S9101'", Integer.class)).isEqualTo(0);
    }

    @Test
    @SuppressWarnings("unchecked")
    @DisplayName("A 给自己 (who=main 联系人) 正常 → 待财务确认; admin 内部通路给 B 上传照旧")
    void selfAndInternalPaths() {
        String self = supPost("/api/settle/bill-upload", Map.of("id", "SB-2607-S9101", "who", "张三", "files", realFiles()));
        assertThat(code(self)).isEqualTo("OK");
        assertThat(billRow("SB-2607-S9101")).containsEntry("state", "待财务确认");
        assertThat((List<Map<String, Object>>) billRow("SB-2607-S9101").get("stampFiles")).hasSize(1);
        // admin (内部角色, base=admin sid 为空) 给 9102 上传 → 不设闸照旧 (通路不变)
        String finance = post("/api/settle/bill-upload", Map.of("id", "SB-2607-S9102", "files", realFiles()));
        assertThat(code(finance)).isEqualTo("OK");
        assertThat(billRow("SB-2607-S9102")).containsEntry("state", "待财务确认");
    }

    // ---------------------------------------------------------------- 夹具

    /** 供应商 A 会话 POST (惰性建号 + 挂 9101 联系人 + 登录; 业务失败也恒 200, 断言交给 envelope code) */
    private String supPost(String path, Object body) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(supplierASession())), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    /** 指定会话 POST (身份链断 / admin 腿用) */
    private String postAs(String session, String path, Object body) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    /** 供应商 A 会话: 建号 + 挂 9101 档联系人 (sid ①级) + 授 supplier 角色, 惰性建立 */
    private String supplierASession() {
        long userId = ensureUser(SUP_A, "上传闸供应商A", PWD);
        jdbc.update("update sup_contact set user_id = ? where supplier_id = 9101", userId);
        jdbc.update("""
                insert into sys_user_role (user_id, role_id)
                select u.id, r.id from sys_user u, sys_role r
                where u.username = ? and r.role_key = 'supplier'
                on conflict (user_id, role_id) do nothing
                """, SUP_A);
        return loginSession(SUP_A, PWD);
    }
}
