package com.jc.oa;

import java.sql.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import static com.jc.oa.SupplierAgreementTest.agreement;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * ADR 0020 框架协议保护与旧工单兼容集成测试。
 */
public class SupplierAgreementProtectionTest extends SupplierTestSupport {

    private static final AtomicInteger SEQ = new AtomicInteger();

    @BeforeEach
    void initPortalRole() {
        seedSupplierSelfEdit();
    }

    @Test
    void boundBillsProtectAgreementAndAllowOneTimeLegacyDateBackfill() {
        int n = SEQ.incrementAndGet();
        Map<String, Object> inv = invite("未付保护档" + n);
        String sid = (String) inv.get("id");
        long supId = Long.parseLong(sid.substring(2));
        String name = "未付保护档" + n;
        String session = activateSupplier(inv);
        String no = "AG-LOCK-" + n;
        Long agId = insertLegacyAgreement(supId, no);
        List<Map<String, Object>> lockedAccts = seedBoundBill(supId, sid, name, "SB-LK-" + n, agId, no);

        assertThat(submitCode(session, sid, name, lockedAccts, "图像标注",
                List.of(agreement(agId, no, "", "", false)))).isEqualTo("OK");
        confirmPending(sid);
        assertThat(submitCode(session, sid, name, lockedAccts, null,
                List.of(agreement(agId, no + "-X", "2025-01-01", "", true)))).isEqualTo("SUP-0041");
        assertThat(submitCode(session, sid, name, lockedAccts, null, List.of())).isEqualTo("SUP-0041");

        assertThat(submitCode(session, sid, name, lockedAccts, null, List.of(
                agreement(agId, no, "2025-04-05", "补齐日期", true),
                agreement(null, "AG-NEW2-" + n, "2025-05-06", "新增", false)))).isEqualTo("OK");
        confirmPending(sid);
        assertThat(jdbc.queryForObject("select agreement_signed_on from settle_bill where code = ?",
                Date.class, "SB-LK-" + n)).isNull();
        assertThat(jdbc.queryForObject("select cast(signed_on as text) from sup_framework_agreement where id = ?",
                String.class, agId)).isEqualTo("2025-04-05");
        assertThat(submitCode(session, sid, name, lockedAccts, null,
                List.of(agreement(agId, no, "2025-04-06", "补齐日期", true)))).isEqualTo("SUP-0041");
    }

    @Test
    void legacyPendingChangeRequestOnlyUpdatesLegacyAgreementAndKeepsOthers() {
        int n = SEQ.incrementAndGet();
        Map<String, Object> inv = invite("旧工单兼容" + n);
        String sid = (String) inv.get("id");
        long supId = Long.parseLong(sid.substring(2));
        String oldNo = "AG-OLD-" + n;
        String nextNo = "AG-LEG-" + n;
        String keepNo = "AG-KEEP2-" + n;

        jdbc.update("update sup_supplier set agreement_no = ?, agreement_signed_on = DATE '2024-01-01' where id = ?",
                oldNo, supId);
        jdbc.update("""
                insert into sup_framework_agreement (supplier_id, agreement_no, signed_on, is_default, legacy_origin)
                values (?, ?, DATE '2024-01-01', true, true)
                """, supId, oldNo);
        jdbc.update("""
                insert into sup_framework_agreement (supplier_id, agreement_no, signed_on, is_default)
                values (?, ?, DATE '2025-01-01', false)
                """, supId, keepNo);

        String reqCode = "SRLEG" + n;
        jdbc.update("""
                insert into sup_change_req (code, supplier_id, fields, payload, state, initiated_by)
                values (?, ?, ?::jsonb, ?::jsonb, '待商务确认', '旧门户')
                """,
                reqCode, supId,
                "[{\"k\":\"agreementNo\",\"label\":\"框架协议号\",\"from\":\"" + oldNo + "\",\"to\":\"" + nextNo + "\"}]",
                "{\"id\":\"" + sid + "\",\"agreementNo\":\"" + nextNo + "\"}");
        assertThat(code(post("/api/supplier/change-review",
                Map.of("id", sid, "req", reqCode, "action", "confirm")))).isEqualTo("OK");
        List<String> numbers = jdbc.queryForList(
                "select agreement_no from sup_framework_agreement where supplier_id = ?", String.class, supId);
        assertThat(numbers).containsExactlyInAnyOrder(nextNo, keepNo);
    }

    private Long insertLegacyAgreement(long supId, String no) {
        jdbc.update("""
                insert into sup_framework_agreement (supplier_id, agreement_no, signed_on, is_default, legacy_origin)
                values (?, ?, null, false, true)
                """, supId, no);
        return jdbc.queryForObject(
                "select id from sup_framework_agreement where agreement_no = ?", Long.class, no);
    }

    private List<Map<String, Object>> seedBoundBill(long supId, String sid, String name,
            String billCode, Long agId, String agNo) {
        String acct = "6225" + sid.substring(sid.length() - 4) + "0000";
        jdbc.update("""
                insert into sup_bank_account (supplier_id, bank_name, branch_no, account_no_enc, account_name, is_default)
                values (?, '招商银行', '', ?, ?, true)
                """, supId, acct, name);
        Long acctId = jdbc.queryForObject(
                "select id from sup_bank_account where supplier_id = ? and account_no_enc = ?",
                Long.class, supId, acct);
        jdbc.update("""
                insert into settle_bill (code, supplier_id, supplier_name, payer_id, payer_name,
                    pay_month, periods, amount, bonus, status, is_supplement, stamp_count, invoice_count,
                    generated_by_name, account_id, bank_snapshot, account_snapshot,
                    agreement_id, agreement_no, amount_mid, amount_end, paid_amount, version)
                values (?, ?, ?, 1, '镇江嘉创', '2026-10', '["2026-10"]'::jsonb, 10, 0, 2, false, 0, 0,
                    '测试', ?, '招商银行', ?, ?, ?, 5, 5, 0, 1)
                """, billCode, supId, name, acctId, acct, agId, agNo);
        return List.of(Map.of("id", acctId, "bank", "招商银行", "bankNo", "", "acct", acct, "holder", name, "def", true));
    }

    private String submitCode(String session, String sid, String name, List<Map<String, Object>> accts,
            String cat, List<Map<String, Object>> agreements) {
        Map<String, Object> body = profileBody(sid, name);
        body.put("accounts", accts);
        if (cat != null) {
            body.put("cat", cat);
        }
        body.put("agreements", agreements);
        return code(postAs(session, "/api/supplier/change-submit", body));
    }

    @SuppressWarnings("unchecked")
    private void confirmPending(String sid) {
        List<Map<String, Object>> reqs = (List<Map<String, Object>>) supplierRow(sid).get("changeReqs");
        String req = reqs.stream().filter(r -> "待商务确认".equals(r.get("state")))
                .map(r -> String.valueOf(r.get("id"))).findFirst().orElseThrow();
        assertThat(code(post("/api/supplier/change-review",
                Map.of("id", sid, "req", req, "action", "confirm")))).isEqualTo("OK");
    }

    private String activateSupplier(Map<String, Object> inv) {
        ResponseEntity<String> resp = rest.postForEntity("/api/portal/activate",
                Map.of("token", inv.get("token"), "password", "Portal123"), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        assertThat(code(resp.getBody())).isEqualTo("OK");
        return sessionCookie(resp.getHeaders());
    }
}
