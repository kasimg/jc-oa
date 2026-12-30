package com.jc.oa;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;

/**
 * FA2 面5 fixture: golden 数据种子与哨兵行切片, 供 BootstrapGoldenFaceTest 共享上下文调用。
 */
final class BootstrapGoldenFace5Fixture implements BootstrapGoldenFaceFixture {

    private static final Path GOLDEN_DIR = Path.of("src/test/resources/permission/golden-face5");

    private static final String PASSWORD = "Fa5aGold123";
    private static final String TS_5 = "2099-01-01 08:00:00+08";
    private static final Set<String> APPLY_CODES = Set.of("SA-FA5-901", "SA-FA5-902", "SA-FA5-903", "SA-FA5-904");
    private static final Set<String> BILL_CODES = Set.of("SB-FA5-901", "SB-FA5-902");
    private static final Set<String> REIM_CODES = Set.of("BXMFA5901", "BXMFA5902", "BXMFA5903", "BXMFA5904");
    /** 五档: 档名 → 登录账号 (supplier 档 = 无角色 + sup_contact.user_id 挂载, sid=S-0984) */
    private static final Map<String, String> ACCOUNTS = Map.of(
            "admin", "fa5_admin", "finance", "fa5_fin", "pm", "fa5_pm",
            "employee", "fa5_emp", "supplier", "fa5_sup");

    @Override
    public String label() {
        return "面5";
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
        face5Seed(test);
    }

    @Override
    public JsonNode slice(BootstrapGoldenFaceTest test, String cookie) throws Exception {
        return face5Slice(test, cookie);
    }

    private void face5SeedFixtures(BootstrapGoldenFaceTest t) {
        t.jdbc.execute("""
                delete from settle_apply_line where apply_id between 9971 and 9974;
                delete from settle_apply_step where apply_id between 9971 and 9974;
                delete from settle_apply where id between 9971 and 9974;
                delete from settle_bill_apply where bill_id between 9981 and 9982;
                delete from settle_bill where id between 9981 and 9982;
                delete from reim_reimbursement where id between 9975 and 9978;
                delete from prj_project where id between 9907 and 9909;
                delete from sys_field_data where biz_object = 'settle_apply_line' and biz_id between 99711 and 99712
                """);
        face5SeedProjects990(t);
        face5SeedApplies997(t);
        face5SeedBills998(t);
        face5SeedReims9975(t);
    }

    private void face5SeedProjects990(BootstrapGoldenFaceTest t) {
        t.jdbc.update("""
                insert into prj_project (id, code, name, start_on, status, customer_id, pm, pms,
                    biz_owners, biz_owner, members, assistants, created_by, created_at, updated_at)
                OVERRIDING SYSTEM VALUE
                values (9907, 'PRJ-FA5A', '面5金样项目', DATE '2026-06-01', 1, 999999999, '面5项目经理',
                            '["面5项目经理"]'::jsonb, '["管理员"]'::jsonb, '管理员', '["面5员工"]'::jsonb, '[]'::jsonb, null, ?::timestamptz, ?::timestamptz),
                       (9908, 'PRJ-FA5P', '面5副理项目', DATE '2026-06-01', 1, 999999999, '管理员',
                            '["面5项目经理"]'::jsonb, '["管理员"]'::jsonb, '管理员', '[]'::jsonb, '[]'::jsonb, null, ?::timestamptz, ?::timestamptz),
                       (9909, 'PRJ-FA5X', '面5无人项目', DATE '2026-06-01', 1, 999999999, '管理员',
                            '["管理员"]'::jsonb, '["管理员"]'::jsonb, '管理员', '[]'::jsonb, '[]'::jsonb, null, ?::timestamptz, ?::timestamptz)
                """, TS_5, TS_5, TS_5, TS_5, TS_5, TS_5);
    }

