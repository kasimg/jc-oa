package com.jc.oa;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;

/**
 * FA2 面6 fixture: golden 数据种子与哨兵行切片, 供 BootstrapGoldenFaceTest 共享上下文调用。
 */
final class BootstrapGoldenFace6Fixture implements BootstrapGoldenFaceFixture {

    private static final Path GOLDEN_DIR = Path.of("src/test/resources/permission/golden-face6");

    private static final String PASSWORD = "Fa6aGold123";
    private static final String TS_6 = "2099-01-01 08:00:00+08";
    private static final Set<String> CUSTOMER_IDS = Set.of("9961", "9962");
    /** 五档: 档名 → 登录账号 (supplier 档 = 无角色 + sup_contact.user_id 挂载, sid=S-0986) */
    private static final Map<String, String> ACCOUNTS = Map.of(
            "admin", "fa6_admin", "finance", "fa6_fin", "pm", "fa6_pm",
            "employee", "fa6_emp", "supplier", "fa6_sup");

    @Override
    public String label() {
        return "面6";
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
        face6Seed(test);
    }

    @Override
    public JsonNode slice(BootstrapGoldenFaceTest test, String cookie) throws Exception {
        return face6Slice(test, cookie);
    }

    private void face6SeedFixtures(BootstrapGoldenFaceTest t) {
        t.jdbc.execute("""
                delete from cus_customer_invoice where customer_id between 9961 and 9963;
                delete from cus_customer where id between 9961 and 9963;
                delete from fin_receivable where id = 9961;
                delete from prj_project where id = 9911;
                """);
        face6SeedCustomers996(t);
        face6SeedProjectAndAr(t);
    }

    private void face6SeedCustomers996(BootstrapGoldenFaceTest t) {
        t.jdbc.update("""
                insert into cus_customer (id, name, code, short_name, industry, contact_name,
                    contact_phone, status, remark, biz_owners, biz_owner, created_at, updated_at)
                OVERRIDING SYSTEM VALUE
                values (9961, '面6金样客户甲', 'FA6-C1', '面6甲', '信息技术', '面6对接人', '13800009961',
                            0, '面6备注', '管理员', '管理员', ?::timestamptz, ?::timestamptz),
                       (9962, '面6金样客户乙', 'FA6-C2', '', '', '', '', 0, '', '管理员', '管理员', ?::timestamptz, ?::timestamptz)
                """, TS_6, TS_6, TS_6, TS_6);
        t.jdbc.update("""
                insert into cus_customer_invoice (customer_id, title, tax_no, phone, bank_name,
                    bank_account, address, mail_address, created_at, updated_at)
                values (9961, '面6开票抬头', '91110108MA01C1234A', '13800009961', '面6银行', '110908019910901',
                        '面6地址', 'fa6@x.y', now(), now())
                """);
    }

    private void face6SeedProjectAndAr(BootstrapGoldenFaceTest t) {
        t.jdbc.update("""
                insert into prj_project (id, code, name, start_on, status, customer_id, pm, pms, biz_owners, biz_owner, members,
                    created_by, created_at, updated_at)
                OVERRIDING SYSTEM VALUE
                values (9911, 'PRJ-FA6', '面6金样项目', DATE '2026-06-01', 1, 9961, '管理员',
                        '["管理员"]'::jsonb, '["管理员"]'::jsonb, '管理员', '[]'::jsonb, null, now(), now())
                """);
        t.jdbc.update("""
                insert into fin_receivable (id, code, customer_id, customer_name, project_id,
                    project_name, invoice_no, amount, status, due_on, received_on, remark)
                OVERRIDING SYSTEM VALUE
                values (9961, 'FA6-AR-01', 9961, '面6金样客户甲', 9911, '面6金样项目', '25********61',
                        412000.00, 2, DATE '2026-08-08', DATE '2026-08-05', '面6金样应收'),
                       (9962, 'FA6-AR-02', 9962, '面6金样客户乙', null, null, null,
                        88.55, 0, null, null, '')
                """);
    }

    private void face6SeedSupplier986(BootstrapGoldenFaceTest t) {
        // 同 fork 发号类可先占 986 号段档案行 —— 显式清掉, 钉死「无档案行」前提 (golden supplierName 折空串才成立)
        t.jdbc.update("delete from sup_supplier where id = 986");
        t.jdbc.update("delete from sup_contact where supplier_id = 986");
        t.jdbc.update("insert into sup_contact (supplier_id, name, phone, contact_role, is_main, user_id, "
                + "created_at, updated_at, deleted) values (986, '面6联系人', '13900009986', 1, true, ?, "
                + "now(), now(), false)", t.supUserId);
    }

    private JsonNode face6Slice(BootstrapGoldenFaceTest t, String cookie) throws Exception {
        ObjectNode out = BootstrapGoldenFaceTest.M.createObjectNode();
        JsonNode data = t.dataOf(t.endpoint(cookie, "customers"));
        out.set("customers", t.keySlice(data.path("rows"), CUSTOMER_IDS));
        out.set("columnAcl", face6AclSlice(data.path("hiddenColumns")));
        return out;
    }

    private JsonNode face6AclSlice(JsonNode customersAcl) {
        ObjectNode out = BootstrapGoldenFaceTest.M.createObjectNode();
        if (customersAcl.isArray()) {
            out.set("customers", customersAcl);
        }
        return out;
    }

    private void face6SeedUsers(BootstrapGoldenFaceTest t) {
        t.ensureFaceUser(PASSWORD, "fa6_admin", "面6管理员");
        t.ensureFaceUser(PASSWORD, "fa6_fin", "面6财务");
        t.ensureFaceUser(PASSWORD, "fa6_pm", "面6项目经理");
        t.ensureFaceUser(PASSWORD, "fa6_emp", "面6员工");
        t.supUserId = t.ensureFaceUser(PASSWORD, "fa6_sup", "面6供应商联系人");
        t.bind("fa6_admin", "admin");
        t.bind("fa6_fin", "finance");
        t.bind("fa6_pm", "pm");
        t.bind("fa6_emp", "employee");
        t.jdbc.update("delete from sys_user_role where user_id = ?", t.supUserId);
    }

    private void face6Seed(BootstrapGoldenFaceTest t) {
        t.alignRoles();
        face6SeedUsers(t);
        face6SeedFixtures(t);
        face6SeedSupplier986(t);
    }

}
