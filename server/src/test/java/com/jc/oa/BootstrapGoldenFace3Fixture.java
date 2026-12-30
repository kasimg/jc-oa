package com.jc.oa;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;

/**
 * FA2 面3 fixture: golden 数据种子与哨兵行切片, 供 BootstrapGoldenFaceTest 共享上下文调用。
 */
final class BootstrapGoldenFace3Fixture implements BootstrapGoldenFaceFixture {

    /** golden 落盘目录 (surefire 工作目录 = server/, 与 BootstrapGoldenFace1Test 同口径) */
    private static final Path GOLDEN_DIR = Path.of("src/test/resources/permission/golden-face3");

    private static final String PASSWORD = "Fa3cGold123";
    private static final Set<String> ACCOUNT_IDS = Set.of("BA-9921", "BA-9922");
    private static final Set<String> FLOW_IDS = Set.of("BF-9931", "BF-9932", "BF-9933", "BF-9934", "BF-9935");
    /** 五档: 档名 → 登录账号 (supplier 档 = 无角色 + sup_contact.user_id 挂载, sid=S-0982) */
    private static final Map<String, String> ACCOUNTS = Map.of(
            "admin", "fa3c_admin", "finance", "fa3c_fin", "pm", "fa3c_pm",
            "employee", "fa3c_emp", "supplier", "fa3c_sup");

    @Override
    public String label() {
        return "面3";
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
        face3Seed(test);
    }

    @Override
    public JsonNode slice(BootstrapGoldenFaceTest test, String cookie) throws Exception {
        return face3Slice(test, cookie);
    }

    private void face3SeedBankFixtures(BootstrapGoldenFaceTest t) {
        t.jdbc.update("delete from bank_flow_match where flow_id between 9921 and 9940");
        t.jdbc.update("delete from sys_field_data where biz_object in ('bank_account', 'bank_flow') "
                + "and biz_id between 9921 and 9940");
        t.jdbc.update("delete from bank_flow where id between 9921 and 9940");
        t.jdbc.update("delete from bank_account where id between 9921 and 9940");
        t.jdbc.update("delete from prj_project where id = 9903");
        face3SeedAccounts992(t);
        face3SeedFlows993(t);
    }

    private void face3SeedAccounts992(BootstrapGoldenFaceTest t) {
        t.jdbc.update("""
                insert into bank_account (id, payer, bank, short_name, balance)
                OVERRIDING SYSTEM VALUE
                values (9921, '面3付款主体甲', '工商银行', '面3工商户', 3820000.00),
                       (9922, '面3付款主体乙', '建设银行', '面3建设户', 1234.55)
                """);
        t.resetSequence("bank_account");
        t.jdbc.update("insert into sys_field_data (biz_object, biz_id, data) values "
                + "('bank_account', 9921, '{\"rule\":\"面3-工商银行（csv）\",\"monthIn\":1860000,"
                + "\"monthOut\":1240000.50}'::jsonb)");
    }

