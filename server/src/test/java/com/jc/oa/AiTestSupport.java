package com.jc.oa;

import com.jc.oa.ai.AiConstants;
import com.jc.oa.ai.dto.AiKeyCreatedView;
import com.jc.oa.ai.mapper.AiApiKeyMapper;
import com.jc.oa.ai.service.AiKeyQueryService;
import com.jc.oa.ai.service.AiKeyWriteService;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jayway.jsonpath.JsonPath;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * AI 接入集成测试夹具: 复位测试账号 (可切停用/删除/供应商/须改密) + 服务层建密钥 + Bearer 请求头。
 */
public abstract class AiTestSupport extends OaIntegrationTest {

    protected static final String USER_PW = "AiTest123";

    @Autowired
    protected AiKeyWriteService aiKeyWriteService;
    @Autowired
    protected AiKeyQueryService aiKeyQueryService;
    @Autowired
    protected AiApiKeyMapper aiApiKeyMapper;

    /** 复位为启用内部员工 + 免改密 (先删后插, 防上一轮测试状态残留); 返回 sys_user.id */
    protected Long resetUser(String username, String nickname) {
        jdbc.update("delete from sys_user_role where user_id in "
                + "(select id from sys_user where username = ?)", username);
        jdbc.update("delete from sys_user where username = ?", username);
        jdbc.update("""
                insert into sys_user (username, nickname, user_type, status, password,
                                      must_change_password, created_at, updated_at)
                values (?, ?, 0, 0, ?, false, now(), now())
                """, username, nickname, passwordEncoder.encode(USER_PW));
        return jdbc.queryForObject("select id from sys_user where username = ?", Long.class,
                username);
    }

    /** 重置角色: 先清 sys_user_role 后挂预置 role_key (测试库角色行 V4 预置) */
    protected void bindRole(Long userId, String roleKey) {
        jdbc.update("delete from sys_user_role where user_id = ?", userId);
        jdbc.update("""
                insert into sys_user_role (user_id, role_id)
                select ?, r.id from sys_role r where r.role_key = ?
                """, userId, roleKey);
    }

    /** 经服务层创建密钥 (默认 90 天), 返回含一次性明文的视图 */
    protected AiKeyCreatedView createKey(Long userId, String name) {
        return aiKeyWriteService.create(userId, name, 90);
    }

