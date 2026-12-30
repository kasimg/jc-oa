package com.jc.oa;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;

/**
 * FA2 面2 fixture: golden 数据种子与哨兵行切片, 供 BootstrapGoldenFaceTest 共享上下文调用。
 */
final class BootstrapGoldenFace2Fixture implements BootstrapGoldenFaceFixture {

    /** golden 落盘目录 (surefire 工作目录 = server/, 与 BootstrapGoldenFace1Test 同口径) */
    private static final Path GOLDEN_DIR = Path.of("src/test/resources/permission/golden-face2");

    private static final String PASSWORD = "Fa2bGold123";
    private static final Set<String> RECEIVABLE_IDS = Set.of("AR-FA2B-01", "AR-FA2B-02", "AR-FA2B-03");
    private static final Set<String> INVOICE_NOS = Set.of("FA2B-INV-01", "FA2B-INV-02", "FA2B-INV-03");
    /** 五档: 档名 → 登录账号 (supplier 档 = 无角色 + sup_contact.user_id 挂载, sid=S-0981) */
    private static final Map<String, String> ACCOUNTS = Map.of(
            "admin", "fa2b_admin", "finance", "fa2b_fin", "pm", "fa2b_pm",
            "employee", "fa2b_emp", "supplier", "fa2b_sup");

    @Override
    public String label() {
        return "面2";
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
        face2Seed(test);
    }

    @Override
    public JsonNode slice(BootstrapGoldenFaceTest test, String cookie) throws Exception {
        return face2Slice(test, cookie);
    }

    private void face2SeedArFixtures(BootstrapGoldenFaceTest t) {
        t.jdbc.update("delete from fin_ar_dunning where receivable_id between 9901 and 9910");
        t.jdbc.update("delete from sys_field_data where biz_object = 'fin_receivable' "
                + "and biz_id between 9901 and 9910");
        t.jdbc.update("delete from fin_receivable where id between 9901 and 9910");
        t.jdbc.update("delete from fin_invoice where id between 9901 and 9910");
        t.jdbc.update("delete from cus_customer where id = 9901");
        t.jdbc.update("delete from prj_project where id in (9901, 9902)");
        face2SeedProjects990(t);
        face2SeedReceivables990(t);
        face2SeedInvoices990(t);
        face2SeedArNesting(t);
    }

    private void face2SeedProjects990(BootstrapGoldenFaceTest t) {
        t.jdbc.update("""
                insert into cus_customer (id, name, code, status, biz_owners, biz_owner, created_by, created_at, updated_at)
                OVERRIDING SYSTEM VALUE values (9901, '面2金样客户', 'AR-C9901', 0, '管理员', '管理员', null, now(), now())
                """);
        t.jdbc.update("""
                insert into prj_project (id, code, name, start_on, status, customer_id, pm, pms, biz_owners, biz_owner, members,
                    created_by, created_at, updated_at)
                OVERRIDING SYSTEM VALUE
                values (9901, 'PRJ-FA2B', '面2金样项目', DATE '2026-06-01', 1, 9901, '面2项目经理',
                        '["面2项目经理"]'::jsonb, '["管理员"]'::jsonb, '管理员', '["面2员工"]'::jsonb, null, now(), now()),
                       (9902, 'PRJ-FA2X', '面2无人项目', DATE '2026-06-01', 1, 9901, '管理员',
                        '["管理员"]'::jsonb, '["管理员"]'::jsonb, '管理员', '[]'::jsonb, null, now(), now())
                """);
    }

    private void face2SeedReceivables990(BootstrapGoldenFaceTest t) {
        t.jdbc.update("""
                insert into fin_receivable (id, code, customer_id, customer_name, project_id,
                    project_name, invoice_no, amount, status, due_on, received_on, remark)
                OVERRIDING SYSTEM VALUE
                values (9901, 'AR-FA2B-01', 9901, '面2金样客户', 9901, '面2金样项目', '25********01',
                        412000.00, 2, DATE '2026-08-08', DATE '2026-08-05', '面2金样应收'),
                       (9902, 'AR-FA2B-02', 9901, '面2金样客户', null, null, null,
                        88.50, 0, null, null, ''),
                       (9903, 'AR-FA2B-03', 9901, '面2金样客户', 9902, '面2无人项目', null,
                        1234.00, 1, DATE '2026-10-20', null, '')
                """);
        t.resetSequence("fin_receivable");
    }

