package com.jc.oa;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;

/**
 * FA2 面4 fixture: golden 数据种子与哨兵行切片, 供 BootstrapGoldenFaceTest 共享上下文调用。
 */
final class BootstrapGoldenFace4Fixture implements BootstrapGoldenFaceFixture {

    /** golden 落盘目录 (surefire 工作目录 = server/, 与 BootstrapGoldenFace1Test 同口径) */
    private static final Path GOLDEN_DIR = Path.of("src/test/resources/permission/golden-face4");

    private static final String PASSWORD = "Fa4aGold123";
    private static final Set<String> PROJECT_CODES = Set.of("PRJ-FA4A", "PRJ-FA4P", "PRJ-FA4X");
    private static final Set<String> COST_MONTHS = Set.of("2099-01", "2099-02");
    /** 五档: 档名 → 登录账号 (supplier 档 = 无角色 + sup_contact.user_id 挂载, sid=S-0983) */
    private static final Map<String, String> ACCOUNTS = Map.of(
            "admin", "fa4_admin", "finance", "fa4_fin", "pm", "fa4_pm",
            "employee", "fa4_emp", "supplier", "fa4_sup");

    @Override
    public String label() {
        return "面4";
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
        face4Seed(test);
    }

    @Override
    public JsonNode slice(BootstrapGoldenFaceTest test, String cookie) throws Exception {
        return face4Slice(test, cookie);
    }

    private void face4SeedPrjFixtures(BootstrapGoldenFaceTest t) {
        t.jdbc.update("delete from prj_pricing_line where project_id in (9904, 9905, 9906)");
        t.jdbc.update("delete from prj_pricing where project_id in (9904, 9905, 9906)");
        t.jdbc.update("delete from prj_project where id in (9904, 9905, 9906)");
        t.jdbc.update("delete from cost where id between 9961 and 9970");
        face4SeedProjects990(t);
        face4SeedPricing995(t);
        face4SeedCosts996(t);
    }

    private void face4SeedProjects990(BootstrapGoldenFaceTest t) {
        t.jdbc.update("""
                insert into prj_project (id, code, name, start_on, status, customer_id, pm, pms,
                    biz_owners, biz_owner, members, assistants, created_by, created_at, updated_at)
                OVERRIDING SYSTEM VALUE
                values (9904, 'PRJ-FA4A', '面4金样项目', DATE '2026-06-01', 1, 999999999, '面4项目经理',
                        '["面4项目经理"]'::jsonb, '["管理员"]'::jsonb, '管理员', '["面4员工"]'::jsonb, '[]'::jsonb, null,
                        TIMESTAMPTZ '2026-06-01 08:00:00+08', TIMESTAMPTZ '2026-06-01 08:00:00+08'),
                       (9905, 'PRJ-FA4P', '面4副理项目', DATE '2026-06-01', 1, 999999999, '管理员',
                        '["面4项目经理"]'::jsonb, '["管理员"]'::jsonb, '管理员', '[]'::jsonb, '[]'::jsonb, null,
                        TIMESTAMPTZ '2026-06-01 08:00:00+08', TIMESTAMPTZ '2026-06-01 08:00:00+08'),
                       (9906, 'PRJ-FA4X', '面4无人项目', DATE '2026-06-01', 1, 999999999, '管理员',
                        '["管理员"]'::jsonb, '["管理员"]'::jsonb, '管理员', '[]'::jsonb, '[]'::jsonb, null,
                        TIMESTAMPTZ '2026-06-01 08:00:00+08', TIMESTAMPTZ '2026-06-01 08:00:00+08')
                """);
        t.resetSequence("prj_project");
    }