    private void face5SeedApplies997(BootstrapGoldenFaceTest t) {
        t.jdbc.update("""
                insert into settle_apply (id, code, project_id, project_name, supplier_id, supplier_name,
                    period, pay_month, pay_way, payer_id, payer_name, status, version, amount_total,
                    bonus_total, initiator_name, created_at, updated_at)
                OVERRIDING SYSTEM VALUE
                values (9971, 'SA-FA5-901', 9907, '面5金样项目', 984, '面5供应商甲', '2099-01', '2099-02',
                            3, 1, '镇江嘉创', 4, 1, 103.05, 2.50, '面5张三', ?::timestamptz, ?::timestamptz),
                       (9972, 'SA-FA5-902', 9909, '面5无人项目', 984, '面5供应商甲', '2099-01', '2099-02',
                            1, 1, '镇江嘉创', 0, 1, 100, 0, '面5张三', ?::timestamptz, ?::timestamptz),
                       (9973, 'SA-FA5-903', 9907, '面5金样项目', 985, '面5供应商乙', '2099-01', '2099-02',
                            3, 1, '镇江嘉创', 2, 1, 77.70, 0, '面5李四', ?::timestamptz, ?::timestamptz),
                       (9974, 'SA-FA5-904', 9908, '面5副理项目', 984, '面5供应商甲', '2099-01', '2099-02',
                            2, 1, '镇江嘉创', 6, 2, 55, 0, '面5张三', ?::timestamptz, ?::timestamptz)
                """, TS_5, TS_5, TS_5, TS_5, TS_5, TS_5, TS_5, TS_5);
        t.jdbc.update("""
                insert into settle_apply_line (id, apply_id, data_type, unit, qty, price, amount, bonus)
                OVERRIDING SYSTEM VALUE
                values (99711, 9971, '面5标注', '条', 100.5, 60.5, 100.55, 2.5),
                       (99712, 9971, '面5质检', '件', 10, NULL, 0, 0)
                """);
        t.jdbc.update("insert into settle_apply_step (apply_id, version, node, action, operator_name, "
                + "comment, created_at) values (9971, 1, '商务', 1, '面5张三', '发起申请', ?::timestamptz)", TS_5);
    }

    private void face5SeedBills998(BootstrapGoldenFaceTest t) {
        t.jdbc.update("""
                insert into settle_bill (id, code, supplier_id, supplier_name, payer_id, payer_name,
                    pay_month, periods, amount, status, stamp_count, invoice_count, generated_by_name,
                    account_id, bank_snapshot, account_snapshot, amount_mid, amount_end, created_at, updated_at)
                OVERRIDING SYSTEM VALUE
                values (9981, 'SB-FA5-901', 984, '面5供应商甲', 1, '镇江嘉创', '2099-02', '["2099-01"]'::jsonb,
                            88.55, 2, 1, 1, '面5生成员', 1, '工商银行面5分行', '4402****9841', 40.00, 48.55,
                            ?::timestamptz, ?::timestamptz),
                       (9982, 'SB-FA5-902', 985, '面5供应商乙', 1, '镇江嘉创', '2099-02', '["2099-01"]'::jsonb,
                            1234, 0, 0, 0, '面5生成员', 1, '工商银行面5分行', '4402****9851', 1000, 234,
                            ?::timestamptz, ?::timestamptz)
                """, "2099-02-01 10:00:00+08", "2099-02-01 10:00:00+08",
                "2099-02-02 10:00:00+08", "2099-02-02 10:00:00+08");
        t.jdbc.update("insert into settle_bill_log (bill_id, action, detail, operator_name, created_at) "
                + "values (9981, '提交', '面5上传结算材料', '面5张三', ?::timestamptz)", TS_5);
    }

