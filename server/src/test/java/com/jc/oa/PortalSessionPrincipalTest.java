package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 门户会话主体回归钉 (2026-10-20 门户激活登录修复刀):
 * 雷A 长昵称链 —— LoginPrincipal 未实现 Principal 时 getName() 退化 toString() 全串
 * (长昵称形状 >100 字符), 激活末步 sessionService.establish 写
 * spring_session.principal_name varchar(100) 爆列 → @Transactional 全回滚 (激活 500);
 * 雷B 重置链 —— 门户账号 = s00xx, sysadmin 重置后门户登录须走 mustChange 改密闸解锁。
 */
@Tag("data-safety")
public class PortalSessionPrincipalTest extends SupplierTestSupport {

    private static final String PWD = "Portal123";
    private static final String LONG_NAME = "马尼拉 BPO Data Services Inc.";

    @Test
    void longNicknameActivateAndLoginSurviveSessionPrincipal() {
        // 雷A (S-0007 激活 500): 该昵称形状使 LoginPrincipal.toString() 超 100 字符,
        // 未根修时本用例在 activate 即爆 value too long for character varying(100)
        Map<String, Object> invited = invite(LONG_NAME);
        String account = (String) invited.get("account");
        var act = rest.postForEntity("/api/portal/activate", Map.of(
                "token", invited.get("token"), "password", PWD), String.class);
        assertThat(act.getStatusCode().value()).as("长昵称激活不再爆 principal_name 列")
                .isEqualTo(200);
        // 直改 status=0 模拟商务已确认的启用档登录 (2026-11-12 起待完善档 login 也放行, 本行照旧钉启用档路径)
        jdbc.update("update sup_supplier set status = 0 where name = ?", LONG_NAME);
        var login = rest.postForEntity("/api/portal/login",
                Map.of("account", account, "password", PWD), String.class);
        assertThat(login.getStatusCode().value()).as("长昵称账号门户登录 200").isEqualTo(200);
        // 会话行 principal_name = 账号名 (短), 不再吃 toString() 全串
        Integer hits = jdbc.queryForObject(
                "select count(*) from spring_session where principal_name = ?", Integer.class, account);
        assertThat(hits).as("spring_session.principal_name 恒为短账号名").isGreaterThanOrEqualTo(1);
    }

    @Test
    void sysadminResetThenPortalLoginMustChangeThenPasswordUnlocks() {
        // 雷B 口径钉 (2026-10-20 cruz 案): 门户账号 = s00xx 夹具账号 (cruz 等主站演示号非 s00xx
        // 形状, 门户登录必报 SUP-0008, 不在此重复钉); 管理员重置后门户新密码可登且须先改密
        Map<String, Object> invited = invite("门户重置档甲");
        String account = (String) invited.get("account");
        postAnon("/api/portal/activate", Map.of("token", invited.get("token"), "password", PWD));
        jdbc.update("update sup_supplier set status = 0 where name = '门户重置档甲'");
        // 走 sysadmin 重置端点 (与 SysadminUserWriteTest 同轨): 恒置 must_change + 解锁清计数
        Integer userId = jdbc.queryForObject(
                "select id from sys_user where username = ?", Integer.class, account);
        post("/api/sysadmin/user-reset-password", Map.of("id", userId, "newPassword", "Reset456"));
        // 门户登录新密码 → 200 且会话如实携带 mustChangePassword=true
        var login = rest.postForEntity("/api/portal/login",
                Map.of("account", account, "password", "Reset456"), String.class);
        assertThat(login.getStatusCode().value()).isEqualTo(200);
        assertThat(login.getBody()).contains("\"mustChangePassword\":true");
        // 改密 (白名单端点) 解锁 → 再 login 新密码 200
        HttpHeaders session = new HttpHeaders();
        session.put(HttpHeaders.COOKIE, List.of(sessionCookie(login.getHeaders())));
        var changed = rest.postForEntity("/api/auth/password",
                new HttpEntity<>(Map.of("oldPassword", "Reset456", "newPassword", "Portal789"),
                        session), String.class);
        assertThat(changed.getBody()).contains("\"code\":\"OK\"");
        var again = rest.postForEntity("/api/portal/login",
                Map.of("account", account, "password", "Portal789"), String.class);
        assertThat(again.getStatusCode().value()).as("改密后新密码登录 200").isEqualTo(200);
    }
}
