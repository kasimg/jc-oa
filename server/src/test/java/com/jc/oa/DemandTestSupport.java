package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * 需求管理流程测试共用夹具: 五账号 (提交人/受理人/无关人/路人/管理员) + 经办角色载体
 * + 造数与 HTTP 原语。
 *
 * <p>切片3 起 DemandFlowTest 受 FileLength 300 行硬闸, 拆为读侧 (DemandFlowTest) /
 * 写侧 (DemandWriteFlowTest) / 边界与规则 (DemandEdgeFlowTest) 三类, 夹具收本类。
 * 经办账号挂 demand.use+demand.handle 载体点; 路人无点 (403 栅栏); admin 走管理点旁路。</p>
 */
abstract class DemandTestSupport extends OaIntegrationTest {

    protected static final String PASSWORD = "DemandFlow123";
    protected static final String SUB_USER = "demand_sub";
    protected static final String HAND_USER = "demand_handler";
    protected static final String OUT_USER = "demand_out";
    protected static final String NONE_USER = "demand_none";
    protected static final String MGR_USER = "demand_mgr";
    protected static final String OPS_ROLE = "demand_ops";

    protected static final String SUB_NAME = "需求提交人";
    protected static final String HAND_NAME = "需求受理人";
    protected static final String OUT_NAME = "需求无关人";

    protected static final String CREATE = "/api/demand/create";
    protected static final String EDIT = "/api/demand/edit";
    protected static final String CANCEL = "/api/demand/cancel";
    protected static final String ACCEPT = "/api/demand/accept";
    protected static final String REJECT = "/api/demand/reject";
    protected static final String FINISH = "/api/demand/finish";
    protected static final String RETURN = "/api/demand/return";
    protected static final String VERIFY = "/api/demand/verify";
    protected static final String COMMENT = "/api/demand/comment";
    protected static final String REASSIGN = "/api/demand/reassign";
    protected static final String FORCE_FINISH = "/api/demand/force-finish";
    protected static final String PROXY_CREATE = "/api/demand/proxy-create";

    protected String subCookie;
    protected String handlerCookie;
    protected String outCookie;
    protected String noneCookie;
    protected String mgrCookie;
    protected long subId;
    protected long handlerId;
    protected long outId;

    @BeforeEach
    void setUpDemandFixtures() {
        cleanTables("demand_comment", "demand_log", "demand_main");
        jdbc.update("delete from sys_message_status where message_id in "
                + "(select id from sys_message where msg_type like 'demand_%')");
        jdbc.update("delete from sys_message where msg_type like 'demand_%'");
        jdbc.update("update sys_msg_template set title_tpl = default_title, "
                + "content_tpl = default_content where msg_type like 'demand_%'");
        ensureRole(OPS_ROLE, "需求经办角色");
        seedRoleCarrier(OPS_ROLE, "employee", List.of("act:demand.use", "act:demand.handle"));
        subCookie = loginAs(SUB_USER, SUB_NAME, OPS_ROLE, false);
        handlerCookie = loginAs(HAND_USER, HAND_NAME, OPS_ROLE, false);
        outCookie = loginAs(OUT_USER, OUT_NAME, OPS_ROLE, false);
        noneCookie = loginAs(NONE_USER, "需求路人", null, false);
        mgrCookie = loginAs(MGR_USER, "需求管理员", null, true);
        subId = userIdOf(SUB_USER);
        handlerId = userIdOf(HAND_USER);
        outId = userIdOf(OUT_USER);
    }