    private void face3SeedFlows993(BootstrapGoldenFaceTest t) {
        t.jdbc.update("""
                insert into bank_flow (id, bank_account_id, trade_date, direction, amount, summary,
                    counterparty, node_id, src, corrected, excluded)
                OVERRIDING SYSTEM VALUE
                values (9931, 9921, DATE '2026-09-12', 1, 96000.00, '面3房租季结', '面3物业公司',
                        (select id from exp_node where code = 'E3-1'), 1, true, 0),
                       (9932, 9921, DATE '2026-09-05', 2, 88.55, '面3客户回款', '面3客户甲', null, 0, false, 0),
                       (9933, 9921, DATE '2026-08-30', 1, 500.25, '面3互转清洗', '面3付款主体甲', null, 0, false, 1),
                       (9934, 9921, DATE '2026-08-20', 1, 214800.00, '面3结算款', '面3项目乙方', null, 0, false, 0),
                       (9935, 9921, DATE '2026-08-15', 1, 880.00, '面3月末批表态', '面3供应商丙', null, 0, false, 0)
                """);
        t.resetSequence("bank_flow");
        t.jdbc.update("insert into sys_field_data (biz_object, biz_id, data) values "
                + "('bank_flow', 9931, '{\"source\":\"自动匹配\"}'::jsonb)");
        t.jdbc.update("""
                insert into prj_project (id, code, name, start_on, status, customer_id, pm, pms, biz_owners, biz_owner)
                OVERRIDING SYSTEM VALUE values (9903, 'PRJ-FA3C', '面3金样项目', DATE '2026-08-01', 1, 999999999, '管理员', '["管理员"]'::jsonb, '["管理员"]'::jsonb, '管理员')
                """);
        // live 核销: kind=1 单据快照 (alloc 首项反查 proj) + kind=3 无单据表态 (note → matchNote)
        t.jdbc.update("""
                insert into bank_flow_match (flow_id, kind, doc_id, doc_code, mode, alloc, note, operator_name)
                values (9934, 1, 0, 'SB-2607-S001', '单号直配',
                        '[{"projectId":9903,"projectName":"面3金样项目","amount":214800}]'::jsonb, '', '面3冒烟'),
                       (9935, 3, 0, '', '单号直配', '[]'::jsonb, '与供应商电话核对, 本笔为月末批', '面3冒烟')
                """);
    }

    private void face3SeedSupplier982(BootstrapGoldenFaceTest t) {
        // 同 fork 发号类可先占 982 号段档案行 —— 显式清掉, 钉死「无档案行」前提 (golden supplierName 折空串才成立)
        t.jdbc.update("delete from sup_supplier where id = 982");
        t.jdbc.update("delete from sup_contact where supplier_id = 982");
        t.jdbc.update("""
                insert into sup_contact (supplier_id, name, phone, contact_role, is_main, user_id,
                    created_at, updated_at, deleted)
                values (982, '面3联系人', '13900000982', 1, true, ?, now(), now(), false)
                """, t.supUserId);
    }

    private JsonNode face3Slice(BootstrapGoldenFaceTest t, String cookie) throws Exception {
        ObjectNode out = BootstrapGoldenFaceTest.M.createObjectNode();
        out.set("bankAccounts", t.keySlice(t.dataOf(t.endpoint(cookie, "bankAccounts")).path("rows"), "id", ACCOUNT_IDS));
        out.set("bankFlows", t.keySlice(t.dataOf(t.endpoint(cookie, "bankFlows")).path("rows"), "id", FLOW_IDS));
        out.set("columnAcl", face3AclSlice(t.dataOf(t.endpoint(cookie, "bankAccounts")).path("hiddenColumns"),
                t.dataOf(t.endpoint(cookie, "bankFlows")).path("hiddenColumns")));
        return out;
    }

    private JsonNode face3AclSlice(JsonNode accountsAcl, JsonNode flowsAcl) {
        ObjectNode out = BootstrapGoldenFaceTest.M.createObjectNode();
        if (accountsAcl.isArray()) {
            out.set("bankAccounts", accountsAcl);
        }
        if (flowsAcl.isArray()) {
            out.set("bankFlows", flowsAcl);
        }
        return out;
    }

    private void face3SeedUsers(BootstrapGoldenFaceTest t) {
        t.ensureFaceUser(PASSWORD, "fa3c_admin", "面3管理员");
        t.ensureFaceUser(PASSWORD, "fa3c_fin", "面3财务");
        t.ensureFaceUser(PASSWORD, "fa3c_pm", "面3项目经理");
        t.ensureFaceUser(PASSWORD, "fa3c_emp", "面3员工");
        t.supUserId = t.ensureFaceUser(PASSWORD, "fa3c_sup", "面3供应商联系人");
        t.bind("fa3c_admin", "admin");
        t.bind("fa3c_fin", "finance");
        t.bind("fa3c_pm", "pm");
        t.bind("fa3c_emp", "employee");
        t.jdbc.update("delete from sys_user_role where user_id = ?", t.supUserId);
    }

    private void face3Seed(BootstrapGoldenFaceTest t) {
        t.alignRoles();
        face3SeedUsers(t);
        face3SeedBankFixtures(t);
        face3SeedSupplier982(t);
    }

}