    protected HttpHeaders bearerHeader(String rawKey) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(AiConstants.HEADER_AUTHORIZATION, AiConstants.BEARER_PREFIX + rawKey);
        return headers;
    }

    /** 项目预检夹具: 复位账号 + 挂角色 (pa 缺失时补建角色), 返回 userId */
    protected Long aiProjectUser(String username, String nickname, String roleKey) {
        Long userId = resetUser(username, nickname);
        if ("pa".equals(roleKey)) {
            jdbc.update("""
                    insert into sys_role (name, role_key, order_num, data_scope, status, is_preset, deleted)
                    select '项目助理', 'pa', 110, 5, 0, false, false
                    where not exists (select 1 from sys_role where role_key = 'pa')
                    """);
        }
        if (roleKey != null) {
            bindRole(userId, roleKey);
        }
        return userId;
    }

    /** 项目预检夹具: 为账号创建 90 天密钥并返回明文 */
    protected String aiProjectKey(Long userId, String name) {
        return createKey(userId, name).key();
    }

    /** 项目预检夹具: 直插客户 (code 前缀 AIP-), 返回客户 id 串 */
    protected String aiProjectCustomer(String code, String name, String bizOwners) {
        String first = bizOwners == null || bizOwners.isBlank()
                ? "" : bizOwners.split(",")[0].trim();
        jdbc.update("insert into cus_customer (name, code, biz_owners, biz_owner) values (?, ?, ?, ?)",
                name, code, bizOwners == null ? "" : bizOwners, first);
        return jdbc.queryForObject("select id::text from cus_customer where code = ?",
                String.class, code);
    }

    /** 项目预检夹具: 直插客户环节 (name 前缀 AIP-), 返回 id 串 */
    protected String aiProjectStage(String name, List<String> stages, int sortNo) {
        jdbc.update("insert into prj_customer_stage (name, stages, sort_no) values (?, ?::jsonb, ?)",
                name, OaJsonb.write(stages), sortNo);
        return jdbc.queryForObject("select id::text from prj_customer_stage "
                + "where name = ? and deleted = false order by id desc limit 1", String.class, name);
    }

    /** 项目预检夹具: dataType/unit 两字典四行 (照 ProjectTestSupport.seedPricingDictStubs) */
    protected void aiProjectDictStubs() {
        jdbc.update("delete from sys_dict_data where dict_type in ('dataType', 'unit')");
        jdbc.update("""
                insert into sys_dict_data (dict_type, dict_label, dict_value, dict_sort, status)
                values ('dataType', '语音转写', '语音转写', 1, 0),
                       ('dataType', '文本情感', '文本情感', 2, 0),
                       ('unit', '条', '条', 1, 0),
                       ('unit', '张', '张', 2, 0)
                """);
    }

    /** 项目预检夹具清场: 按前缀清理客户/环节/项目及其子表/字典/账号/密钥/幂等/审计 */
    protected void aiProjectClean() {
        String projectIds = "select id from prj_project where name like 'AIP%' "
                + "or customer_id in (select id from cus_customer where code like 'AIP-%')";
        jdbc.update("delete from prj_pricing where project_id in (" + projectIds + ")");
        jdbc.update("delete from prj_pricing_line where project_id in (" + projectIds + ")");
        cleanTables("prj_change_log", "prj_status_log");
        jdbc.update("delete from prj_project where name like 'AIP%' "
                + "or customer_id in (select id from cus_customer where code like 'AIP-%')");
        jdbc.update("delete from prj_customer_stage where name like 'AIP%'");
        jdbc.update("delete from sys_dict_data where dict_type in ('dataType', 'unit')");
        jdbc.update("delete from cus_customer where code like 'AIP-%'");
        jdbc.update("delete from hros_employee where emp_no like 'AIP-%' "
                + "or sys_user_id in (select id from sys_user where username like 'aip_%')");
        jdbc.update("delete from sys_user_role where user_id in "
                + "(select id from sys_user where username like 'aip_%')");
        jdbc.update("delete from sys_user where username like 'aip_%'");
        jdbc.update("delete from sys_role where role_key = 'pa'");
        jdbc.update("delete from ai_idempotency_key");
        jdbc.update("delete from ai_audit_log");
        jdbc.update("delete from ai_api_key");
    }

    /** 项目预检夹具: 默认计价行 (语音转写/条) */
    protected static Map<String, Object> aiProjectRow(String stage) {
        return aiProjectRow(stage, "语音转写", "条");
    }

    /** 项目预检夹具: 指定类型/单位计价行 */
    protected static Map<String, Object> aiProjectRow(String stage, String type, String unit) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("customerStage", stage);
        row.put("type", type);
        row.put("unit", unit);
        return row;
    }

    /** 项目预检夹具: 合法单条目 (单客户环节单行) */
    protected Map<String, Object> aiProjectItem(String ref, String name, String customerId,
            String pm, String stage) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("sourceRef", ref);
        item.put("name", name);
        item.put("customerId", customerId);
        item.put("pms", List.of(pm));
        item.put("bizOwners", List.of("商务甲"));
        item.put("started", "2026-09-01");
        item.put("customerStageIds", List.of(stage));
        item.put("pricingRows", List.of(aiProjectRow(stage)));
        return item;
    }

    /** 项目预检 HTTP POST */
    protected ResponseEntity<String> aiProjectPreview(String rawKey,
            List<Map<String, Object>> items) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("items", items);
        return rest.exchange(AiConstants.API_PREFIX + "/projects/preview", HttpMethod.POST,
                new HttpEntity<>(body, bearerHeader(rawKey)), String.class);
    }

    /** 断言 200 并返回响应体 */
    protected static String aiOkBody(ResponseEntity<String> resp) {
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    /** 断言外层 NEEDS_INPUT + AI-0010 + data 保留 */
    protected static String ai0010Body(ResponseEntity<String> resp) {
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        String body = resp.getBody();
        assertThat(JsonPath.<String>read(body, "$.status")).isEqualTo("NEEDS_INPUT");
        assertThat(code(body)).isEqualTo("AI-0010");
        assertThat(JsonPath.<Boolean>read(body, "$.retryable")).isFalse();
        assertThat(JsonPath.<Object>read(body, "$.data")).isNotNull();
        return body;
    }

    /** 断言 AI-0003 外层拒绝 */
    protected static void aiAssert0003(ResponseEntity<String> resp) {
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        aiAssert0003Body(resp.getBody());
    }

    /** 断言 AI-0003 外层拒绝 (响应体) */
    protected static void aiAssert0003Body(String body) {
        assertThat(JsonPath.<String>read(body, "$.status")).isEqualTo("NEEDS_INPUT");
        assertThat(code(body)).isEqualTo("AI-0003");
        assertThat(JsonPath.<Boolean>read(body, "$.retryable")).isFalse();
        assertThat(JsonPath.<Object>read(body, "$.data")).isNull();
    }

    protected static Map<String, Object> aiItemAt(String body, int index) {
        List<Map<String, Object>> items = JsonPath.read(body, "$.data.items");
        return items.get(index);
    }

    protected static List<Map<String, Object>> aiIssues(String body) {
        return JsonPath.read(body, "$.data.items[0].issues");
    }

    protected static void aiAssertHasIssue(List<Map<String, Object>> issues, String field, String code) {
        assertThat(issues).anySatisfy(issue -> assertThat(issue)
                .containsEntry("field", field).containsEntry("code", code));
    }

    protected static Map<String, Object> aiIssue(List<Map<String, Object>> issues, String field, String code) {
        return issues.stream().filter(issue -> field.equals(issue.get("field")) && code.equals(issue.get("code")))
                .findFirst().orElseThrow();
    }

    protected Map<String, Long> aiProjectCounts(List<String> tables) {
        Map<String, Long> out = new LinkedHashMap<>();
        for (String table : tables) {
            out.put(table, jdbc.queryForObject("select count(*) from " + table, Long.class));
        }
        return out;
    }

    protected String aiProjectInsertCustomer(String code, String name, boolean deleted) {
        return jdbc.queryForObject("insert into cus_customer (name, code, biz_owners, biz_owner, deleted) "
                + "values (?, ?, '商务甲', '商务甲', ?) returning id::text", String.class, name, code, deleted);
    }

    protected void aiProjectGrantBusinessCreate() {
        jdbc.update("""
                insert into sys_field_data (biz_object, biz_id, data)
                select 'sysadmin.role', r.id, '{"base":"business","points":["act:project.create"]}'::jsonb
                from sys_role r where r.role_key = 'business'
                on conflict (biz_object, biz_id) do update set data = excluded.data, deleted = false
                """);
    }

    protected void aiProjectInsertProject(String code, String name, Long cid, boolean deleted, String pm) {
        jdbc.update("""
                insert into prj_project (code, name, start_on, customer_id, pm, pms, biz_owners, biz_owner,
                    status, acceptance_stages, tags, members, customer_stage_ids, deleted)
                values (?, ?, date '2026-09-01', ?, ?, ?::jsonb, ?::jsonb, '商务甲', 0,
                    '[]'::jsonb, '[]'::jsonb, '[]'::jsonb, '[]'::jsonb, ?)
                """, code, name, cid, pm, "[\"" + pm + "\"]", "[\"商务甲\"]", deleted);
    }
}
