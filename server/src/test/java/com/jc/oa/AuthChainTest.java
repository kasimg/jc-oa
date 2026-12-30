package com.jc.oa;

import com.jc.oa.system.SystemConstants;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * S2.5 最小登录链冒烟 (并行开工底座): login/me → 未改密访问业务口 403 → 改密解除限制 →
 * 业务读端点 200。全链走真实 HTTP + Session Cookie (禁 JWT 口径)。
 *
 * <p>沙箱口径 (2026-10-22 存量债刀): 原前置「临时库首启 → AdminBootstrapRunner 以
 * ADMIN_INIT_PASSWORD 建 admin(首登强制改密)」在沙箱恒不成立 —— V105 复刻审批种子
 * (seed_apr01..03, V106 修登录形态) 已先往 sys_user 播号, Runner「空表才造 admin」分支永不触发,
 * 且 Spring 上下文跨类缓存、无法逐类重放首启。改为测试内夹具按 Runner 同款形状自备
 * 初始 admin (bcrypt(ADMIN_INIT_PASSWORD) + must_change_password=true + V4 admin 角色绑定,
 * 先删后插复位, 防同类 DirectoryBootstrapTest 的占位形/上一轮改密残留污染), 登录链语义逐格照钉。</p>
 */
@Tag("data-safety")
public class AuthChainTest extends OaIntegrationTest {

    @Autowired
    TestRestTemplate rest;

    @Autowired
    PasswordEncoder passwordEncoder;

    /** 夹具: 复位 admin 到「首登未改密」初始形 (Runner 同款字段, 仅不经 ApplicationRunner 时机) */
    @BeforeEach
    void seedAdminInInitialForm() {
        jdbc.update("delete from sys_user_role where user_id in "
                + "(select id from sys_user where username = ?)", SystemConstants.ADMIN);
        jdbc.update("delete from sys_user where username = ?", SystemConstants.ADMIN);
        jdbc.update("""
                insert into sys_user (username, nickname, user_type, status, password,
                                      must_change_password, created_at, updated_at)
                values (?, ?, 0, 0, ?, true, now(), now())
                """, SystemConstants.ADMIN, SystemConstants.ADMIN_NICKNAME,
                passwordEncoder.encode(ADMIN_INIT_PASSWORD));
        jdbc.update("insert into sys_user_role (user_id, role_id) "
                        + "select u.id, r.id from sys_user u, sys_role r "
                        + "where u.username = ? and r.role_key = 'admin'",
                SystemConstants.ADMIN);
    }

    @Test
    void loginMeChangePasswordThenBusinessRead() {
        // 1) 登录: 返回 me + Set-Cookie 会话
        ResponseEntity<String> login = rest.postForEntity("/api/auth/login",
                Map.of("username", "admin", "password", ADMIN_INIT_PASSWORD), String.class);
        assertThat(login.getStatusCode().value()).isEqualTo(200);
        assertThat(login.getBody()).contains("\"code\":\"OK\"")
                .contains("mustChangePassword").contains("admin");
        String cookie = sessionCookie(login.getHeaders());

        // 2) me: 会话主体重读库
        ResponseEntity<String> me = rest.exchange("/api/auth/me", HttpMethod.GET,
                new HttpEntity<>(cookieHeader(cookie)), String.class);
        assertThat(me.getStatusCode().value()).isEqualTo(200);
        assertThat(me.getBody()).contains("admin").contains("系统管理员");

        // 3) 首登未改密 → 业务口 (读端点) 403 拦截
        ResponseEntity<String> blocked = rest.exchange("/api/customers", HttpMethod.GET,
                new HttpEntity<>(cookieHeader(cookie)), String.class);
        assertThat(blocked.getStatusCode().value()).isEqualTo(403);
        assertThat(blocked.getBody()).contains("请先修改初始密码");

        // 4) 本人改密 → 刷新会话主体解除限制
        ResponseEntity<String> changed = rest.exchange("/api/auth/password", HttpMethod.POST,
                new HttpEntity<>(Map.of("oldPassword", ADMIN_INIT_PASSWORD,
                        "newPassword", "Changed123"), cookieHeader(cookie)), String.class);
        assertThat(changed.getStatusCode().value()).isEqualTo(200);
        assertThat(changed.getBody()).contains("\"code\":\"OK\"");

        // 5) 改密后读端点放行 (业务口同链, B9b 聚合退役后业务口 = 各域 GET 端点)
        ResponseEntity<String> boot = rest.exchange("/api/customers", HttpMethod.GET,
                new HttpEntity<>(cookieHeader(cookie)), String.class);
        assertThat(boot.getStatusCode().value()).isEqualTo(200);
        assertThat(boot.getBody()).contains("\"code\":\"OK\"").contains("rows");
    }

    /** 错误口令 → HTTP 200 + SYS-0001 统一凭证错误 (防账号枚举) */
    @Test
    void badCredentialsReturnSingleErrorCode() {
        ResponseEntity<String> bad = rest.postForEntity("/api/auth/login",
                Map.of("username", "admin", "password", "WrongPass999"), String.class);
        assertThat(bad.getStatusCode().value()).isEqualTo(200);
        assertThat(bad.getBody()).contains("SYS-0001");
    }

    /** 不存在的账号 → 同一 SYS-0001 (FX1: 该分支 matches 照跑 dummy 桩, 错误码不分化) */
    @Test
    void unknownUserReturnsSameErrorCode() {
        ResponseEntity<String> bad = rest.postForEntity("/api/auth/login",
                Map.of("username", "nosuchuser999", "password", "WrongPass999"), String.class);
        assertThat(bad.getStatusCode().value()).isEqualTo(200);
        assertThat(bad.getBody()).contains("SYS-0001");
    }

}
