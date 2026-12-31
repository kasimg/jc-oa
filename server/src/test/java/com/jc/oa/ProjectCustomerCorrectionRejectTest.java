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
 * 换客户拒判与回滚 (ticket 05): 目标重名、人员校验失败、保存时权限变化、旧页面锁定事实新增,
 * 失败时主档/人员/日志完整不变且无成功留痕.
 */
@Tag("data-safety")
class ProjectCustomerCorrectionRejectTest extends ProjectCustomerLockSupport {

    private String createBasic(String name) {
        String created = createFlat(name, List.of(row("语音转写", "条", null, 10, 100, 1, null,
                List.of(detail(stage, "语音转写", "条", 3, 0)))));
        assertThat(read(created, "$.code", String.class)).as(created).isEqualTo("OK");
        return read(created, "$.data.id", String.class);
    }

    private Map<String, Object> switchBody(String code, String name, String customer) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", code);
        body.put("name", name);
        body.put("customer", customer);
        body.put("started", "2026-09-01");
        return body;
    }

    private void initContact(String code, String name, long contact) {
        Map<String, Object> init = switchBody(code, name, pool);
        init.put("customerContacts", List.of(String.valueOf(contact)));
        assertThat(read(post("/api/project/update", init), "$.code", String.class)).isEqualTo("OK");
    }

    private int logCount(String code) {
        return jdbc.queryForObject("select count(*) from prj_change_log c join prj_project p on p.id = c.project_id "
                + "where p.code = ?", Integer.class, code);
    }

    @SuppressWarnings("unchecked")
    private void assertUnchanged(String code, String name, String contactName) {
        Map<String, Object> row = rowOf(code);
        assertThat(row).containsEntry("name", name).containsEntry("customer", pool)
                .containsEntry("bizOwners", List.of("林川")).containsEntry("pms", List.of("沈枭雄"));
        List<Map<String, Object>> contacts = (List<Map<String, Object>>) row.get("customerContacts");
        assertThat(contacts).hasSize(1);
        assertThat(contacts.get(0).get("name")).isEqualTo(contactName);
    }

    @Test
    @DisplayName("目标客户已有同名在册项目: 名称未改也按新客户查重拒绝, 原数据与日志不变")
    void switchIntoCustomerWithSameNameRejectedWithoutChange() {
        long targetId = upsertCustomer("PCCR-NAME-" + sfx, "重名目标客户", "林川,周颖");
        String name = "跨客户同名项目" + sfx;
        String first = createBasic(name);
        long poolId = Long.parseLong(pool);
        long oldContact = insertContact(poolId, "重名保留对接" + sfx);
        initContact(first, name, oldContact);
        String createdOther = post("/api/project/create", Map.of("name", name, "customer", String.valueOf(targetId),
                "pms", List.of("沈枭雄"), "bizOwners", List.of("林川"), "started", "2026-09-01"));
        assertThat(read(createdOther, "$.code", String.class)).as(createdOther).isEqualTo("OK");

        int logsBefore = logCount(first);
        Map<String, Object> move = switchBody(first, name, String.valueOf(targetId));
        move.put("bizOwners", List.of("林川"));
        String rejected = post("/api/project/update", move);
        assertThat(read(rejected, "$.code", String.class)).as(rejected).isEqualTo("PRJ-0022");
        assertThat(read(rejected, "$.message", String.class)).contains("同名");
        assertThat(logCount(first)).isEqualTo(logsBefore);
        assertUnchanged(first, name, "重名保留对接" + sfx);
    }

    @Test
    @DisplayName("人员校验失败: 无交集/无合规人选/遗漏字段/旧客户专属人员/旧对接人均拒且无半写")
    void personnelValidationFailuresLeaveProjectIntact() {
        String disjoint = String.valueOf(upsertCustomer("PCCR-DJ-" + sfx, "无交集目标客户", "钱七"));
        long noPoolId = upsertCustomer("PCCR-NOPOOL-" + sfx, "无商务目标客户", "林川");
        jdbc.update("update cus_customer set biz_owners = ',' where id = ?", noPoolId);
        String noPool = String.valueOf(noPoolId);
        long poolId = Long.parseLong(pool);
        long oldContact = insertContact(poolId, "校验保留对接" + sfx);
        String name = "人员校验失败项目" + sfx;
        String code = createBasic(name);
        initContact(code, name, oldContact);
        int logsBefore = logCount(code);

        Map<String, Object> omit = switchBody(code, name, disjoint);
        assertThat(read(post("/api/project/update", omit), "$.code", String.class)).isEqualTo("PRJ-0017");

        Map<String, Object> stale = switchBody(code, name, disjoint);
        stale.put("bizOwners", List.of("林川"));
        assertThat(read(post("/api/project/update", stale), "$.code", String.class)).isEqualTo("PRJ-0019");

        Map<String, Object> emptyOmit = switchBody(code, name, noPool);
        assertThat(read(post("/api/project/update", emptyOmit), "$.code", String.class)).isEqualTo("PRJ-0018");

        Map<String, Object> emptyPick = switchBody(code, name, noPool);
        emptyPick.put("bizOwners", List.of("钱七"));
        assertThat(read(post("/api/project/update", emptyPick), "$.code", String.class)).isEqualTo("PRJ-0018");

        Map<String, Object> emptyList = switchBody(code, name, altCustomer);
        emptyList.put("bizOwners", List.of());
        assertThat(read(post("/api/project/update", emptyList), "$.code", String.class)).isEqualTo("PRJ-0017");

        Map<String, Object> oldContactMove = switchBody(code, name, altCustomer);
        oldContactMove.put("bizOwners", List.of("林川"));
        oldContactMove.put("customerContacts", List.of(String.valueOf(oldContact)));
        assertThat(read(post("/api/project/update", oldContactMove), "$.code", String.class))
                .isEqualTo("PRJ-0039");

        assertThat(logCount(code)).as("全部被拒请求不产生成功日志").isEqualTo(logsBefore);
        assertUnchanged(code, name, "校验保留对接" + sfx);
    }

    @Test
    @DisplayName("保存时权限被回收: 旧页面直接提交 403, 项目与日志不变")
    void permissionRevokedBeforeSaveRejected() {
        long targetId = upsertCustomer("PCCR-PERM-" + sfx, "权限目标客户", "林川,周颖");
        String name = "权限变化项目" + sfx;
        String code = createBasic(name);
        long poolId = Long.parseLong(pool);
        long oldContact = insertContact(poolId, "权限保留对接" + sfx);
        initContact(code, name, oldContact);
        String roleKey = "pcc_perm_" + sfx;
        String session = loginProjectMaintainer(roleKey);
        int logsBefore = logCount(code);

        ResponseEntity<String> allowed = rest.exchange("/api/project/update", HttpMethod.POST,
                new HttpEntity<>(switchBody(code, name, pool), cookieHeader(session)), String.class);
        assertThat(allowed.getStatusCode().value()).isEqualTo(200);
        assertThat(read(allowed.getBody(), "$.code", String.class)).isEqualTo("OK");
        logsBefore = logCount(code);

        revokeMaintainPoint(roleKey);
        ResponseEntity<String> denied = rest.exchange("/api/project/update", HttpMethod.POST,
                new HttpEntity<>(switchBody(code, name, String.valueOf(targetId)), cookieHeader(session)),
                String.class);
        assertThat(denied.getStatusCode().value()).isEqualTo(403);
        assertThat(logCount(code)).isEqualTo(logsBefore);
        assertUnchanged(code, name, "权限保留对接" + sfx);
    }

    @Test
    @DisplayName("旧页面打开后另一会话新增锁定事实: 提交换客户被拒且无半写、无日志")
    void lockFactAddedAfterPageLoadRejected() {
        long targetId = upsertCustomer("PCCR-STALE-" + sfx, "旧页目标客户", "林川,周颖");
        long poolId = Long.parseLong(pool);
        long oldContact = insertContact(poolId, "旧页保留对接" + sfx);
        String name = "旧页锁定项目" + sfx;
        String code = createBasic(name);
        initContact(code, name, oldContact);
        Map<String, Object> staleBody = switchBody(code, name, String.valueOf(targetId));
        staleBody.put("bizOwners", List.of("林川"));

        String daily = post("/api/project/daily-add", Map.of("id", code, "date", "2026-01-01",
                "quality", 98, "items", List.of()));
        assertThat(read(daily, "$.code", String.class)).as(daily).isEqualTo("OK");
        int logsBefore = logCount(code);
        String rejected = post("/api/project/update", staleBody);
        assertThat(read(rejected, "$.code", String.class)).as(rejected).isEqualTo("PRJ-0079");
        assertThat(read(rejected, "$.message", String.class))
                .contains("已填报项目日报").contains("新建项目");
        assertThat(logCount(code)).isEqualTo(logsBefore);
        assertUnchanged(code, name, "旧页保留对接" + sfx);
    }


    @Test
    @DisplayName("目标客户越权/不存在: 直调换客户被拒 PRJ-0080; 无客户目录权限时客户未变仍可维护其他字段")
    void targetCustomerPermissionAndMissingCatalogBehavior() {
        String name = "缺目录权限项目" + sfx;
        String code = createBasic(name);
        long poolId = Long.parseLong(pool);
        long oldContact = insertContact(poolId, "缺目录保留对接" + sfx);
        initContact(code, name, oldContact);

        String rejected = post("/api/project/update", switchBody(code, name, "999999997"));
        assertThat(read(rejected, "$.code", String.class)).as(rejected).isEqualTo("PRJ-0080");
        assertUnchanged(code, name, "缺目录保留对接" + sfx);

        String session = loginNoCatalogMaintainer(code);

        Map<String, Object> same = switchBody(code, name + "改名", pool);
        String kept = postAs(session, "/api/project/update", same);
        assertThat(read(kept, "$.code", String.class)).as(kept).isEqualTo("OK");
        Map<String, Object> row = rowOf(code);
        assertThat(row).containsEntry("name", name + "改名").containsEntry("customer", pool)
                .containsEntry("pms", List.of("缺目录维护员")).containsEntry("bizOwners", List.of("林川"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> contacts = (List<Map<String, Object>>) row.get("customerContacts");
        assertThat(contacts).hasSize(1);
        assertThat(contacts.get(0).get("name")).isEqualTo("缺目录保留对接" + sfx);

        Map<String, Object> move = switchBody(code, name + "改名", altCustomer);
        String denied = postAs(session, "/api/project/update", move);
        assertThat(read(denied, "$.code", String.class)).as(denied).isEqualTo("PRJ-0080");
        Map<String, Object> after = rowOf(code);
        assertThat(after).containsEntry("customer", pool).containsEntry("name", name + "改名");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> keptContacts = (List<Map<String, Object>>) after.get("customerContacts");
        assertThat(keptContacts).hasSize(1);
    }

    private String loginNoCatalogMaintainer(String code) {
        String roleKey = "pcc_nocat_" + sfx;
        String username = "pcc_nocat_" + sfx;
        String password = "PccNoCat123";
        jdbc.update("delete from sys_user_role where role_id in (select id from sys_role where role_key = ?)", roleKey);
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id in "
                + "(select id from sys_role where role_key = ?)", roleKey);
        jdbc.update("delete from sys_role where role_key = ?", roleKey);
        jdbc.update("insert into sys_role (name, role_key, order_num, data_scope, status, is_preset) "
                + "values ('缺目录维护角色', ?, 994, 5, 0, false)", roleKey);
        jdbc.update("insert into sys_field_data (biz_object, biz_id, data) select 'sysadmin.role', r.id, "
                + "?::jsonb from sys_role r where r.role_key = ?",
                "{\"base\":\"employee\",\"points\":[\"page:project\",\"act:project.stages\",\"act:project.tab.pm\"]}",
                roleKey);
        Long uid = ensureUser(username, "缺目录维护员", password);
        jdbc.update("insert into sys_user_role (user_id, role_id) select ?, id from sys_role "
                + "where role_key = ? on conflict (user_id, role_id) do nothing", uid, roleKey);
        jdbc.update("update prj_project set pm = ?, pms = ?::jsonb where id = ?",
                "缺目录维护员", "[\"缺目录维护员\"]", pidOf(code));
        return loginSession(username, password);
    }

    private String loginProjectMaintainer(String roleKey) {
        jdbc.update("delete from sys_user_role where role_id in (select id from sys_role where role_key = ?)",
                roleKey);
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id in "
                + "(select id from sys_role where role_key = ?)", roleKey);
        jdbc.update("delete from sys_role where role_key = ?", roleKey);
        jdbc.update("insert into sys_role (name, role_key, order_num, data_scope, status, is_preset) "
                + "values ('换客户维护权限', ?, 996, 1, 0, false)", roleKey);
        jdbc.update("insert into sys_field_data (biz_object, biz_id, data) select 'sysadmin.role', r.id, "
                + "?::jsonb from sys_role r where r.role_key = ?",
                "{\"base\":\"business\",\"points\":[\"page:project\",\"act:project.stages\","
                        + "\"act:project.tab.all\",\"act:customer.tab.all\"]}", roleKey);
        Long uid = ensureUser("pcc_perm_user", "换客户维护员", "PccPerm123");
        jdbc.update("insert into sys_user_role (user_id, role_id) select ?, id from sys_role "
                + "where role_key = ? on conflict (user_id, role_id) do nothing", uid, roleKey);
        return loginSession("pcc_perm_user", "PccPerm123");
    }

    private void revokeMaintainPoint(String roleKey) {
        jdbc.update("update sys_field_data set data = '{\"base\":\"business\","
                + "\"points\":[\"page:project\"]}'::jsonb where biz_object = 'sysadmin.role' "
                + "and biz_id = (select id from sys_role where role_key = ?)", roleKey);
    }
}
