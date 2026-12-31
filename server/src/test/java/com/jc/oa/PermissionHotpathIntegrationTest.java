package com.jc.oa;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jc.oa.common.permission.RoleViewHolder;
import com.jc.oa.common.permission.UserPointsSource;
import com.jc.oa.common.security.LoginPrincipal;
import com.jc.oa.system.entity.SysUserEntity;
import com.jc.oa.system.mapper.SysUserMapper;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 工单 04 真 PG 集成测试 (@Tag("data-safety")):
 * <ol>
 *   <li>改权下一请求即刻生效 (不要求重登, 无进程级陈旧缓存)</li>
 *   <li>UserPointsService.holdersOf 批量关联查询与逐人 pointsOf 语义完全等价且改权即时反映</li>
 *   <li>请求内 RoleViewHolder 点集复用与 clear 后重新装配防串身份</li>
 * </ol>
 */
@Tag("data-safety")
class PermissionHotpathIntegrationTest extends OaIntegrationTest {

    private static final String USER = "permhot_u1";
    private static final String PASS = "PermHot123";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Autowired
    private TestRestTemplate rest;
    @Autowired
    private SysUserMapper sysUserMapper;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private UserPointsSource userPointsSource;

    @BeforeEach
    void setUp() {
        RoleViewHolder.clear();
        SecurityContextHolder.clearContext();
        clearFixtures();
    }

    @AfterEach
    void tearDown() {
        RoleViewHolder.clear();
        SecurityContextHolder.clearContext();
        clearFixtures();
    }

    @Test
    @DisplayName("改权下一请求即刻生效: employee → admin → employee 同会话 Cookie 无需重登")
    void roleChangeTakesEffectOnNextRequestWithoutRelogin() {
        long userId = insertUserWithRole("employee");
        String cookie = loginSession(USER, PASS);

        // employee 无 act:bank.view 显式查看点 → rows 为 null/缺失 (ADR 0027 显式点控制)
        JsonNode deniedBefore = getJson("/api/bankFlows", cookie).path("data").path("rows");
        assertThat(deniedBefore.isNull() || deniedBefore.isMissingNode()).isTrue();

        // 不重登, 直接换绑角色为 admin → 下一请求立即放行
        rebindRole(userId, "admin");
        JsonNode allowed = getJson("/api/bankFlows", cookie).path("data").path("rows");
        assertThat(allowed.isArray()).isTrue();

        // 再次换回 employee → 下一请求立即重新拦除
        rebindRole(userId, "employee");
        JsonNode deniedAfter = getJson("/api/bankFlows", cookie).path("data").path("rows");
        assertThat(deniedAfter.isNull() || deniedAfter.isMissingNode()).isTrue();
    }

    @Test
    @DisplayName("holdersOf 批量查询与逐人 pointsOf 完全等价, 且角色变更后即时反映")
    void holdersOfMatchesPerUserPointsOfAndReflectsChangesImmediately() {
        long userId = insertUserWithRole("employee");
        String point = "system:user:create";

        List<Long> expectedBefore = bruteForceHolders(point);
        List<Long> actualBefore = userPointsSource.holdersOf(point);
        assertThat(actualBefore).isEqualTo(expectedBefore);
        assertThat(actualBefore).doesNotContain(userId);

        // 换绑 admin 后立即出现在 holdersOf 中
        rebindRole(userId, "admin");
        List<Long> actualAfter = userPointsSource.holdersOf(point);
        assertThat(actualAfter).isEqualTo(bruteForceHolders(point));
        assertThat(actualAfter).contains(userId);
    }

    @Test
    @DisplayName("请求内点集复用: 命中 RoleViewHolder, clear 后重新读库感知变更")
    void requestScopedPointsReuseAndClearPreventsStaleReads() {
        long userId = insertUserWithRole("employee");
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new LoginPrincipal(userId, USER, "权限热点测试", false), null));

        List<String> first = userPointsSource.pointsOf(userId);
        assertThat(RoleViewHolder.getPoints(userId)).isSameAs(first);

        // 模拟同请求内复用 (DB 已变但 holder 未清 → 仍返本请求快照)
        rebindRole(userId, "admin");
        assertThat(userPointsSource.pointsOf(userId)).isSameAs(first);

        // 请求结束 clear → 下一请求立即感知新角色权限
        RoleViewHolder.clear();
        List<String> nextRequest = userPointsSource.pointsOf(userId);
        assertThat(nextRequest).isNotEqualTo(first);
        assertThat(nextRequest).contains("system:user:create");
    }

    private List<Long> bruteForceHolders(String point) {
        List<Long> out = new ArrayList<>();
        for (SysUserEntity u : sysUserMapper.selectList(Wrappers.<SysUserEntity>lambdaQuery()
                .eq(SysUserEntity::getStatus, 0).orderByAsc(SysUserEntity::getId))) {
            RoleViewHolder.clear();
            if (userPointsSource.pointsOf(u.getId()).contains(point)) {
                out.add(u.getId());
            }
        }
        RoleViewHolder.clear();
        return out;
    }

    private void clearFixtures() {
        jdbc.update("delete from sys_user_role where user_id in (select id from sys_user where username = ?)", USER);
        jdbc.update("delete from sys_user where username = ?", USER);
    }

    private long insertUserWithRole(String roleKey) {
        SysUserEntity user = new SysUserEntity();
        user.setUsername(USER);
        user.setNickname("权限热点测试");
        user.setUserType(0);
        user.setStatus(0);
        user.setPassword(passwordEncoder.encode(PASS));
        user.setMustChangePassword(false);
        sysUserMapper.insert(user);
        rebindRole(user.getId(), roleKey);
        return user.getId();
    }

    private void rebindRole(long userId, String roleKey) {
        jdbc.update("delete from sys_user_role where user_id = ?", userId);
        jdbc.update("""
                insert into sys_user_role (user_id, role_id)
                select ?, id from sys_role where role_key = ?
                """, userId, roleKey);
    }

    private JsonNode getJson(String path, String cookie) {
        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.COOKIE, cookie);
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.GET,
                new HttpEntity<>(headers), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        try {
            return MAPPER.readTree(resp.getBody());
        } catch (Exception e) {
            throw new AssertionError("响应不是合法 JSON", e);
        }
    }
}
