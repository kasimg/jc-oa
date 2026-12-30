package com.jc.oa;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jc.oa.system.entity.SysUserEntity;
import com.jc.oa.system.mapper.SysUserMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * D-sys 集成测试公共底座 (风格照 AuthChainTest: 真 HTTP + Session Cookie, 禁 MockMvc)。
 *
 * <p>登录用自建探针账号, 不复用 admin —— 同一 JVM/同一临时库里 AuthChainTest 会把
 * admin 的口令改成 Changed123, 依赖 ADMIN_INIT_PASSWORD 会撞 SYS-0001 (且连错 5 次锁号)。</p>
 */
public abstract class SystemApiTestSupport extends OaIntegrationTest {

    private static final String PROBE_USER = "sys_probe";
    private static final String PROBE_PASSWORD = "ProbeOnly123";

    @Autowired
    protected ObjectMapper json;

    @Autowired
    SysUserMapper userMapper;

    @Autowired
    PasswordEncoder passwordEncoder;

    /** 探针账号登录 (无首登改密标记), 返回会话 cookie。批 3 写闸起挂 admin 基线
     *  (恒通) —— system 域 dictSave/channelCreate 挂 dict/channel 点, 无角色探针会被拒。 */
    protected String loginCookie() {
        ensureProbeUser();
        grantAdminRole(PROBE_USER);
        ResponseEntity<String> login = rest.postForEntity("/api/auth/login",
                Map.of("username", PROBE_USER, "password", PROBE_PASSWORD), String.class);
        assertThat(login.getStatusCode().value()).isEqualTo(200);
        JsonNode body = node(login.getBody());
        assertThat(body.path("code").asText()).as("登录应成功, 实际=%s", body).isEqualTo("OK");
        String cookie = sessionCookie(login.getHeaders());
        if (body.path("data").path("mustChangePassword").asBoolean(false)) {
            rest.exchange("/api/auth/password", HttpMethod.POST,
                    new HttpEntity<>(Map.of("oldPassword", PROBE_PASSWORD,
                            "newPassword", PROBE_PASSWORD), cookieHeader(cookie)), String.class);
        }
        return cookie;
    }

    /** 读端点 rows (B9b 端点轨): GET /api/<key> 的 $.data.rows 原形 (DICT/config 复合键 = 对象) */
    protected JsonNode bootstrap(String cookie, String key) {
        ResponseEntity<String> resp = rest.exchange("/api/" + key, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(cookie)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return node(resp.getBody()).path("data").path("rows");
    }

    /** POST 业务端点并解析成 envelope 节点 (HTTP 恒 200, 业务码在 body.code; 显式会话形) */
    protected JsonNode postJson(String cookie, String path, Map<String, ?> body) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(cookie)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return node(resp.getBody());
    }

    protected JsonNode node(String raw) {
        try {
            return json.readTree(raw);
        } catch (Exception e) {
            throw new IllegalStateException("响应不是合法 JSON: " + raw, e);
        }
    }

    /** 字符串数组节点 → List<String> (断言用) */
    protected List<String> texts(JsonNode array) {
        assertThat(array.isArray()).as("期望字符串数组, 实际=%s", array).isTrue();
        List<String> out = new ArrayList<>();
        array.forEach(n -> out.add(n.asText()));
        return out;
    }

    private void ensureProbeUser() {
        SysUserEntity user = userMapper.selectOne(
                Wrappers.<SysUserEntity>lambdaQuery().eq(SysUserEntity::getUsername, PROBE_USER));
        if (user != null) {
            return;
        }
        SysUserEntity probe = new SysUserEntity();
        probe.setUsername(PROBE_USER);
        probe.setNickname("系统配置探针");
        probe.setUserType(0);
        probe.setStatus(0);
        probe.setPassword(passwordEncoder.encode(PROBE_PASSWORD));
        probe.setMustChangePassword(false);
        userMapper.insert(probe);
    }
}