    private void face4SeedPricing995(BootstrapGoldenFaceTest t) {
        t.jdbc.update("""
                insert into prj_pricing_line (id, project_id, stage, template_id, sort_no)
                OVERRIDING SYSTEM VALUE
                values (9950, 9904, '一阶段',
                        (select id from prj_combo_template where name = '数据类型×单位' and deleted = false limit 1), 0),
                       (9953, 9904, '二阶段',
                        (select id from prj_combo_template where name = '数据类型×单位' and deleted = false limit 1), 1)
                """);
        t.jdbc.update("""
                insert into prj_pricing (id, project_id, supplier_id, parent_line_id, combination_row_id,
                    factor_vals, data_type, unit, stage, ar_price, ap_price, est_qty, done_qty, done_manual,
                    supplier_headcount, ranges, base_done)
                OVERRIDING SYSTEM VALUE
                values (9951, 9904, 983, NULL, 9952,
                        '{}'::jsonb, '面4标注', '条', '一阶段', NULL, 60.50, 0, 0, 0,
                        10, '[{"ap":60.5,"ar":100.5,"from":"2026-06-01","to":"2026-06-30","note":""}]'::jsonb, 0),
                       (9952, 9904, NULL, 9950, NULL,
                        '{"data_type":"面4标注","unit":"条"}'::jsonb, '面4标注', '条', '一阶段', 100.50, NULL,
                        1000.00, 20, 0, 10, '[]'::jsonb, 20),
                       (9954, 9904, NULL, 9953, NULL,
                        '{"data_type":"面4质检","unit":"件"}'::jsonb, '面4质检', '件', '二阶段', 100.50, NULL,
                        100.00, 0, 0, 0, '[]'::jsonb, 0)
                """);
        t.jdbc.update("update prj_project set ar_price = 100.50 where id = 9904");
        t.resetSequence("prj_pricing");
    }

    private void face4SeedCosts996(BootstrapGoldenFaceTest t) {
        t.jdbc.update("""
                insert into cost (id, node_id, period, amount, source)
                OVERRIDING SYSTEM VALUE
                values (9961, (select id from exp_node where code = 'E3-1'), '2099-01', 123400.00, 1),
                       (9962, (select id from exp_node where code = 'E3-1'), '2099-02', 88.55, 3)
                """);
        t.resetSequence("cost");
    }

    private void face4SeedSupplier983(BootstrapGoldenFaceTest t) {
        // 同 fork 发号类可先占 983 号段档案行 —— 显式清掉, 钉死「无档案行」前提 (golden supplierName 折空串才成立)
        t.jdbc.update("delete from sup_supplier where id = 983");
        t.jdbc.update("delete from sup_contact where supplier_id = 983");
        t.jdbc.update("""
                insert into sup_contact (supplier_id, name, phone, contact_role, is_main, user_id,
                    created_at, updated_at, deleted)
                values (983, '面4联系人', '13900000983', 1, true, ?, now(), now(), false)
                """, t.supUserId);
    }

    private JsonNode face4Slice(BootstrapGoldenFaceTest t, String cookie) throws Exception {
        ObjectNode out = BootstrapGoldenFaceTest.M.createObjectNode();
        out.set("projects", t.keySlice(t.dataOf(t.endpoint(cookie, "projects")).path("rows"), "id", PROJECT_CODES));
        out.set("costs", t.keySlice(t.dataOf(t.endpoint(cookie, "costs")).path("rows"), "month", COST_MONTHS));
        out.set("columnAcl", face4AclSlice(t.dataOf(t.endpoint(cookie, "projects")).path("hiddenColumns"),
                t.dataOf(t.endpoint(cookie, "costs")).path("hiddenColumns")));
        return out;
    }

    private JsonNode face4AclSlice(JsonNode projectsAcl, JsonNode costsAcl) {
        ObjectNode out = BootstrapGoldenFaceTest.M.createObjectNode();
        if (projectsAcl.isArray()) {
            out.set("projects", projectsAcl);
        }
        if (costsAcl.isArray()) {
            out.set("costs", costsAcl);
        }
        return out;
    }

    private void face4SeedUsers(BootstrapGoldenFaceTest t) {
        t.ensureFaceUser(PASSWORD, "fa4_admin", "面4管理员");
        t.ensureFaceUser(PASSWORD, "fa4_fin", "面4财务");
        t.ensureFaceUser(PASSWORD, "fa4_pm", "面4项目经理");
        t.ensureFaceUser(PASSWORD, "fa4_emp", "面4员工");
        t.supUserId = t.ensureFaceUser(PASSWORD, "fa4_sup", "面4供应商联系人");
        t.bind("fa4_admin", "admin");
        t.bind("fa4_fin", "finance");
        t.bind("fa4_pm", "pm");
        t.bind("fa4_emp", "employee");
        t.jdbc.update("delete from sys_user_role where user_id = ?", t.supUserId);
    }

    private void face4Seed(BootstrapGoldenFaceTest t) {
        t.alignRoles();
        face4SeedUsers(t);
        face4SeedPrjFixtures(t);
        face4SeedSupplier983(t);
    }

}
