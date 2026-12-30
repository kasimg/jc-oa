package com.jc.oa;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 所属客户锁定后的日常维护与越权/删除审批边界 (ticket 02 验收):
 * 锁定后仍可按权限改名称/对接人/负责人/商务/助理/日期/准确率/标签; 缺客户目录保留原值与人员;
 * 客户不变不触发换客户专属拦截/清人/解关联; 删除审批中/越权/超范围均拒绝.
 */
@Tag("data-safety")
class ProjectCustomerLockMaintenanceTest extends ProjectCustomerLockSupport {

    private String createLockedProject(String name, long[] contactIds) {
        String created = createFlat(name, List.of(row("语音转写", "条", null, 10, 100, 1, null,
                List.of(detail(stage, "语音转写", "条", 3, 0)))));
        assertThat(read(created, "$.code", String.class)).as(created).isEqualTo("OK");
        String code = read(created, "$.data.id", String.class);
        Map<String, Object> contacts = updateBase(code, name, pool);
        contacts.put("customerContacts", List.of(String.valueOf(contactIds[0])));
        assertThat(read(post("/api/project/update", contacts), "$.code", String.class)).isEqualTo("OK");
        assertThat(read(post("/api/project/daily-add", Map.of("id", code, "date", "2026-01-01",
                "quality", 98, "items", List.of())), "$.code", String.class)).isEqualTo("OK");
        return code;
    }

    @Test
    @DisplayName("锁定后仍可维护基础信息/人员/对接人; 客户缺键或空串保留原客户与人员/对接人")
    void lockedProjectAllowsDailyMaintenanceAndKeepsDataWhenCustomerMissing() {
        long poolId = Long.parseLong(pool);
        long contactA = insertContact(poolId, "锁定对接人甲" + sfx);
        long contactB = insertContact(poolId, "锁定对接人乙" + sfx);
        String name = "锁定维护项目" + sfx;
        String code = createLockedProject(name, new long[]{contactA});
        long pid = pidOf(code);
        String cpId = String.valueOf(jdbc.queryForObject("select id from prj_customer_pricing "
                + "where project_id = ? and deleted = false order by id limit 1", Long.class, pid));
        String detailId = String.valueOf(jdbc.queryForObject("select id from prj_pricing "
                + "where project_id = ? and supplier_id is null and deleted = false order by id limit 1",
                Long.class, pid));
        assertThat(locked(code)).isTrue();
        assertMaintenanceAllowed(code, cpId, detailId, contactB);
        assertMissingCatalogKeeps(code, name);
        assertBlockedChangeKeeps(code, "缺目录仍可改" + sfx);
    }

    private void assertMaintenanceAllowed(String code, String cpId, String detailId, long contactB) {
        Map<String, Object> body = updateFlat(code, "锁定维护改名" + sfx, pool, List.of(
                rowWithId(cpId, "语音转写", "条", null, 10, 100, 1, null,
                        List.of(detailWithId(detailId, stage, "语音转写", "条", 3, 0)))));
        body.put("customerContacts", List.of(String.valueOf(contactB)));
        body.put("pms", List.of("沈枭雄", "赵一凡"));
        body.put("bizOwners", List.of("周颖"));
        body.put("assistants", List.of());
        body.put("deadline", "2026-12-31");
        body.put("accuracy", 95);
        body.put("tags", List.of("加急"));
        String saved = post("/api/project/update", body);
        assertThat(read(saved, "$.code", String.class)).as(saved).isEqualTo("OK");
        Map<String, Object> row = rowOf(code);
        assertThat(row).containsEntry("name", "锁定维护改名" + sfx)
                .containsEntry("deadline", "2026-12-31")
                .containsEntry("accuracy", 95)
                .containsEntry("pms", List.of("沈枭雄", "赵一凡"))
                .containsEntry("bizOwners", List.of("周颖"))
                .containsEntry("customer", pool);
        assertThat(String.valueOf(row.get("tags"))).contains("加急");
        assertThat((List<?>) row.get("customerContacts")).hasSize(1);
    }

    private void assertMissingCatalogKeeps(String code, String name) {
        Map<String, Object> missing = new LinkedHashMap<>();
        missing.put("id", code);
        missing.put("name", "缺目录仍可改" + sfx);
        missing.put("customer", "");
        missing.put("started", "2026-10-01");
        String kept = post("/api/project/update", missing);
        assertThat(read(kept, "$.code", String.class)).as(kept).isEqualTo("OK");
        Map<String, Object> after = rowOf(code);
        assertThat(after).containsEntry("name", "缺目录仍可改" + sfx)
                .containsEntry("customer", pool)
                .containsEntry("customerName", "项目域夹具客户")
                .containsEntry("pms", List.of("沈枭雄", "赵一凡"))
                .containsEntry("bizOwners", List.of("周颖"));
        assertThat((List<?>) after.get("customerContacts")).hasSize(1);
    }

