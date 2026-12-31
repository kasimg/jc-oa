package com.jc.oa;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jc.oa.system.entity.SysRoleEntity;
import com.jc.oa.system.entity.SysUserEntity;
import com.jc.oa.system.entity.SysUserRoleEntity;
import com.jc.oa.system.mapper.SysRoleMapper;
import com.jc.oa.system.mapper.SysUserMapper;
import com.jc.oa.system.mapper.SysUserRoleMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * D-auth 系统管理域集成测试底座 (契约 §4; 风格照 SystemApiTestSupport/AuthChainTest:
 * 真 HTTP + Session Cookie, MockMvc=0, 不改底座测试基类)。
 *
 * <p>登录用独立账号 {@value #TESTER} (挂 admin 角色) 而非 admin —— 同一缓存上下文/同一临时库里
 * AuthChainTest 会把 admin 口令改掉, 跨类顺序不可依赖。</p>
 *
 * <p>本底座同时**装载并校验** {@code db/seed/auth.sql} (migration 范围外的域自带 seed),
 * 使 seed 成为可执行交付物而非文档; seed 幂等 + 静态一次装载, 故拆分的多个测试类可任意顺序执行。</p>
 */
abstract class SysadminTestSupport extends OaIntegrationTest {

    static final String TESTER = "qa.sysadmin";
    static final String PW = "Domain123";
    static final String SEED = "db/seed/auth.sql";

    private static final AtomicBoolean SEEDED = new AtomicBoolean();

    /** 全量套件单 JVM 里, 先跑的域测试会改写预置角色载体 (如 SettleNodeGateD2 曾只删不还原)。
     *  auth.sql 本身幂等 (ON CONFLICT upsert), 每个测试类重新装载一次即恢复纯净基线,
     *  本支撑类的用例对任何执行序免疫 (2026-10-26 hros 并入执行序债收口)。 */
    private void reseedIfDrifted() {
        JdbcTemplate tpl = new JdbcTemplate(dataSource);
        List<Integer> rows = tpl.queryForList(
                "select coalesce(jsonb_array_length(data::jsonb->'points'), 0) "
                        + "from sys_field_data where biz_object = 'sysadmin.role' "
                        + "and biz_id = (select id from sys_role where role_key = 'business')",
                Integer.class);
        Integer points = rows.isEmpty() ? 0 : rows.get(0);
        Integer paMenus = tpl.queryForObject(
                "select count(*) from sys_role_menu rm join sys_role r on r.id = rm.role_id "
                        + "where r.role_key = 'pa' and r.deleted = false", Integer.class);
        Integer wecomMenus = tpl.queryForObject(
                "select count(*) from sys_role_menu rm join sys_menu m on m.id = rm.menu_id "
                        + "where m.perms = 'act:wecom.broadcast'", Integer.class);
        if (points == null || points < 60 || paMenus == null || paMenus == 0
                || wecomMenus == null || wecomMenus == 0) {
            SEEDED.set(false);
        }
    }

    @Autowired protected TestRestTemplate rest;
    @Autowired protected ObjectMapper json;
    @Autowired protected DataSource dataSource;
    @Autowired protected PasswordEncoder encoder;
    @Autowired protected SysUserMapper sysUserMapper;
    @Autowired protected SysRoleMapper sysRoleMapper;
    @Autowired protected SysUserRoleMapper sysUserRoleMapper;

    /** GET 域端点 (信封经 unwrap 折码; JsonNode 返回形与基类 get(String) 不同名避免遮蔽) */
    protected JsonNode getJson(String path) throws IOException {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.GET,
                new HttpEntity<>(cookie()), String.class);
        return unwrap(resp.getBody());
    }

    protected JsonNode postJson(String path, Map<String, Object> body) throws IOException {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookie()), String.class);
        return unwrap(resp.getBody());
    }

    /** OK → data 子树; 失败 → 整封套 (调用方读 code/message)。HTTP 必须 200 (业务失败不走状态码) */
    protected JsonNode unwrap(String raw) throws IOException {
        assertThat(raw).isNotNull();
        JsonNode node = json.readTree(raw);
        String code = node.path("code").asText();
        assertThat(code).as("响应体 " + raw).isIn("OK", "SYS-0010", "SYS-0011", "SYS-0012", "SYS-0013",
                "SYS-0017", "SYS-0053", "SYS-0111", "SYS-0101", "SYS-0102", "SYS-0103", "SYS-0104", "SYS-0105", "SYS-0106",
                "SYS-0107", "SYS-0108", "SYS-0109", "SYS-0110", "SYS-0112", "SYS-0113", "SYS-0114",
                "SYS-0118", "SYS-0122", "COMMON-0001");
        return code.equals("OK") ? node.path("data") : node;
    }

    protected HttpHeaders cookie() {
        seed();
        HttpHeaders headers = new HttpHeaders();
        ResponseEntity<String> login = rest.postForEntity("/api/auth/login",
                Map.of("username", TESTER, "password", PW), String.class);
        String raw = login.getHeaders().get(HttpHeaders.SET_COOKIE).get(0);
        headers.add(HttpHeaders.COOKIE, raw.substring(0, raw.indexOf(';')));
        return headers;
    }

    /** POST 建号并回读 §1-B 行 (写后清内存态, 断言真落库) */
    protected JsonNode createUser(String username, String nickname, String role) throws IOException {
        postJson("/api/sysadmin/user-create", Map.of("user", username, "name", nickname,
                "role", role, "password", PW));
        return userRow(username);
    }

    /** 从 §1-B 读接口重取账号行 (验证落库而非只回显内存) */
    protected JsonNode userRow(String username) throws IOException {
        return findBy(getJson("/api/sysadmin/users").path("users"), username);
    }

    /** 从 §1-C 读接口重取角色行 */
    protected JsonNode roleRow(String code) throws IOException {
        return role(getJson("/api/sysadmin/roles").path("roles"), code);
    }

    protected JsonNode role(JsonNode roles, String code) {
        for (JsonNode node : roles) {
            if (code.equals(node.path("code").asText())) {
                return node;
            }
        }
        throw new AssertionError("角色行缺失: " + code);
    }

    protected JsonNode findBy(JsonNode rows, String username) {
        for (JsonNode node : rows) {
            if (username.equals(node.path("username").asText())) {
                return node;
            }
        }
        throw new AssertionError("账号行缺失: " + username);
    }

    protected int userId(String username) {
        seed();
        SysUserEntity user = sysUserMapper.selectOne(
                Wrappers.<SysUserEntity>lambdaQuery().eq(SysUserEntity::getUsername, username));
        assertThat(user).as("账号 " + username).isNotNull();
        return user.getId().intValue();
    }

    /** seed + 专用管理员账号 (幂等; 跨测试类顺序无关) */
    private void seed() {
        reseedIfDrifted();
        if (SEEDED.compareAndSet(false, true)) {
            try (Connection conn = dataSource.getConnection()) {
                ScriptUtils.executeSqlScript(conn,
                        new EncodedResource(new FileSystemResource(SEED), StandardCharsets.UTF_8));
            } catch (Exception e) {
                throw new IllegalStateException("域 seed 装载失败: " + SEED, e);
            }
        }
        if (sysUserMapper.selectCount(Wrappers.<SysUserEntity>lambdaQuery()
                .eq(SysUserEntity::getUsername, TESTER)) == 0) {
            SysUserEntity tester = new SysUserEntity();
            tester.setUsername(TESTER);
            tester.setNickname("QA 系统管理");
            tester.setUserType(0);
            tester.setStatus(0);
            tester.setMustChangePassword(false);
            tester.setPwdWrongCount(0);
            tester.setPassword(encoder.encode(PW));
            sysUserMapper.insert(tester);
            bindTester(tester.getId(), roleId("admin"));
        }
    }

    private Long roleId(String code) {
        SysRoleEntity role = sysRoleMapper.selectOne(
                Wrappers.<SysRoleEntity>lambdaQuery().eq(SysRoleEntity::getRoleKey, code));
        assertThat(role).as("角色 " + code).isNotNull();
        return role.getId();
    }

    /** 直连库换绑 (与被测 bindRole 同语义: 一期单选, 先清后插), 仅 seed 建号时用 */
    private void bindTester(Long testerId, Long roleId) {
        sysUserRoleMapper.delete(Wrappers.<SysUserRoleEntity>lambdaQuery()
                .eq(SysUserRoleEntity::getUserId, testerId));
        SysUserRoleEntity link = new SysUserRoleEntity();
        link.setUserId(testerId);
        link.setRoleId(roleId);
        sysUserRoleMapper.insert(link);
    }
}