    private void face2SeedInvoices990(BootstrapGoldenFaceTest t) {
        t.jdbc.update("""
                insert into fin_invoice (id, invoice_no, direction, invoice_type, issued_on,
                    amount_incl, tax_rate, deduct_type, pay_state, customer_id, project_id, supplier_id)
                OVERRIDING SYSTEM VALUE
                values (9901, 'FA2B-INV-01', 1, '专票', DATE '2026-07-08', 412000.00, 0.06, 1, 0, 9901, 9901, null),
                       (9902, 'FA2B-INV-02', 1, '普票', DATE '2026-07-01', 88.50, 0.06, 1, 0, 9901, null, null),
                       (9903, 'FA2B-INV-03', 2, '专票', DATE '2026-06-20', 50000.55, 0.06, 2, 1, null, 9901, 981)
                """);
        t.resetSequence("fin_invoice");
    }

    private void face2SeedArNesting(BootstrapGoldenFaceTest t) {
        t.jdbc.update("""
                insert into fin_ar_log (receivable_id, action, detail, operator_name, created_at)
                values (9901, 'INVOICE', '开票并生成待收款', '面2财务', TIMESTAMPTZ '2026-07-08 10:12:00+08'),
                       (9901, 'RECEIVE', '确认收款到账', '面2项目经理', TIMESTAMPTZ '2026-08-05 14:20:00+08')
                """);
        t.jdbc.update("""
                insert into fin_ar_dunning (receivable_id, method, content, operator_name, created_at)
                values (9901, 1, '财务走款中', '面2财务', TIMESTAMPTZ '2026-08-20 11:05:00+08'),
                       (9901, 3, '群内催办', '面2项目经理', TIMESTAMPTZ '2026-09-05 15:40:00+08')
                """);
        t.jdbc.update("""
                insert into sys_field_data (biz_object, biz_id, data)
                values ('fin_receivable', 9901,
                        '[{"id":"AF1","name":"结算单.pdf","size":204800,"at":"2026-09-10 10:00:00","path":""}]'::jsonb)
                """);
    }

    private void face2SeedSupplier981(BootstrapGoldenFaceTest t) {
        // 同 fork 发号类可先占 981 号段档案行 —— 显式清掉, 钉死「无档案行」前提 (golden supplierName 折空串才成立)
        t.jdbc.update("delete from sup_supplier where id = 981");
        t.jdbc.update("delete from sup_contact where supplier_id = 981");
        t.jdbc.update("""
                insert into sup_contact (supplier_id, name, phone, contact_role, is_main, user_id,
                    created_at, updated_at, deleted)
                values (981, '面2联系人', '13900000981', 1, true, ?, now(), now(), false)
                """, t.supUserId);
    }

    private JsonNode face2Slice(BootstrapGoldenFaceTest t, String cookie) throws Exception {
        ObjectNode out = BootstrapGoldenFaceTest.M.createObjectNode();
        out.set("receivables", t.keySlice(t.dataOf(t.endpoint(cookie, "receivables")).path("rows"), "id", RECEIVABLE_IDS));
        out.set("invoices", t.keySlice(t.dataOf(t.endpoint(cookie, "invoices")).path("rows"), "no", INVOICE_NOS));
        out.set("columnAcl", face2AclSlice(t.dataOf(t.endpoint(cookie, "receivables")).path("hiddenColumns"),
                t.dataOf(t.endpoint(cookie, "invoices")).path("hiddenColumns")));
        return out;
    }

    private JsonNode face2AclSlice(JsonNode receivablesAcl, JsonNode invoicesAcl) {
        ObjectNode out = BootstrapGoldenFaceTest.M.createObjectNode();
        if (receivablesAcl.isArray()) {
            out.set("receivables", receivablesAcl);
        }
        if (invoicesAcl.isArray()) {
            out.set("invoices", invoicesAcl);
        }
        return out;
    }

    private void face2SeedUsers(BootstrapGoldenFaceTest t) {
        t.ensureFaceUser(PASSWORD, "fa2b_admin", "面2管理员");
        t.ensureFaceUser(PASSWORD, "fa2b_fin", "面2财务");
        t.ensureFaceUser(PASSWORD, "fa2b_pm", "面2项目经理");
        t.ensureFaceUser(PASSWORD, "fa2b_emp", "面2员工");
        t.supUserId = t.ensureFaceUser(PASSWORD, "fa2b_sup", "面2供应商联系人");
        t.bind("fa2b_admin", "admin");
        t.bind("fa2b_fin", "finance");
        t.bind("fa2b_pm", "pm");
        t.bind("fa2b_emp", "employee");
        t.jdbc.update("delete from sys_user_role where user_id = ?", t.supUserId);
    }

    private void face2Seed(BootstrapGoldenFaceTest t) {
        t.alignRoles();
        face2SeedUsers(t);
        face2SeedArFixtures(t);
        face2SeedSupplier981(t);
    }

}
