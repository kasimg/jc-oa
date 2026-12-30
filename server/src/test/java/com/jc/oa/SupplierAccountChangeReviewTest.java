package com.jc.oa;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 变更工单审批确认路径的收款账户资金防线: 与直改 /save 同等拦截绑定账户核心身份篡改,
 * 同时允许新增账户与切换默认标记.
 */
class SupplierAccountChangeReviewTest extends SupplierTestSupport {

    @Test
    void changeReviewAllowsAddAndDefaultToggleWhileBound() {
        long bankId = baseSupplier(9207, "变更账户甲", "622592070000");
        Map<String, Object> addBody = profileBody("S-9207", "变更账户甲");
        addBody.put("people", 7);
        addBody.put("accounts", List.of(
                account("招商银行", "000000000000", "622592070000", "变更账户甲", false),
                account("建设银行", "123456789012", "622592070001", "变更账户甲", true)));
        assertThat(code(post("/api/supplier/change-submit", addBody))).as("submit add").isEqualTo("OK");
        String addReq = pendingReq("S-9207");

        // 审批前出现未付清结算单绑定原账户 → 确认新增/切默认仍放行，且绑定行不被移位覆盖
        insertBillRow("SB-G-07", 9207, "变更账户甲", bankId, "622592070000", 2);
        String confirmed = post("/api/supplier/change-review",
                Map.of("id", "S-9207", "req", addReq, "action", "confirm"));
        assertThat(code(confirmed)).as(confirmed).isEqualTo("OK");
        assertThat(jdbc.queryForObject("select account_no_enc from sup_bank_account where id = ?",
                String.class, bankId)).isEqualTo("622592070000");
        assertThat(jdbc.queryForObject("select is_default from sup_bank_account where id = ?",
                Boolean.class, bankId)).isFalse();
        assertThat(jdbc.queryForObject("select data->'extraAccounts'->0->>'acct' from sys_field_data "
                + "where biz_object = 'supplier' and biz_id = 9207 and deleted = false",
                String.class)).isEqualTo("622592070001");
    }

    @Test
    void changeReviewRejectsBoundAccountTamper() {
        long bankId = baseSupplier(9208, "变更账户乙", "622592080000");
        // 无未付单时提交篡改绑定账户账号的变更单
        Map<String, Object> tamper = profileBody("S-9208", "变更账户乙");
        tamper.put("accounts", List.of(account("招商银行", "000000000000", "622592089999",
                "变更账户乙", true)));
        assertThat(code(post("/api/supplier/change-submit", tamper))).as("submit tamper").isEqualTo("OK");
        String tamperReq = pendingReq("S-9208");
        // 审批确认前出现未付清结算单绑定该账户 → 确认时拦截
        insertBillRow("SB-G-08", 9208, "变更账户乙", bankId, "622592080000", 2);
        String blocked = post("/api/supplier/change-review",
                Map.of("id", "S-9208", "req", tamperReq, "action", "confirm"));
        assertThat(code(blocked)).as(blocked).isEqualTo("SUP-0032");
        assertThat(jdbc.queryForObject("select account_no_enc from sup_bank_account where id = ?",
                String.class, bankId)).isEqualTo("622592080000");
        assertThat(jdbc.queryForObject("select state from sup_change_req where code = ?",
                String.class, tamperReq)).isEqualTo("待商务确认");
    }

    private long baseSupplier(long id, String name, String acct) {
        insertSupplier(id, name, 0);
        Map<String, Object> saved = profileBody("S-" + id, name);
        saved.put("accounts", List.of(account("招商银行", "000000000000", acct, name, true)));
        assertThat(code(post("/api/supplier/save", saved))).as("base save").isEqualTo("OK");
        return jdbc.queryForObject("select id from sup_bank_account where supplier_id = ?", Long.class, id);
    }

    @SuppressWarnings("unchecked")
    private String pendingReq(String sid) {
        List<Map<String, Object>> reqs = (List<Map<String, Object>>) supplierRow(sid).get("changeReqs");
        List<String> pending = new ArrayList<>();
        for (Map<String, Object> req : reqs) {
            if ("待商务确认".equals(req.get("state"))) {
                pending.add(String.valueOf(req.get("id")));
            }
        }
        assertThat(pending).hasSize(1);
        return pending.get(0);
    }

    private static Map<String, Object> account(String bank, String bankNo, String acct,
            String holder, boolean def) {
        Map<String, Object> a = new LinkedHashMap<>();
        a.put("bank", bank);
        a.put("bankNo", bankNo);
        a.put("acct", acct);
        a.put("holder", holder);
        a.put("def", def);
        return a;
    }

    private void insertBillRow(String codeValue, long supId, String supName, Long accountId,
            String accountSnapshot, int status) {
        jdbc.update("""
                insert into settle_bill (code, supplier_id, supplier_name, payer_id, payer_name,
                    pay_month, periods, amount, bonus, status, is_supplement, stamp_count, invoice_count,
                    generated_by_name, account_id, bank_snapshot, account_snapshot, amount_mid, amount_end,
                    paid_amount, version)
                values (?, ?, ?, 1, '镇江嘉创', '2026-10', '["2026-10"]'::jsonb, 10, 0, ?, false, 0, 0,
                    '测试', ?, '招商银行', ?, 5, 5, 0, 1)
                """, codeValue, supId, supName, status, accountId, accountSnapshot);
    }
}
