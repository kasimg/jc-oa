package com.jc.oa;

import com.jc.oa.wecom.WecomConstants;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 企微客户群群发真 HTTP 行为 (任务计划-企微群发API §3.1 ✗5/✗7 + 任务计划-企微群列表API §3.1):
 * 匿名 401 / 无点角色 403 fail-closed / admin 基线恒通 / 授点角色过闸 (若依 perms 轨, 顺带钉
 * V296 目录行真落库) / 未配置折 WECOM-0001 明确报错 / 入参闸 COMMON-0001 / 超长 WECOM-0004;
 * 群列表端点与刷新群列表端点同权限点、同过闸后 WECOM-0001。
 *
 * <p>测试环境不配 WECOM_CORP_ID/WECOM_SECRET (真值只在目标机 server/dev-env.local), 故过闸后
 * 的出口恒是 WECOM-0001 —— 用它判「闸过了没」, 零真外呼。共享基类上下文已统一钉双空
 * (OaIntegrationTest @SpringBootTest properties, dev 机 dev-env.local 含真值也不外呼, 不依赖环境)。</p>
 */
public class WecomBroadcastIntegrationTest extends OaIntegrationTest {

    private static final String PASSWORD = "Wecom123";
    private static final String BROADCAST = "/api/wecom/broadcast";
    private static final String RESULT = "/api/wecom/broadcast/result";
    private static final String GROUPS = "/api/wecom/groups";
    private static final String REFRESH = "/api/wecom/groups/refresh";
    private static final String CHAT = "wrOgQCLAAAx";

    private String bizCookie;

    @BeforeEach
    void setUp() {
        // 每次重置授点轨: 无点例与授点例互不串味 (也防残留污染后跑的类)
        revokePoint();
        ensureUser("wecom_adm", "群发管理员", PASSWORD);
        grantAdminRole("wecom_adm");
        Long bizId = ensureUser("wecom_biz", "群发无点账号", PASSWORD);
        jdbc.update("delete from sys_user_role where user_id = ?", bizId);
        jdbc.update("""
                insert into sys_user_role (user_id, role_id)
                select ?, r.id from sys_role r where r.role_key = 'business'
                """, bizId);
        bizCookie = loginSession("wecom_biz", PASSWORD);
        authSession("wecom_adm", PASSWORD);
    }

    @AfterEach
    void tearDown() {
        revokePoint();
    }

    @Test
    @DisplayName("V296 目录行: act:wecom.broadcast 挂 page:sysadmin 名下, menu_type=2 按钮行 + visible=1 隐藏")
    void pointRowLandsUnderSysadminPage() {
        Map<String, Object> row = jdbc.queryForMap("""
                select m.menu_type, m.visible, p.perms as parent_perms
                  from sys_menu m join sys_menu p on p.id = m.parent_id
                 where m.perms = 'act:wecom.broadcast'
                """);
        assertThat(((Number) row.get("menu_type")).intValue()).isEqualTo(2);
        assertThat(((Number) row.get("visible")).intValue()).isEqualTo(1);
        assertThat(row.get("parent_perms")).isEqualTo("page:sysadmin");
    }

    @Test
    @DisplayName("✗7 匿名调四端点 → 401 (security 链拒, 不进 controller)")
    void anonymousIsUnauthorized() {
        assertThat(call(null, BROADCAST, body("今日日报")).getStatusCode().value()).isEqualTo(401);
        assertThat(call(null, RESULT, Map.of("msgid", "M")).getStatusCode().value()).isEqualTo(401);
        assertThat(call(null, GROUPS, Map.of()).getStatusCode().value()).isEqualTo(401);
        assertThat(call(null, REFRESH, Map.of()).getStatusCode().value()).isEqualTo(401);
    }

    @Test
    @DisplayName("✗7 登录但无该点 (business 载体无点) → 403 + AUTH-403 (写闸 fail-closed)")
    void roleWithoutPointIsDenied() {
        ResponseEntity<String> denied = call(bizCookie, BROADCAST, body("今日日报"));
        assertThat(denied.getStatusCode().value()).isEqualTo(403);
        assertThat(denied.getBody()).contains("AUTH-403");
        ResponseEntity<String> deniedResult = call(bizCookie, RESULT, Map.of("msgid", "M"));
        assertThat(deniedResult.getStatusCode().value()).isEqualTo(403);
        assertThat(deniedResult.getBody()).contains("AUTH-403");
        ResponseEntity<String> deniedGroups = call(bizCookie, GROUPS, Map.of());
        assertThat(deniedGroups.getStatusCode().value()).isEqualTo(403);
        assertThat(deniedGroups.getBody()).contains("AUTH-403");
        ResponseEntity<String> deniedRefresh = call(bizCookie, REFRESH, Map.of());
        assertThat(deniedRefresh.getStatusCode().value()).isEqualTo(403);
        assertThat(deniedRefresh.getBody()).contains("AUTH-403");
    }

