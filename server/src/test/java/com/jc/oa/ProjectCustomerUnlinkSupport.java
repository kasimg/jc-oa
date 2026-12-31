package com.jc.oa;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 换客户解除旧关联集成测试夹具 (ticket 06): 经公开 HTTP 造合同/成交询报价与原客户项目关联,
 * 并回读项目行、合同行、询报价行.
 */
abstract class ProjectCustomerUnlinkSupport extends ProjectCustomerLockSupport {

    protected String saveContract(String no, String name, long customerId, List<String> projectIds) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("no", no);
        body.put("name", name);
        body.put("customer", String.valueOf(customerId));
        body.put("kind", "单项合同");
        body.put("amount", "1000");
        body.put("taxRate", "6");
        body.put("from", "2026-06-01");
        body.put("to", "2026-12-31");
        body.put("signedOn", "2026-06-01");
        body.put("owner", "沈枭雄");
        body.put("note", "原始合同备注");
        body.put("terms", List.of());
        body.put("files", List.of());
        body.put("projectIds", projectIds);
        body.put("endedOn", "");
        body.put("endedWhy", "");
        String json = post("/api/contracts/save", body);
        assertThat(read(json, "$.code", String.class)).as(json).isEqualTo("OK");
        return read(json, "$.data.id", String.class);
    }

    protected String createInquiry(long customerId, String projectCode) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("customerId", String.valueOf(customerId));
        body.put("bizDate", "2026-12-01");
        body.put("stage", "标注");
        body.put("dataType", "语音转写");
        body.put("unit", "小时");
        body.put("queue", "Q-01");
        body.put("quotePrice", "12.5");
        body.put("quoteAmount", "1250.00");
        body.put("rawNote", "客户原话");
        body.put("source", "客户询价单");
        String created = post("/api/inquiry/save", body);
        assertThat(read(created, "$.code", String.class)).as(created).isEqualTo("OK");
        String id = String.valueOf(read(created, "$.data.id", Object.class));
        if (projectCode != null) {
            String linked = post("/api/inquiry/link", Map.of("id", id, "projectCode", projectCode));
            assertThat(read(linked, "$.code", String.class)).as(linked).isEqualTo("OK");
        }
        return id;
    }

    protected Map<String, Object> switchBody(String code, String name, String customer) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", code);
        body.put("name", name);
        body.put("customer", customer);
        body.put("started", "2026-09-01");
        return body;
    }

    protected String createBasicProject(String name) {
        String created = createFlat(name, List.of(row("语音转写", "条", null, 10, 100, 1, null,
                List.of(detail(stage, "语音转写", "条", 3, 0)))));
        assertThat(read(created, "$.code", String.class)).as(created).isEqualTo("OK");
        return read(created, "$.data.id", String.class);
    }

    protected void setContact(String code, String name, long contactId) {
        Map<String, Object> body = switchBody(code, name, pool);
        body.put("customerContacts", List.of(String.valueOf(contactId)));
        String json = post("/api/project/update", body);
        assertThat(read(json, "$.code", String.class)).as(json).isEqualTo("OK");
    }

    protected void ensureMaintainerRole(String roleKey, String username, String nickname, String password) {
        jdbc.update("delete from sys_user_role where role_id in (select id from sys_role where role_key = ?)",
                roleKey);
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id in "
                + "(select id from sys_role where role_key = ?)", roleKey);
        jdbc.update("delete from sys_role where role_key = ?", roleKey);
        jdbc.update("insert into sys_role (name, role_key, order_num, data_scope, status, is_preset) "
                + "values (?, ?, 996, 1, 0, false)", "换客户解关联维护" + roleKey, roleKey);
        jdbc.update("insert into sys_field_data (biz_object, biz_id, data) select 'sysadmin.role', r.id, "
                + "?::jsonb from sys_role r where r.role_key = ?",
                "{\"base\":\"employee\",\"points\":[\"page:project\",\"act:project.stages\","
                        + "\"act:project.tab.all\",\"act:contract.tab.all\"]}", roleKey);
        Long uid = ensureUser(username, nickname, password);
        jdbc.update("insert into sys_user_role (user_id, role_id) select ?, id from sys_role "
                + "where role_key = ? on conflict (user_id, role_id) do nothing", uid, roleKey);
    }

    protected int logCount(String code) {
        return jdbc.queryForObject("select count(*) from prj_change_log c join prj_project p on p.id = c.project_id "
                + "where p.code = ?", Integer.class, code);
    }

    @SuppressWarnings("unchecked")
    protected Map<String, Object> contractRowByNo(String no) {
        List<Map<String, Object>> rows = (List<Map<String, Object>>) read(get("/api/contracts"), "$.data.rows", List.class);
        return rows.stream().filter(r -> no.equals(r.get("no"))).findFirst().orElseThrow();
    }

    @SuppressWarnings("unchecked")
    protected Map<String, Object> inquiryRowById(String id) {
        List<Map<String, Object>> rows = (List<Map<String, Object>>) read(get("/api/inquiries?id=" + id),
                "$.data.rows", List.class);
        return rows.stream().filter(r -> id.equals(String.valueOf(r.get("id")))).findFirst().orElseThrow();
    }

    @SuppressWarnings("unchecked")
    protected List<Map<String, Object>> unlinksOf(Map<String, Object> projectRow) {
        return (List<Map<String, Object>>) projectRow.get("customerChangeUnlinks");
    }

    @SuppressWarnings("unchecked")
    protected List<Map<String, Object>> logsOf(Map<String, Object> projectRow) {
        return (List<Map<String, Object>>) projectRow.get("logs");
    }
}
