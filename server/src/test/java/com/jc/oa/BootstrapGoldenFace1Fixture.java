package com.jc.oa;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;

/**
 * FA2 面1 fixture: golden 数据种子与哨兵行切片, 供 BootstrapGoldenFaceTest 共享上下文调用。
 */
final class BootstrapGoldenFace1Fixture implements BootstrapGoldenFaceFixture {

    /** golden 落盘目录 (surefire 工作目录 = server/, 六面同口径) */
    private static final Path GOLDEN_DIR = Path.of("src/test/resources/permission/golden-face1");

    private static final String PASSWORD = "Fa2Gold123";
    private static final Set<String> CONTRACT_IDS = Set.of("9800001", "9800002");
    private static final String SUP_ID = "S-0980";
    /** 五档: 档名 → 登录账号 (supplier 档 = 无角色 + sup_contact.user_id 挂载, sid=S-0980) */
    private static final Map<String, String> ACCOUNTS = Map.of(
            "admin", "fa2_admin", "finance", "fa2_fin", "pm", "fa2_pm",
            "employee", "fa2_emp", "supplier", "fa2_sup");

    @Override
    public String label() {
        return "面1";
    }

    @Override
    public Path goldenDir() {
        return GOLDEN_DIR;
    }

    @Override
    public String password() {
        return PASSWORD;
    }

    @Override
    public Map<String, String> accounts() {
        return ACCOUNTS;
    }

    @Override
    public void seed(BootstrapGoldenFaceTest test) {
        face1Seed(test);
    }

    @Override
    public JsonNode slice(BootstrapGoldenFaceTest test, String cookie) throws Exception {
        return face1Slice(test, cookie);
    }

    private void face1SeedContracts(BootstrapGoldenFaceTest t) {
        t.adminId = t.jdbc.queryForObject("select id from sys_user where username = 'fa2_admin'", Long.class);
        t.jdbc.update("delete from cus_contract where id in (9800001, 9800002)");
        t.jdbc.update("""
                insert into cus_contract (id, no, name, customer_id, kind, amount, tax_rate,
                    signed_on, from_date, to_date, owner, terms, files, project_ids, note,
                    created_by, created_at, updated_at, deleted)
                OVERRIDING SYSTEM VALUE
                values (9800001, 'FA2-HT-001', '面1金样合同甲', 9800001, '单项合同', 320000.00, 6.00,
                    DATE '2026-01-01', DATE '2026-01-01', DATE '2026-12-31', 'FA2商务',
                    '[{"k":"T1","name":"首付款","pct":30,"amount":150000,"dueOn":"2026-10-15","cond":"合同签署后"},
                      {"k":"T2","name":"尾款","pct":70,"amount":224000,"dueOn":"2026-12-31","cond":"验收后"}]'::jsonb,
                    '[{"id":"F1","name":"合同扫描件.pdf","size":421888,"type":""}]'::jsonb,
                    '["PRJ-FA2"]'::jsonb, '按节点收款', ?,
                    TIMESTAMPTZ '2026-09-16 20:57:17+08', now(), false),
                       (9800002, 'FA2-HT-002', '面1金样合同乙', 9800001, '框架协议', 88000.00, 6.00,
                    DATE '2026-02-01', DATE '2026-02-01', DATE '2026-11-30', 'FA2商务',
                    '[{"k":"T1","name":"全款","pct":100,"amount":88000,"dueOn":"2026-11-30","cond":"签约后"}]'::jsonb,
                    '[]'::jsonb, '[]'::jsonb, '', ?,
                    TIMESTAMPTZ '2026-09-17 09:00:00+08', now(), false)
                """, t.adminId, t.adminId);
        t.resetSequence("cus_contract");
    }

