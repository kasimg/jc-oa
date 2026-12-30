package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 已退回结算单排除口径 (settle-caliber-align 01 / ticket 06): 供应商未付余额不计已退回(含作废重开不翻倍),
 * 单据列表仍留退回原因; 供应商删除引用闸排除已退回单, 未终结结算单/申请仍拦。
 */
class SettleReturnedExcludeTest extends SettleChainSupport {

    @BeforeEach
    void seedProject() {
        insertProject(9111, "PRJ-CAL", "口径项目");
        ensureDeleteApprovalSeed();
        Long approver = ensureUser("cal_bdir", "口径删除审批人", "CalDelete123");
        jdbc.update("""
                insert into sys_user_role (user_id, role_id)
                select ?, id from sys_role where role_key = 'bdirector'
                on conflict (user_id, role_id) do nothing
                """, approver);
    }

    /** 主数据删除审批 2130 自愈补种 (同 MasterDataDeleteTest: 全量并行时他类会清掉表单种子) */
    private void ensureDeleteApprovalSeed() {
        jdbc.execute("update sys_role set role_key = 'bdirector' where role_key = 'business-director'");
        jdbc.update("""
                insert into hros_approval_custom_type
                  (form_type, name, remark, enabled, component, preset, ext, apply_hidden, retired)
                select 2130, '主数据删除申请', '客户/项目/供应商删除申请: 商务总监审批通过后执行逻辑删除',
                  true, null, false,
                  ('{"controls":["text","text#2","text#3","textarea"],'
                   || '"meta":{"text":{"name":"对象类型","required":true},'
                   || '"text#2":{"name":"对象主键","required":true},'
                   || '"text#3":{"name":"对象名称","required":true},'
                   || '"textarea":{"name":"删除原因","required":true}}}')::jsonb,
                  true, false
                 where not exists (select 1 from hros_approval_custom_type where form_type = 2130 and not deleted)
                """);
        jdbc.update("""
                insert into hros_approval_flow_def
                  (form_type, name, tree, dedup_mode, empty_node_mode, enabled)
                select 2130, '主数据删除申请默认审批',
                  '[{"kind":"approver","mode":"any","source":"role","roleKeys":["bdirector"]}]'::jsonb,
                  1, 1, true
                 where not exists (select 1 from hros_approval_flow_def where form_type = 2130 and def_kind = 1 and not deleted)
                """);
    }

    @Test
    void voidedReturnedBillExcludedFromUnpaidBalanceAfterRegenerate() {
        insertSup(9111, "退回重开供应商", "联系人甲", "4402****9111");
        insertApply(9311, "SA-2610-9111", 9111, "退回重开供应商", 9111, "2026-10", 5, 1,
                "镇江嘉创", 3, "1000");
        insertLine(9311, "内容审核", "条", "10", "100", "1000", "0");
        insertBill(9511, "SB-2610-9111", 9111, "退回重开供应商", "2026-10", "1000", "1000", "0",
                2, null, null);
        insertBillApply(9511, 9311);

        assertThat(code(post("/api/settle/bill-void",
                Map.of("id", "SB-2610-9111", "note", "作废重开")))).isEqualTo("OK");
        Map<String, Object> returned = billRow("SB-2610-9111");
        assertThat(returned).containsEntry("state", "已退回").containsEntry("rejectNote", "作废重开");
        Map<String, Object> afterVoid = balanceRow("S-9111");
        assertThat(afterVoid).containsEntry("actualUnpaidBalance", "1000.00")
                .containsEntry("unbilledSettled", "1000.00").containsEntry("billUnpaidBalance", "0.00");

        assertThat(code(post("/api/settle/bill-generate",
                Map.of("sup", "S-9111", "acct", "4402****9111")))).isEqualTo("OK");
        jdbc.update("update settle_bill set created_at = ?::timestamptz where supplier_id = 9111",
                "2026-10-01 10:00:00+08");
        Map<String, Object> afterGen = balanceRow("S-9111");
        assertThat(afterGen).containsEntry("actualUnpaidBalance", "1000.00")
                .containsEntry("unbilledSettled", "0.00").containsEntry("billUnpaidBalance", "1000.00");
    }

    @Test
    void returnedBillAloneCountsNoUnpaidBalance() {
        insertSup(9112, "历史退回供应商", "联系人乙", "4402****9112");
        insertBill(9512, "SB-2610-9112", 9112, "历史退回供应商", "2026-10", "1000", "1000", "0",
                7, null, null);
        Map<String, Object> row = balanceRow("S-9112");
        if (row != null) {
            assertThat(row).containsEntry("actualUnpaidBalance", "0.00")
                    .containsEntry("billUnpaidBalance", "0.00");
        }
    }

    @Test
    void supplierDeleteGateIgnoresReturnedBillsButStillBlocksOpenSettle() {
        insertSup(9113, "已退回可删供应商", "联系人丙", "4402****9113", 1);
        jdbc.update("update sup_contact set phone = '13800009113' where supplier_id = 9113");
        insertBill(9513, "SB-2610-9113", 9113, "已退回可删供应商", "2026-10", "1000", "1000", "0",
                7, null, null);
        String applied = post("/api/supplier/delete-apply",
                Map.of("id", "S-9113", "reason", "历史单已退回"));
        assertThat(code(applied)).isEqualTo("OK");
        String formId = JsonPath.read(applied, "$.data.formId");
        String approverCookie = loginSession("cal_bdir", "CalDelete123");
        String approved = postAs(approverCookie, "/api/approval/form/approve",
                Map.of("id", formId, "comment", "同意"));
        assertThat(code(approved)).isEqualTo("OK");
        assertThat(jdbc.queryForObject("select deleted from sup_supplier where id = 9113",
                Boolean.class)).isTrue();

        insertSup(9114, "待付款不可删供应商", "联系人丁", "4402****9114", 1);
        jdbc.update("update sup_contact set phone = '13800009114' where supplier_id = 9114");
        insertBill(9514, "SB-2610-9114", 9114, "待付款不可删供应商", "2026-10", "1000", "1000", "0",
                2, null, null);
        String blockedBill = post("/api/supplier/delete-apply",
                Map.of("id", "S-9114", "reason", "仍有待付款单"));
        assertThat(code(blockedBill)).isEqualTo("SUP-0028");
        assertThat(message(blockedBill)).contains("未付清结算单");

        insertSup(9115, "未结算不可删供应商", "联系人戊", "4402****9115", 1);
        insertApply(9315, "SA-2610-9115", 9115, "未结算不可删供应商", 9111, "2026-10", 1, 1,
                "镇江嘉创", 3, "500");
        String blockedApply = post("/api/supplier/delete-apply",
                Map.of("id", "S-9115", "reason", "仍有未结清申请"));
        assertThat(code(blockedApply)).isEqualTo("SUP-0028");
        assertThat(message(blockedApply)).contains("未付清结算申请");
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> balanceRow(String sup) {
        String body = get("/api/settleSupplierBalances?month=2026-10");
        assertThat(code(body)).isEqualTo("OK");
        List<Map<String, Object>> rows = (List<Map<String, Object>>) JsonPath.parse(body)
                .read("$.data.rows");
        if (rows == null) return null;
        return rows.stream().filter(r -> sup.equals(r.get("sup"))).findFirst().orElse(null);
    }
}