    protected String loginAs(String username, String nickname, String roleKey, boolean admin) {
        ensureUser(username, nickname, PASSWORD);
        long userId = userIdOf(username);
        jdbc.update("delete from sys_user_role where user_id = ?", userId);
        if (roleKey != null) {
            Long roleId = jdbc.queryForObject(
                    "select id from sys_role where role_key = ?", Long.class, roleKey);
            jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?) "
                    + "on conflict (user_id, role_id) do nothing", userId, roleId);
        }
        if (admin) {
            grantAdminRole(username);
        }
        return loginSession(username, PASSWORD);
    }

    private void ensureRole(String roleKey, String name) {
        Integer count = jdbc.queryForObject(
                "select count(*) from sys_role where role_key = ?", Integer.class, roleKey);
        if (count == null || count == 0) {
            jdbc.update("insert into sys_role (name, role_key, order_num, data_scope, status, is_preset) "
                    + "values (?, ?, 999, 1, 0, false)", name, roleKey);
        }
    }

    /** 角色实例层载体 (base + 树点), 语义与 db/seed/auth.sql §4 同构 (WorkReportFlowTest 同款) */
    private void seedRoleCarrier(String roleKey, String base, List<String> acts) {
        Long roleId = jdbc.queryForObject("select id from sys_role where role_key = ?", Long.class, roleKey);
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id = ?", roleId);
        String points = acts.stream().map(a -> "\"" + a + "\"")
                .reduce((a, b) -> a + "," + b).orElse("");
        jdbc.update("""
                insert into sys_field_data (biz_object, biz_id, data)
                select 'sysadmin.role', id, ('{"base":"%s","points":[%s]}'::jsonb) from sys_role where role_key = ?
                """.formatted(base, points), roleKey);
    }

    protected long userIdOf(String username) {
        return jdbc.queryForObject("select id from sys_user where username = ?", Long.class, username);
    }

    /** 直插一行需求 (读侧造数; finishedAgo = SQL interval 串, null = 空) */
    protected long insertDemand(String code, String title, String description, String category,
            long submitterId, String submitterName, long handlerId, String handlerName, int status,
            String finishedAgo) {
        String finished = finishedAgo == null ? "null"
                : String.format("now() - interval '%s'", finishedAgo);
        return jdbc.queryForObject("""
                insert into demand_main (code, title, description, category, priority,
                    submitter_user_id, submitter_name, handler_user_id, handler_name,
                    status, submitted_at, finished_at, workload, proxy, attachments)
                values (?, ?, ?, ?, 2, ?, ?, ?, ?, ?, now(), %s, 2, false, '[]')
                returning id
                """.formatted(finished), Long.class,
                code, title, description == null ? "" : description, category,
                submitterId, submitterName, handlerId, handlerName, status);
    }

    protected Map<String, Object> baseBody(String title) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", title);
        body.put("description", "描述正文");
        body.put("category", "默认");
        body.put("priority", 2);
        body.put("dueDate", "2026-12-31");
        body.put("attachments", List.of());
        return body;
    }

    protected Map<String, Object> createBody(String title, long handler) {
        Map<String, Object> body = baseBody(title);
        body.put("handlerId", String.valueOf(handler));
        return body;
    }

    /** 以键缺省造提交体 (缺分类/受理人用例) */
    protected Map<String, Object> createBodyWithout(String key) {
        Map<String, Object> body = createBody("缺参需求", handlerId);
        body.remove(key);
        return body;
    }

    protected Map<String, Object> editBody(long id, String title) {
        Map<String, Object> body = baseBody(title);
        body.put("id", String.valueOf(id));
        return body;
    }

    protected String create(String session, String title, long handler) {
        return postAs(session, CREATE, createBody(title, handler));
    }

    /** 通用规则用例: 调用 → 期望 1002 且状态/流水零变化 (keyValues 造请求体) */
    protected void assertIllegal(long id, int status, int logs, String session, String path,
            Object... keyValues) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", String.valueOf(id));
        for (int i = 0; i + 1 < keyValues.length; i += 2) {
            body.put(String.valueOf(keyValues[i]), keyValues[i + 1]);
        }
        assertThat(code(postAs(session, path, body))).as("path " + path).isEqualTo("DEMAND-1002");
        assertUnchanged(id, status, logs);
    }

    protected void assertUnchanged(long id, int status, int logs) {
        assertThat(statusOf(id)).isEqualTo(status);
        assertThat(logCount(id)).isEqualTo(logs);
    }

    protected String demandList(String session, String tab, Integer status, String category,
            String keyword, long page, long size) {
        UriComponentsBuilder b = UriComponentsBuilder.fromPath("/api/demand")
                .queryParam("page", page).queryParam("size", size);
        if (tab != null) {
            b.queryParam("tab", tab);
        }
        if (status != null) {
            b.queryParam("status", status);
        }
        if (category != null) {
            b.queryParam("category", category);
        }
        if (keyword != null) {
            b.queryParam("keyword", keyword);
        }
        ResponseEntity<String> resp = rest.exchange(b.encode().build().toUri(), HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    protected String detail(String session, long id) {
        ResponseEntity<String> resp = rest.exchange("/api/demand/detail?id=" + id, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    protected String postAs(String session, String path, Object body) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    protected int postStatus(String session, String path, Object body) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), String.class);
        return resp.getStatusCode().value();
    }

    protected int statusOf(long id) {
        return jdbc.queryForObject("select status from demand_main where id = ?", Integer.class, id);
    }

    protected int logCount(long id) {
        return jdbc.queryForObject(
                "select count(*) from demand_log where demand_id = ?", Integer.class, id);
    }

    protected List<String> logActions(long id) {
        return jdbc.queryForList(
                "select action from demand_log where demand_id = ? order by id", String.class, id);
    }

    /** 站内信落库行 (按收件人+模板取最新; @BeforeEach 已清 demand_* 消息与模板复位) */
    protected Map<String, Object> messageOf(long receiverId, String msgType) {
        List<Map<String, Object>> found = jdbc.queryForList(
                "select title, content, jump_url from sys_message where msg_type = ? "
                        + "and receiver_id = ? order by id desc", msgType, receiverId);
        assertThat(found).as("msg " + msgType).isNotEmpty();
        return found.get(0);
    }

    protected static long idOf(String json) {
        return JsonPath.parse(json).read("$.data.id", Long.class);
    }

    protected static String dataValue(String json, String key) {
        Object value = JsonPath.parse(json).read("$.data." + key, Object.class);
        return value == null ? null : String.valueOf(value);
    }

    @SuppressWarnings("unchecked")
    protected static List<Map<String, Object>> rowsOf(String json) {
        return JsonPath.parse(json).read("$.data.rows.rows", List.class);
    }

    protected static int totalOf(String json) {
        return JsonPath.parse(json).read("$.data.rows.total", Integer.class);
    }

    protected static List<String> codesOf(String json) {
        return rowsOf(json).stream().map(r -> String.valueOf(r.get("code"))).toList();
    }

    protected static Map<String, Boolean> flagsOf(String json) {
        return rowsOf(json).stream().collect(Collectors.toMap(
                r -> String.valueOf(r.get("code")), r -> (Boolean) r.get("overdueVerify")));
    }

    protected static Map<String, Object> firstRow(String json) {
        return rowsOf(json).get(0);
    }

    @SuppressWarnings("unchecked")
    protected static Map<String, Object> detailRow(String json) {
        return JsonPath.parse(json).read("$.data.rows[0]", Map.class);
    }

    @SuppressWarnings("unchecked")
    protected static List<Map<String, Object>> listOf(Map<String, Object> row, String key) {
        return (List<Map<String, Object>>) row.get(key);
    }
}