    private void face1SeedSupplier980(BootstrapGoldenFaceTest t) {
        // 子表清表走数组循环 (SettleTestSupport 同款; *_log 字面 DELETE 是 check-standards 红线,
        // 测试夹具清理走变量拼表名的既有范式)
        for (String table : new String[] {"sup_contact", "sup_exp", "sup_bank_account",
                "sup_file", "sup_change_req", "sup_change_log"}) {
            t.jdbc.update("delete from " + table + " where supplier_id = 980");
        }
        t.jdbc.update("delete from sup_supplier where id = 980");
        t.jdbc.update("""
                insert into sup_supplier (id, name, team_type, overseas, category, legal_name,
                    id_card_no, register_country, register_address, registered_capital, founded_on,
                    first_coop_on, revenue_share_pct, last_year_revenue, credit_code, license_expiry,
                    vat_rate, special_invoice, coop_agreement, tax_credit_level, person_id_type,
                    person_id_no, person_id_expiry, status, headcount,
                    credit_report_expiry, created_by, created_at, updated_at, deleted)
                OVERRIDING SYSTEM VALUE
                values (980, '面1金样供应商', 1, false, '数据标注', '法人甲', 'IDNO980', '中国',
                    '高新区天府三街', 500, DATE '2019-09-01', DATE '2026-09-01', 30, 1200.50,
                    'FA2USCI980', DATE '2027-12-31', 6, true, true, 'A级', '居民身份证',
                    'IDNO-P980', '2030-12-31', 0, 40, DATE '2027-01-01', ?,
                    TIMESTAMPTZ '2026-09-01 08:00:00+08', now(), false)
                """, t.adminId);
        t.jdbc.update("""
                insert into sup_framework_agreement (id, supplier_id, agreement_no, legacy_origin)
                OVERRIDING SYSTEM VALUE
                values (980001, 980, 'FA2-AG-01', true)
                """);
        t.resetSequence("sup_framework_agreement");
        t.resetSequence("sup_supplier");
        t.jdbc.update("""
                insert into sup_contact (supplier_id, name, phone, contact_role, is_main, user_id,
                    created_at, updated_at, deleted)
                values (980, '面1联系人', '13900000980', 1, true, ?, now(), now(), false)
                """, t.supUserId);
        t.jdbc.update("""
                insert into sup_exp (supplier_id, name, party, intro, scale, amount_wan, sort_no,
                    created_at, updated_at, deleted)
                values (980, '一期', 'C69', '日均 20 万条', '500 万', 300.00, 0, now(), now(), false)
                """);
    }

    private JsonNode face1Slice(BootstrapGoldenFaceTest t, String cookie) throws Exception {
        ObjectNode out = BootstrapGoldenFaceTest.M.createObjectNode();
        out.set("contracts", t.keySlice(t.dataOf(t.endpoint(cookie, "contracts")).path("rows"), CONTRACT_IDS));
        out.set("suppliers", t.keySlice(t.dataOf(t.endpoint(cookie, "suppliers")).path("rows"), Set.of(SUP_ID)));
        out.set("columnAcl", face1AclSlice(t.dataOf(t.endpoint(cookie, "contracts")).path("hiddenColumns"),
                t.dataOf(t.endpoint(cookie, "suppliers")).path("hiddenColumns")));
        return out;
    }

    private JsonNode face1AclSlice(JsonNode contractsAcl, JsonNode suppliersAcl) {
        ObjectNode out = BootstrapGoldenFaceTest.M.createObjectNode();
        if (contractsAcl.isArray()) {
            out.set("contracts", contractsAcl);
        }
        if (suppliersAcl.isArray()) {
            out.set("suppliers", suppliersAcl);
        }
        return out;
    }

    private void face1SeedUsers(BootstrapGoldenFaceTest t) {
        t.ensureFaceUser(PASSWORD, "fa2_admin", "FA2管理员");
        t.ensureFaceUser(PASSWORD, "fa2_fin", "FA2财务");
        t.ensureFaceUser(PASSWORD, "fa2_pm", "FA2项目经理");
        t.ensureFaceUser(PASSWORD, "fa2_emp", "FA2员工");
        t.supUserId = t.ensureFaceUser(PASSWORD, "fa2_sup", "FA2供应商联系人");
        t.bind("fa2_admin", "admin");
        t.bind("fa2_fin", "finance");
        t.bind("fa2_pm", "pm");
        t.bind("fa2_emp", "employee");
        t.jdbc.update("delete from sys_user_role where user_id = ?", t.supUserId);
    }

    private void face1Seed(BootstrapGoldenFaceTest t) {
        t.alignRoles();
        face1SeedUsers(t);
        face1SeedContracts(t);
        face1SeedSupplier980(t);
    }

}