    private void assertBlockedChangeKeeps(String code, String name) {
        int logsBefore = logCount(code);
        String blocked = post("/api/project/update", updateBase(code, "越权换客户" + sfx, altCustomer));
        assertThat(read(blocked, "$.code", String.class)).isEqualTo("PRJ-0079");
        assertThat(logCount(code)).isEqualTo(logsBefore);
        Map<String, Object> row = rowOf(code);
        assertThat(row).containsEntry("customer", pool).containsEntry("name", name);
        assertThat((List<?>) row.get("daily")).as("原项目日报仍保留供原客户后续结算").isNotEmpty();
    }

    @Test
    @DisplayName("删除审批期间仍禁止维护项目")
    void deletePendingStillBlocksMaintenance() {
        ensureDeleteApprovalSeed();
        String name = "删除在途项目" + sfx;
        String created = createFlat(name, List.of(row("语音转写", "条", null, 10, 100, 1, null,
                List.of(detail(stage, "语音转写", "条", 3, 0)))));
        String code = read(created, "$.data.id", String.class);
        assertThat(read(post("/api/project/terminate", Map.of("id", code, "reason", "到期终止")),
                "$.code", String.class)).isEqualTo("OK");
        assertThat(read(post("/api/project/delete-apply", Map.of("id", code, "reason", "测试删除在途")),
                "$.code", String.class)).isEqualTo("OK");
        assertThat(rowOf(code)).containsEntry("deletePending", true);
        String blocked = post("/api/project/update", updateBase(code, "删除在途改名" + sfx, pool));
        assertThat(read(blocked, "$.code", String.class)).isEqualTo("PRJ-0070");
        assertThat(rowOf(code)).containsEntry("name", name);
    }

    @Test
    @DisplayName("未授权与超出项目数据范围的维护请求均被拒绝且不落库")
    void unauthorizedAndOutOfScopeRejected() {
        String name = "权限边界项目" + sfx;
        String created = createFlat(name, List.of(row("语音转写", "条", null, 10, 100, 1, null,
                List.of(detail(stage, "语音转写", "条", 3, 0)))));
        String code = read(created, "$.data.id", String.class);

        ensureUser("pcl_noperm", "锁定无点用户", "PclNoPerm123");
        String noPerm = loginSession("pcl_noperm", "PclNoPerm123");
        ResponseEntity<String> denied = rest.exchange("/api/project/update", HttpMethod.POST,
                new HttpEntity<>(updateBase(code, "无点改名" + sfx, altCustomer), cookieHeader(noPerm)),
                String.class);
        assertThat(denied.getStatusCode().value()).isEqualTo(403);

        seedMineRole();
        ensureUser("pcl_out", "锁定范围外用户", "PclOut123");
        bindUserRole("pcl_out", "pcl_mine");
        String out = loginSession("pcl_out", "PclOut123");
        String outResp = postAs(out, "/api/project/update", updateBase(code, "范围外改名" + sfx, altCustomer));
        assertThat(read(outResp, "$.code", String.class)).as(outResp).isEqualTo("PRJ-0001");
        assertThat(rowOf(code)).containsEntry("name", name).containsEntry("customer", pool);
    }

    /** 主数据删除审批种子 (与 MasterDataDeleteTest 同值; 测试库可能被其它类清掉 2130 种子) */
    private void ensureDeleteApprovalSeed() {
        jdbc.execute("update sys_role set role_key = 'bdirector' where role_key = 'business-director'");
        Long bdirId = ensureUser("pcl_bdir", "删除审批商务总监", "PclBdir123");
        jdbc.update("insert into sys_user_role (user_id, role_id) select ?, id from sys_role "
                + "where role_key = 'bdirector' on conflict (user_id, role_id) do nothing", bdirId);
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

    private void seedMineRole() {
        jdbc.update("delete from sys_user_role where role_id in (select id from sys_role where role_key = 'pcl_mine')");
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id in "
                + "(select id from sys_role where role_key = 'pcl_mine')");
        jdbc.update("delete from sys_role where role_key = 'pcl_mine'");
        jdbc.update("insert into sys_role (name, role_key, order_num, data_scope, status, is_preset) "
                + "values ('锁定范围对照', 'pcl_mine', 997, 5, 0, false)");
        jdbc.update("insert into sys_field_data (biz_object, biz_id, data) select 'sysadmin.role', r.id, "
                + "?::jsonb from sys_role r where r.role_key = 'pcl_mine'",
                "{\"base\":\"pm\",\"points\":[\"page:project\",\"act:project.stages\"]}");
    }

    private void bindUserRole(String username, String roleKey) {
        jdbc.update("insert into sys_user_role (user_id, role_id) select u.id, r.id from sys_user u, sys_role r "
                + "where u.username = ? and r.role_key = ? and not exists (select 1 from sys_user_role sr "
                + "where sr.user_id = u.id and sr.role_id = r.id)", username, roleKey);
    }

    private int logCount(String code) {
        return jdbc.queryForObject("select count(*) from prj_change_log c join prj_project p on p.id = c.project_id "
                + "where p.code = ?", Integer.class, code);
    }
}
