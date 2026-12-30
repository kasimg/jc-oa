package com.jc.oa;

import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 结算单撤回集成测试 (供应商门户「撤回」): 仅待财务审批 (6) 可撤, 撤后 = 财务审批退回同构 ——
 * 单据留档「已退回」、关联行物理删 (申请释放可重发)、留痕一条「撤回结算单」;
 * 归属闸先于状态闸 (跨供应商同码同文 STL-0032, 不泄露他单状态), 非窗口内 STL-0002。
 */
class SettleBillWithdrawTest extends SettleTestSupport {

    private static final String SUP_A = "withdraw_sup_a";
    private static final String SUP_B = "withdraw_sup_b";

    private String cookieA;
    private String cookieB;

    @BeforeEach
    void seedSuppliersAndBills() {
        insertSup(9101, "撤回供应商A", "张三", "4402****9101");
        // 双供应商同例: insertSup 桩联系人手机号同值 (uk_sup_contact_phone), 先改 A 再插 B
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        insertSup(9102, "撤回供应商B", "李四", "4402****9102");
        insertProject(9101, "PRJ-W1", "撤回项目");
        insertApply(9301, "SA-2607-W01", 9101, "撤回供应商A", 9101, "2026-07", 5, 1, "镇江嘉创", 1, "100000");
        insertBill(9501, "SB-2607-S9101", 9101, "撤回供应商A", "2026-07", "100000", "100000", "0", 6, null, null);
        insertBill(9502, "SB-2606-S9101", 9101, "撤回供应商A", "2026-06", "100000", "100000", "0", 0, null, null);
        insertBillApply(9501, 9301);
        // 测试库只跑 Flyway: supplier 载体无 bill.gen 点 (写闸 bases=["admin"] 需持点) —— 照上传闸同式补灌
        jdbc.update("""
                insert into sys_field_data (biz_object, biz_id, data)
                select 'sysadmin.role', r.id, '{"base":"supplier","points":["act:bill.gen"]}'::jsonb
                from sys_role r where r.role_key = 'supplier'
                on conflict (biz_object, biz_id) do update set data = jsonb_set(
                    sys_field_data.data, '{points}',
                    coalesce(sys_field_data.data->'points', '[]'::jsonb) || '["act:bill.gen"]'::jsonb)
                """);
    }

    @Test
    @DisplayName("A 自撤待财务审批单: 已退回留档、申请释放、留痕一条「撤回结算单」")
    void selfWithdrawReleasesApplies() {
        String out = supPost(supplierA(), "SB-2607-S9101");
        assertThat(code(out)).isEqualTo("OK");
        assertThat(billRow("SB-2607-S9101")).containsEntry("state", "已退回");
        assertThat(jdbc.queryForObject("select status from settle_bill where id = 9501", Integer.class)).isEqualTo(7);
        assertThat(jdbc.queryForObject("select reject_note from settle_bill where id = 9501", String.class))
                .isEqualTo("供应商撤回，申请已释放，可重新发起");
        assertThat(jdbc.queryForObject("select count(*) from settle_bill_apply where bill_id = 9501", Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject("select action from settle_bill_log where bill_id = 9501", String.class))
                .isEqualTo("撤回结算单");
        assertThat(jdbc.queryForObject("select detail from settle_bill_log where bill_id = 9501", String.class))
                .isEqualTo("（1 张申请已释放，可重新发起）");
        assertThat(jdbc.queryForObject("select count(*) from settle_bill_log where bill_id = 9501", Integer.class))
                .isEqualTo(1);
    }

    @Test
    @DisplayName("释放后同一会话重新发起 → 新单挂回原申请 (可重发闭环)")
    void regenerateAfterWithdrawLinksOriginalApply() {
        assertThat(code(supPost(supplierA(), "SB-2607-S9101"))).isEqualTo("OK");
        String gen = supPost(supplierA(), "/api/settle/bill-generate", Map.of("sup", "S-9101", "acct", "4402****9101"));
        assertThat(code(gen)).isEqualTo("OK");
        Long newBillId = jdbc.queryForObject("select bill_id from settle_bill_apply where apply_id = 9301", Long.class);
        assertThat(newBillId).isNotEqualTo(9501L);
        assertThat(jdbc.queryForObject("select status from settle_bill where id = ?", Integer.class, newBillId))
                .isEqualTo(6);
        assertThat(jdbc.queryForObject("select supplier_id from settle_bill where id = ?", Long.class, newBillId))
                .isEqualTo(9101);
    }

    @Test
    @DisplayName("B 撤 A 的单: 待财务审批与待上传状态同码同文 STL-0032, 单据分毫不动")
    void crossSupplierRejectedSameCodeAndMessage() {
        String pending = supPost(supplierB(), "SB-2607-S9101");
        String uploading = supPost(supplierB(), "SB-2606-S9101");
        assertThat(code(pending)).isEqualTo("STL-0032");
        assertThat(code(uploading)).isEqualTo("STL-0032");
        assertThat(message(uploading)).isEqualTo(message(pending));
        assertThat(jdbc.queryForObject("select status from settle_bill where id = 9501", Integer.class)).isEqualTo(6);
        assertThat(jdbc.queryForObject("select status from settle_bill where id = 9502", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select reject_note from settle_bill where id = 9501", String.class)).isNull();
        assertThat(jdbc.queryForObject("select count(*) from settle_bill_apply where bill_id = 9501", Integer.class))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select count(*) from settle_bill_log where bill_id in (9501, 9502)", Integer.class)).isZero();
    }

    @Test
    @DisplayName("非待财务审批 (admin 内部通路) → STL-0002, 单据与留痕不动")
    void stateGateRejectsOtherStates() {
        String out = post("/api/settle/bill-withdraw", Map.of("id", "SB-2606-S9101"));
        assertThat(code(out)).isEqualTo("STL-0002");
        assertThat(message(out)).isEqualTo("当前状态不允许该操作");
        assertThat(jdbc.queryForObject("select status from settle_bill where id = 9502", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from settle_bill_log where bill_id = 9502", Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject("select count(*) from settle_bill_apply where bill_id = 9502", Integer.class))
                .isZero();
    }

    // ---------------------------------------------------------------- 夹具

    private String supplierA() {
        if (cookieA == null) {
            cookieA = supplierSession(SUP_A, "撤回供应商A号", 9101);
        }
        return cookieA;
    }

    private String supplierB() {
        if (cookieB == null) {
            cookieB = supplierSession(SUP_B, "撤回供应商B号", 9102);
        }
        return cookieB;
    }

    /** 供应商会话: 建号 + 挂联系人 (sid ①级) + 授 supplier 角色, 惰性建立 */
    private String supplierSession(String username, String nickname, long supplierId) {
        long userId = ensureUser(username, nickname, SMOKE_PASSWORD);
        jdbc.update("update sup_contact set user_id = ? where supplier_id = ?", userId, supplierId);
        jdbc.update("""
                insert into sys_user_role (user_id, role_id)
                select u.id, r.id from sys_user u, sys_role r
                where u.username = ? and r.role_key = 'supplier'
                on conflict (user_id, role_id) do nothing
                """, username);
        return loginSession(username, SMOKE_PASSWORD);
    }

    /** 结算单撤回请求 (默认单号 = A 的待财务审批单; 业务失败也恒 200, 断言交给 envelope code) */
    private String supPost(String session, String billCode) {
        return supPost(session, "/api/settle/bill-withdraw", Map.of("id", billCode));
    }

    private String supPost(String session, String path, Object body) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }
}