    private void face5SeedReims9975(BootstrapGoldenFaceTest t) {
        t.jdbc.update("""
                insert into reim_reimbursement (id, code, user_id, person_name, dept, amount, reason,
                    fee_type, project_id, node_id, pay_note, state, invoice_count, ver,
                    created_at, updated_at)
                OVERRIDING SYSTEM VALUE
                values (9975, 'BXMFA5901', ?, '面5张三', '交付部', 100, '面5差旅报销', 1, 9907, null,
                            '走对公', 3, 1, 1, ?::timestamptz, ?::timestamptz),
                       (9976, 'BXMFA5902', ?, '面5李四', '交付部', 99.99, '面5无人档', 1, 9909, null,
                            '', 0, 1, 1, ?::timestamptz, ?::timestamptz),
                       (9977, 'BXMFA5903', ?, '面5王五', '交付部', 300, '面5副理档', 1, 9908, null,
                            '', 1, 1, 1, ?::timestamptz, ?::timestamptz),
                       (9978, 'BXMFA5904', ?, '面5赵六', '交付部', 42, '面5非项目档', 2, null, null,
                            '', 2, 1, 1, ?::timestamptz, ?::timestamptz)
                """, t.supUserId, TS_5, TS_5, t.supUserId, TS_5, TS_5, t.supUserId, TS_5, TS_5, t.supUserId, TS_5, TS_5);
        t.jdbc.update("""
                update reim_reimbursement set inv_files =
                    '[{"id":"fa5inv01","name":"fa5.jpg","size":204800,"type":"image/jpeg"}]'::jsonb
                where id = 9975
                """);
        t.jdbc.update("insert into reim_log (reim_id, action, detail, operator_name, created_at) "
                + "values (9975, 'APPLY', '发起报销申请', '面5张三', ?::timestamptz)", TS_5);
    }

    private void face5SeedSupplier984(BootstrapGoldenFaceTest t) {
        // 同 fork 发号类可先占 984/985 号段 (4-fork 类序随机器序) —— 清掉钉死「无档案行」前提 (面1 同款防御)
        t.jdbc.update("delete from sup_supplier where id in (984, 985)");
        t.jdbc.update("delete from sup_contact where supplier_id = 984");
        t.jdbc.update("insert into sup_contact (supplier_id, name, phone, contact_role, is_main, user_id, "
                + "created_at, updated_at, deleted) values (984, '面5联系人', '13900000984', 1, true, ?, "
                + "now(), now(), false)", t.supUserId);
    }

    private JsonNode face5Slice(BootstrapGoldenFaceTest t, String cookie) throws Exception {
        JsonNode applies = BootstrapGoldenFaceTest.M.readTree(t.endpoint(cookie, "settleApplies")).path("data");
        JsonNode bills = BootstrapGoldenFaceTest.M.readTree(t.endpoint(cookie, "settleBills")).path("data");
        JsonNode reims = BootstrapGoldenFaceTest.M.readTree(t.endpoint(cookie, "reimbursements")).path("data");
        ObjectNode out = BootstrapGoldenFaceTest.M.createObjectNode();
        out.set("settleApplies", t.keySlice(applies.path("rows"), APPLY_CODES));
        out.set("settleBills", t.keySlice(bills.path("rows"), BILL_CODES));
        out.set("reimbursements", t.keySlice(reims.path("rows"), REIM_CODES));
        out.set("columnAcl", face5AclSlice(applies.path("hiddenColumns"),
                bills.path("hiddenColumns"), reims.path("hiddenColumns")));
        return out;
    }

    private JsonNode face5AclSlice(JsonNode appliesAcl, JsonNode billsAcl, JsonNode reimsAcl) {
        ObjectNode out = BootstrapGoldenFaceTest.M.createObjectNode();
        if (appliesAcl.isArray()) out.set("settleApplies", appliesAcl);
        if (billsAcl.isArray()) out.set("settleBills", billsAcl);
        if (reimsAcl.isArray()) out.set("reimbursements", reimsAcl);
        return out;
    }

    private void face5SeedUsers(BootstrapGoldenFaceTest t) {
        t.ensureFaceUser(PASSWORD, "fa5_admin", "面5管理员");
        t.ensureFaceUser(PASSWORD, "fa5_fin", "面5财务");
        t.ensureFaceUser(PASSWORD, "fa5_pm", "面5项目经理");
        t.ensureFaceUser(PASSWORD, "fa5_emp", "面5员工");
        t.supUserId = t.ensureFaceUser(PASSWORD, "fa5_sup", "面5供应商联系人");
        t.bind("fa5_admin", "admin");
        t.bind("fa5_fin", "finance");
        t.bind("fa5_pm", "pm");
        t.bind("fa5_emp", "employee");
        t.jdbc.update("delete from sys_user_role where user_id = ?", t.supUserId);
    }

    private void face5Seed(BootstrapGoldenFaceTest t) {
        t.alignRoles();
        face5SeedUsers(t);
        face5SeedFixtures(t);
        face5SeedSupplier984(t);
    }

}