    @Test
    @DisplayName("admin 基线恒通: 四端点过闸, 未配置折 WECOM-0001 (不静默不 500)")
    void adminPassesGateAndUnconfiguredFolds() {
        assertThat(code(post(BROADCAST, body("今日日报")))).isEqualTo("WECOM-0001");
        assertThat(code(post(RESULT, Map.of("msgid", "M")))).isEqualTo("WECOM-0001");
        assertThat(code(post(GROUPS, Map.of()))).isEqualTo("WECOM-0001");
        assertThat(code(post(REFRESH, Map.of()))).isEqualTo("WECOM-0001");
    }

    @Test
    @DisplayName("授点角色过闸: sys_role_menu 挂上 V296 目录行后, 无点账号四端点均放行 (若依 perms 轨)")
    void grantedPointPassesGate() {
        jdbc.update("""
                insert into sys_role_menu (role_id, menu_id)
                select r.id, m.id from sys_role r, sys_menu m
                 where r.role_key = 'business' and m.perms = 'act:wecom.broadcast'
                on conflict (role_id, menu_id) do nothing
                """);
        bizCookie = loginSession("wecom_biz", PASSWORD);
        assertThat(call(bizCookie, BROADCAST, body("今日日报")).getStatusCode().value()).isEqualTo(200);
        assertThat(code(call(bizCookie, BROADCAST, body("今日日报")).getBody())).isEqualTo("WECOM-0001");
        assertThat(code(call(bizCookie, RESULT, Map.of("msgid", "M")).getBody())).isEqualTo("WECOM-0001");
        assertThat(code(call(bizCookie, GROUPS, Map.of()).getBody())).isEqualTo("WECOM-0001");
        assertThat(code(call(bizCookie, REFRESH, Map.of()).getBody())).isEqualTo("WECOM-0001");
    }

    @Test
    @DisplayName("✗1/✗3/✗4 入参闸: 内容空 / 群列表空 / 发送人空 / msgid 空 → COMMON-0001 (不调企微)")
    void blankFieldsFoldToValidationCode() {
        assertThat(code(post(BROADCAST, body(" ")))).isEqualTo("COMMON-0001");
        assertThat(code(post(BROADCAST, Map.of("chatIdList", List.of(), "sender", "owner1",
                "content", "今日日报")))).isEqualTo("COMMON-0001");
        assertThat(code(post(BROADCAST, Map.of("chatIdList", List.of(CHAT), "sender", "",
                "content", "今日日报")))).isEqualTo("COMMON-0001");
        assertThat(code(post(RESULT, Map.of("msgid", "")))).isEqualTo("COMMON-0001");
    }

    @Test
    @DisplayName("✗3 群数超 2000 → COMMON-0001 (@Size 上限闸)")
    void tooManyChatsFoldToValidationCode() {
        List<String> tooMany = IntStream.rangeClosed(0, WecomConstants.CHAT_ID_MAX)
                .mapToObj(i -> "wr" + i).toList();
        assertThat(code(post(BROADCAST, Map.of("chatIdList", tooMany, "sender", "owner1",
                "content", "今日日报")))).isEqualTo("COMMON-0001");
    }

    @Test
    @DisplayName("✗2 内容超 4000 字节 → WECOM-0004 (校验先于通道, 未配置也不掩盖超长)")
    void tooLongContentFoldsToWecom0004() {
        assertThat(code(post(BROADCAST, body("a".repeat(WecomConstants.CONTENT_MAX_BYTES + 1)))))
                .isEqualTo("WECOM-0004");
        assertThat(code(post(BROADCAST, body("a".repeat(WecomConstants.CONTENT_MAX_BYTES)))))
                .isEqualTo("WECOM-0001");
    }

    // ---------- 夹具 ----------

    private static Map<String, Object> body(String content) {
        return Map.of("chatIdList", List.of(CHAT), "sender", "owner1", "content", content);
    }

    /** 显式会话请求 (401/403 例要看状态码, 基类 post 恒断言 200 故不走它); session 空 = 匿名 */
    private ResponseEntity<String> call(String session, String path, Object body) {
        HttpEntity<Object> entity = session == null ? new HttpEntity<>(body)
                : new HttpEntity<>(body, cookieHeader(session));
        return rest.exchange(path, HttpMethod.POST, entity, String.class);
    }

    private void revokePoint() {
        jdbc.update("""
                delete from sys_role_menu
                 where menu_id in (select id from sys_menu where perms = 'act:wecom.broadcast')
                """);
    }
}