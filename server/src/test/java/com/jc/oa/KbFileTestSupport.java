package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.web.BizException;
import com.jc.oa.common.web.CommonErrorCode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.http.HttpEntity;

/**
 * 公司资料域测试夹具 (KB3 读端点 / KB4 写端点共用形态, 照 MsgTestSupport 先例):
 * 建账号绑角色 + 登录回 Cookie + save/delete 请求 helpers + 载体补点/回撤。
 */
public abstract class KbFileTestSupport extends OaIntegrationTest {

    protected static final String PASSWORD = "KbFile123";

    @Autowired
    protected JdbcTemplate jdbc;
    @Autowired
    protected PasswordEncoder passwordEncoder;
    @Autowired
    protected ObjectMapper json;

    /** 现建/复用账号绑角色并登录, 回 Session Cookie (kbwstaff 角色缺则建, 无任何点) */
    protected String asUserWithRole(String username, String nickname, String roleKey) {
        List<Long> ids = jdbc.queryForList(
                "select id from sys_user where username = ?", Long.class, username);
        if (ids.isEmpty()) {
            jdbc.update("""
                    insert into sys_user (username, nickname, user_type, status, password,
                        must_change_password, created_at, updated_at, deleted)
                    values (?, ?, 0, 0, ?, false, now(), now(), false)
                    """, username, nickname, passwordEncoder.encode(PASSWORD));
        } else {
            jdbc.update("update sys_user set password = ? where id = ?",
                    passwordEncoder.encode(PASSWORD), ids.get(0));
        }
        Long roleId;
        List<Long> rids = jdbc.queryForList(
                "select id from sys_role where role_key = ?", Long.class, roleKey);
        if (rids.isEmpty()) {
            // 名称须随 roleKey 变化: uk_sys_role_name (V262, partial) 让同名活行只许一行
            jdbc.update("""
                    insert into sys_role (name, role_key, order_num, data_scope, status, is_preset)
                    values (?, ?, 999, 1, 0, false)
                    """, roleKey + " 无点角色", roleKey);
            roleId = jdbc.queryForObject(
                    "select id from sys_role where role_key = ?", Long.class, roleKey);
        } else {
            roleId = rids.get(0);
        }
        Long userId = jdbc.queryForObject(
                "select id from sys_user where username = ?", Long.class, username);
        jdbc.update("delete from sys_user_role where user_id = ?", userId);
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?)", userId, roleId);
        return login(username);
    }

    protected String login(String username) {
        return authSession(username, PASSWORD);
    }

    /** 给角色载体追加一枚树点 (照 WriteGateFx6IntegrationTest.seedRoleCarrier 同构;
     *  行缺 = 以 business 兜底 base 建行, 行在 = points 数组尾插去重) */
    protected void seedRoleCarrier(String roleKey, String act) {
        jdbc.update("""
                insert into sys_field_data (biz_object, biz_id, data)
                select 'sysadmin.role', r.id,
                    jsonb_build_object('base',
                        coalesce((select d.data->>'base' from sys_field_data d
                            where d.biz_object = 'sysadmin.role' and d.biz_id = r.id), 'business'),
                        'points',
                        coalesce((select d.data->'points' from sys_field_data d
                            where d.biz_object = 'sysadmin.role' and d.biz_id = r.id), '[]'::jsonb)
                            || to_jsonb(?::text))
                from sys_role r where r.role_key = ?
                on conflict (biz_object, biz_id) do nothing
                """, act, roleKey);
        jdbc.update("""
                update sys_field_data set data = jsonb_set(data, '{points}',
                    (data->'points') || to_jsonb(?::text))
                where biz_object = 'sysadmin.role' and biz_id =
                  (select id from sys_role where role_key = ?)
                  and jsonb_typeof(data->'points') = 'array'
                  and NOT data->'points' @> to_jsonb(?::text)
                """, act, roleKey, act);
    }

    /** 从角色载体 points 数组滤掉一枚点 (测试收尾回撤, 不动 base/其他键) */
    protected void unseedRoleCarrier(String roleKey, String act) {
        jdbc.update("""
                update sys_field_data set data = jsonb_set(data, '{points}',
                    coalesce((select jsonb_agg(p) from jsonb_array_elements(data->'points') p
                        where p <> to_jsonb(?::text)), '[]'::jsonb))
                where biz_object = 'sysadmin.role' and biz_id =
                  (select id from sys_role where role_key = ?)
                  and jsonb_typeof(data->'points') = 'array'
                """, act, roleKey);
    }

    /** POST /api/kbfile/save (HTTP 恒 200 断言内嵌), 回 body */
    protected String postSave(String cookie, Map<String, Object> body) {
        ResponseEntity<String> resp = exchange(cookie, HttpMethod.POST, "/api/kbfile/save", body);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    protected ResponseEntity<String> exchange(String cookie, HttpMethod method, String path) {
        return exchange(cookie, method, path, null);
    }

    protected ResponseEntity<String> exchange(String cookie, HttpMethod method, String path, Object body) {
        return rest.exchange(path, method, new HttpEntity<>(body,
                cookieHeader(cookie)), String.class);
    }

    /** 落一个真实盘文件到 target/test-uploads (相对路径须过 FileStore.REL_PATH 形状) */
    protected String plantDiskFile(String diskName) {
        String rel = "kbfile/202610/" + diskName;
        Path target = Path.of("target/test-uploads").resolve(rel);
        try {
            Files.createDirectories(target.getParent());
            Files.write(target, "KB-FAKE".getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new BizException(CommonErrorCode.SYSTEM_ERROR, "夹具落盘文件失败: " + diskName);
        }
        return rel;
    }

    /** 建行 (files JSONB 原文直喂, null = 空数组), 返回 id; save OK 断言内嵌 (分配/打包两类共用) */
    protected String createWithFiles(String cookie, String filesJson) {
        Map<String, Object> body = filesJson == null
                ? Map.of("title", "分配测资料", "cat", "制度定稿")
                : Map.of("title", "分配测资料", "cat", "制度定稿", "files", jsonList(filesJson));
        String created = postSave(cookie, body);
        assertThat(code(created)).isEqualTo("OK");
        return JsonPath.read(created, "$.data.row.id");
    }

    /** files JSONB 原文 → List (请求体 files 键用) */
    @SuppressWarnings("unchecked")
    protected List<Object> jsonList(String raw) {
        try {
            return json.readValue(raw, List.class);
        } catch (Exception e) {
            throw new BizException(CommonErrorCode.SYSTEM_ERROR, "夹具 files JSONB 解析失败");
        }
    }
}
