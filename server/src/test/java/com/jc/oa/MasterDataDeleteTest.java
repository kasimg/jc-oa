package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.OaTime;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 主数据删除审批闭环集成测试 (V327, 客户域代表): 申请 → 审批在途锁/deletePending →
 * 商务总监角色节点审批通过 → 逻辑删+子表随删+删除留痕; 驳回解锁; 前置状态/原因/引用闸失败。
 * 项目/供应商复用同一审批表单 2130 与角色来源机制 (单测见 ApprovalNodeParser/Chain 侧)。
 */
@Tag("data-safety")
class MasterDataDeleteTest extends CustomerTestSupport {

    private static final String BDIR_USER = "md_bdir";
    private static final String BDIR_PW = "MdDelete123";

    @BeforeEach
    void prepareBusinessDirector() {
        ensureSeed2130();
        // 跳过他域显式 9100..9299 桩段 (含可能残留的孤儿业务引用), 确保新建供应商 id 独占干净
        jdbc.execute("select setval(pg_get_serial_sequence('sup_supplier','id'), "
                + "greatest((select coalesce(max(id), 0) from sup_supplier), 98000))");
        jdbc.execute("update sys_role set role_key = 'bdirector' where role_key = 'business-director'");
        Long uid = ensureUser(BDIR_USER, "主数据删除商务总监", BDIR_PW);
        jdbc.update("""
                insert into sys_user_role (user_id, role_id)
                select ?, id from sys_role where role_key = 'bdirector'
                on conflict (user_id, role_id) do nothing
                """, uid);
    }

    /** 并发全套里别的审批测试会 `delete from hros_approval_custom_type where form_type >= 2000`
     *  把 V327 种子行 2130 一并清掉 (full 4 fork 共享临时库) → 发起撞 APR-1002。本类自愈补种
     *  (与 V327 同值: 表单 2130 控键 ext + 默认流程单节点角色审批人 bdirector)。 */
    private void ensureSeed2130() {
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

    private String createCustomer(String code, String status) {
        String json = post("/api/customer/save", Map.of(
                "name", "删除测试-" + code,
                "code", code,
                "short", code,
                "industry", List.of("信息技术"),
                "bizOwners", List.of("管理员"),
                "status", status,
                "note", "",
                "invoices", List.of(),
                "contacts", List.of()));
        assertThat(codeOf(json)).isEqualTo("OK");
        return JsonPath.read(json, "$.data.id");
    }

    private String applyDelete(String customerId, String reason) {
        return post("/api/customer/delete-apply", Map.of("id", customerId, "reason", reason));
    }

    private String postAs(String session, String path, Object body) {
        ResponseEntity<String> resp = rest.exchange(path, org.springframework.http.HttpMethod.POST,
                new org.springframework.http.HttpEntity(body, cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    private static String codeOf(String json) {
        return JsonPath.read(json, "$.code");
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> rowsOf(String code) {
        List<Map<String, Object>> all = (List<Map<String, Object>>) rows("customers");
        return all.stream().filter(r -> code.equals(r.get("code"))).toList();
    }

    @Test
    void applyApproveDeletesMasterSubTablesAndLocksWhilePending() {
        String id = createCustomer("MD-C1", "启用");
        assertThat(codeOf(post("/api/customer/status", Map.of("id", id, "status", "停用")))).isEqualTo("OK");
        String applied = applyDelete(id, "重复客户");
        assertThat(codeOf(applied)).isEqualTo("OK");
        String formId = JsonPath.read(applied, "$.data.formId");
        // 在途审批单: form_type=2130 status=1, ext 快照含对象类型/主键
        assertThat(jdbc.queryForObject(
                "select form_type from hros_approval_form where id = " + formId + " and status = 1",
                Integer.class)).isEqualTo(2130);
        // 列表行回显 deletePending=true; 写操作被锁 (CUS-0014)
        List<Map<String, Object>> rows = rowsOf("MD-C1");
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0)).containsEntry("deletePending", true);
        String locked = post("/api/customer/status", Map.of("id", id, "status", "启用"));
        assertThat(codeOf(locked)).isEqualTo("CUS-0014");
        // 商务总监角色节点审批通过 → 逻辑删 + 子表随删 + 删除留痕
        String bdir = loginSession(BDIR_USER, BDIR_PW);
        String approved = postAs(bdir, "/api/approval/form/approve", Map.of("id", formId, "comment", "同意"));
        assertThat(codeOf(approved)).isEqualTo("OK");
        assertThat(jdbc.queryForObject(
                "select status from hros_approval_form where id = " + formId, Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject(
                "select deleted from cus_customer where id = " + id, Boolean.class)).isTrue();
        assertThat(jdbc.queryForObject(
                "select count(*) from cus_customer_log where customer_id = " + id
                        + " and field_key = 'delete' and new_value = '重复客户'", Integer.class)).isEqualTo(1);
        assertThat(rowsOf("MD-C1")).isEmpty();
    }

    @Test
    void rejectReleasesLockAndKeepsMaster() {
        String id = createCustomer("MD-C2", "启用");
        assertThat(codeOf(post("/api/customer/status", Map.of("id", id, "status", "停用")))).isEqualTo("OK");
        String applied = applyDelete(id, "误申请");
        assertThat(codeOf(applied)).isEqualTo("OK");
        String formId = JsonPath.read(applied, "$.data.formId");
        String bdir = loginSession(BDIR_USER, BDIR_PW);
        String rejected = postAs(bdir, "/api/approval/form/reject",
                Map.of("id", formId, "comment", "不同意删除"));
        assertThat(codeOf(rejected)).isEqualTo("OK");
        assertThat(jdbc.queryForObject(
                "select status from hros_approval_form where id = " + formId, Integer.class)).isEqualTo(3);
        assertThat(jdbc.queryForObject(
                "select deleted from cus_customer where id = " + id, Boolean.class)).isFalse();
        assertThat(rowsOf("MD-C2").get(0)).containsEntry("deletePending", false);
        assertThat(codeOf(post("/api/customer/status", Map.of("id", id, "status", "启用")))).isEqualTo("OK");
    }

    @Test
    void projectApplyApproveDeletesProjectAndLogs() {
        String custId = insertCustomer("MD-PC", "删除测试-项目客户");
        jdbc.update("update cus_customer set status = 1 where id = ?", Long.valueOf(custId));
        jdbc.update("""
                insert into prj_project (code, name, start_on, status, customer_id, pm, pms,
                                         biz_owner, biz_owners)
                values (?, ?, current_date, 6, ?, '管理员', '["管理员"]'::jsonb, '管理员', '["管理员"]'::jsonb)
                """, "MD-P1", "删除测试项目", Long.valueOf(custId));
        String applied = post("/api/project/delete-apply", Map.of("id", "MD-P1", "reason", "项目删除测试"));
        assertThat(codeOf(applied)).isEqualTo("OK");
        String formId = JsonPath.read(applied, "$.data.formId");
        String bdir = loginSession(BDIR_USER, BDIR_PW);
        assertThat(codeOf(postAs(bdir, "/api/approval/form/approve", Map.of("id", formId, "comment", "同意"))))
                .isEqualTo("OK");
        assertThat(jdbc.queryForObject(
                "select deleted from prj_project where code = 'MD-P1'", Boolean.class)).isTrue();
        assertThat(jdbc.queryForObject(
                "select count(*) from prj_change_log where project_id = "
                        + "(select id from prj_project where code = 'MD-P1') and action = '删除项目' "
                        + "and detail = '项目删除测试'", Integer.class)).isEqualTo(1);
    }

    @AfterEach
    void resetClock() {
        OaTime.pinForTest(null);
    }

    @Test
    void projectDeleteFreesNameAndSkipsDeletedNumbers() {
        OaTime.pinForTest(LocalDateTime.of(2032, 3, 1, 10, 0));
        String custId = insertCustomer("MD-PNC", "删除重名项目客户");
        assertThat(createProject("删除序列一", custId)).isEqualTo("project-20320301-1");
        assertThat(createProject("删除可重用", custId)).isEqualTo("project-20320301-2");
        assertThat(createProject("删除序列三", custId)).isEqualTo("project-20320301-3");
        String formId = applyProjectDelete("project-20320301-2", "项目删除测试");
        String pendingDup = post("/api/project/create", projectBody("删除可重用", custId));
        assertThat(codeOf(pendingDup)).isEqualTo("PRJ-0022");
        assertThat(read(pendingDup, "$.message", String.class)).contains("同名");
        String bdir = loginSession(BDIR_USER, BDIR_PW);
        assertThat(codeOf(postAs(bdir, "/api/approval/form/approve", Map.of("id", formId, "comment", "同意"))))
                .isEqualTo("OK");
        assertThat(jdbc.queryForObject("select deleted from prj_project where code = 'project-20320301-2'",
                Boolean.class)).isTrue();
        assertThat(jdbc.queryForObject("select count(*) from prj_change_log where action = '删除项目' "
                + "and detail = '项目删除测试' and project_id = "
                + "(select id from prj_project where code = 'project-20320301-2')", Integer.class)).isEqualTo(1);
        String recreated = post("/api/project/create", projectBody("删除可重用", custId));
        assertThat(codeOf(recreated)).isEqualTo("OK");
        assertThat(read(recreated, "$.data.id", String.class)).isEqualTo("project-20320301-4");
        String reread = get("/api/project/project-20320301-4");
        assertThat(read(reread, "$.data.rows[0].name", String.class)).isEqualTo("删除可重用");
        assertThat(read(reread, "$.data.rows[0].customer", String.class)).isEqualTo(custId);
        String formId2 = applyProjectDelete("project-20320301-4", "删除最大号");
        assertThat(codeOf(postAs(bdir, "/api/approval/form/approve", Map.of("id", formId2, "comment", "同意"))))
                .isEqualTo("OK");
        String fifth = post("/api/project/create", projectBody("删除后新名称", custId));
        assertThat(codeOf(fifth)).isEqualTo("OK");
        assertThat(read(fifth, "$.data.id", String.class)).isEqualTo("project-20320301-5");
        String updated = post("/api/project/update", Map.of("id", "project-20320301-5",
                "name", "删除后新名称", "customer", custId, "pms", List.of("沈枭雄"),
                "bizOwners", List.of("管理员"), "started", "2026-10-15", "accuracy", 88, "insiders", 3));
        assertThat(codeOf(updated)).isEqualTo("OK");
        assertThat(read(updated, "$.data.id", String.class)).isEqualTo("project-20320301-5");
        assertThat(jdbc.queryForObject("select count(*) from prj_project where code = 'project-20320301-5' "
                + "and deleted = false and start_on = '2026-10-15'", Integer.class)).isEqualTo(1);
    }

    private Map<String, Object> projectBody(String name, String customer) {
        return Map.of("name", name, "customer", customer,
                "pms", List.of("沈枭雄"), "bizOwners", List.of("管理员"), "started", "2026-09-01");
    }

    private String createProject(String name, String customer) {
        String json = post("/api/project/create", projectBody(name, customer));
        assertThat(codeOf(json)).isEqualTo("OK");
        return JsonPath.read(json, "$.data.id");
    }

    private String applyProjectDelete(String code, String reason) {
        assertThat(codeOf(post("/api/project/terminate", Map.of("id", code, "reason", reason)))).isEqualTo("OK");
        String applied = post("/api/project/delete-apply", Map.of("id", code, "reason", reason));
        assertThat(codeOf(applied)).isEqualTo("OK");
        return JsonPath.read(applied, "$.data.formId");
    }

    @Test
    void supplierApplyApproveDeletesSupplierDisablesAccountAndLogs() {
        jdbc.update("""
                insert into sup_supplier (name, team_type, category, register_address,
                    registered_capital, founded_on, revenue_share_pct, vat_rate,
                    special_invoice, coop_agreement, person_id_type, person_id_no, person_id_expiry, status)
                values ('删除测试供应商', 2, '标注', '注册地址', 100, current_date, 0,
                    6, false, false, '身份证', 'MD-SUP-ID-001', current_date, 1)
                """);
        Long supId = jdbc.queryForObject(
                "select id from sup_supplier where name = '删除测试供应商'", Long.class);
        Long acctUid = ensureUser("md_sup_acct", "删除测试门户", BDIR_PW);
        jdbc.update("insert into sup_contact (supplier_id, name, phone, user_id) values (?, ?, ?, ?)",
                supId, "联系人甲", "13900000000", acctUid);
        String code = String.format("S-%04d", supId);
        String applied = post("/api/supplier/delete-apply", Map.of("id", code, "reason", "供应商删除测试"));
        assertThat(codeOf(applied)).isEqualTo("OK");
        String formId = JsonPath.read(applied, "$.data.formId");
        String bdir = loginSession(BDIR_USER, BDIR_PW);
        assertThat(codeOf(postAs(bdir, "/api/approval/form/approve", Map.of("id", formId, "comment", "同意"))))
                .isEqualTo("OK");
        assertThat(jdbc.queryForObject(
                "select deleted from sup_supplier where id = " + supId, Boolean.class)).isTrue();
        assertThat(jdbc.queryForObject(
                "select count(*) from sup_contact where supplier_id = " + supId + " and deleted = false",
                Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "select status from sys_user where id = ?", Integer.class, acctUid)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select count(*) from sup_change_log where supplier_id = " + supId
                        + " and field_key = '删除' and new_value = '供应商删除测试'", Integer.class)).isEqualTo(1);
    }

    @Test
    void preStatusReasonAndReferenceGatesRejectApply() {
        String active = createCustomer("MD-C3", "启用");
        assertThat(codeOf(applyDelete(active, "未停用"))).isEqualTo("CUS-0015");
        String stopped = createCustomer("MD-C4", "启用");
        assertThat(codeOf(post("/api/customer/status", Map.of("id", stopped, "status", "停用")))).isEqualTo("OK");
        assertThat(codeOf(applyDelete(stopped, "  "))).isEqualTo("CUS-0017");
        jdbc.update("insert into fin_receivable (code, customer_id, customer_name, amount, status) "
                + "values (?, ?, ?, ?, 0)", "AR-MD-C4", Long.valueOf(stopped), "删除测试-MD-C4", new BigDecimal("100.00"));
        assertThat(codeOf(applyDelete(stopped, "有未回款"))).isEqualTo("CUS-0016");
    }
}