package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 门户三端点测试 (D-sup 契约 §2, 范围裁定随本域落地) —— invite-info token 三态、
 * activate 自设密码开号 (2026-10-16 BP2 B 案: 不建单不通知)、portal login BCrypt 会话;
 * SUP-0003 token 失效三态统一、SUP-0008 错密码/无账号防枚举 (密码验对后的子状态分流
 * SUP-0021/0022 与待完善放行逐态用例在 SupplierPortalLoginStateTest)。
 */
@Tag("data-safety")
public class SupplierPortalTest extends SupplierTestSupport {

    @Test
    void inviteInfoReportsTokenState() {
        Map<String, Object> invited = invite("门户档甲");
        String token = (String) invited.get("token");
        // valid 态: 匿名可调, 返回档案名+账号, 不吐密码; 账号未建 activated=false
        Map<String, Object> info = read(getAnon("/api/portal/invite-info?token=" + token),
                "$.data", Map.class);
        assertThat(info).containsEntry("supplierName", "门户档甲")
                .containsEntry("account", invited.get("account")).containsEntry("state", "valid")
                .containsEntry("activated", false);
        assertThat(info.toString()).doesNotContain("password");
        // used 态: 激活消费后
        postAnon("/api/portal/activate", Map.of("token", token, "password", "Portal123"));
        Map<String, Object> used = read(getAnon("/api/portal/invite-info?token=" + token),
                "$.data", Map.class);
        assertThat(used).containsEntry("state", "used");
        // B0-①: 已激活账号重发新链接 → state 回 valid 且 activated=true (链接语义=重置密码, 文案跟随)
        Map<String, Object> resent = read(post("/api/supplier/resend-invite",
                Map.of("id", invited.get("id"))), "$.data", Map.class);
        Map<String, Object> reinfo = read(getAnon("/api/portal/invite-info?token=" + resent.get("token")),
                "$.data", Map.class);
        assertThat(reinfo).containsEntry("state", "valid").containsEntry("activated", true);
    }

    @Test
    void expiredTokenReportsExpiredAndActivateIsSup0003() {
        insertSupplier(930, "门户档乙", 2);
        String stale = insertInvite(930, "expiredtoken0001", -60);
        // 落地页探测: 过期 → state=expired (HTTP 恒 200, 三态之一, 契约 §2 invite-info 行)
        Map<String, Object> info = read(getAnon("/api/portal/invite-info?token=" + stale),
                "$.data", Map.class);
        assertThat(info).containsEntry("state", "expired");
        // 激活用过期 token → SUP-0003 (过期/已用/不存在 三态统一)
        assertThat(code(postAnon("/api/portal/activate",
                Map.of("token", stale, "password", "Portal123")))).isEqualTo("SUP-0003");
        assertThat(code(postAnon("/api/portal/activate",
                Map.of("token", "nosuchtoken0000000000000000000", "password", "Portal123"))))
                .isEqualTo("SUP-0003");
    }

    @Test
    void activateCreatesAccountWithoutReqAndConsumesToken() {
        Map<String, Object> invited = invite("门户档丙");
        String sid = (String) invited.get("id");
        Map<String, Object> data = read(postAnon("/api/portal/activate", Map.of(
                "token", invited.get("token"), "password", "Portal123")), "$.data", Map.class);
        assertThat(data).containsEntry("account", invited.get("account"))
                .containsEntry("supplierName", "门户档丙");
        // 2026-10-16 BP2 B 案翻案: 激活不建单, 开闸行并入首填单 —— sup_change_req 不落行,
        // 主档保持待完善 (商务从列表页可见, 行动闸 = 资料页首填 /change-submit 的确认)
        Map<String, Object> row = supplierRow(sid);
        assertThat(row).containsEntry("status", "待供应商完善");
        assertThat((List<?>) row.get("changeReqs")).isEmpty();
        // s00xx 账号落库 (BCrypt 密文, 非明文)
        String account = (String) invited.get("account");
        String stored = jdbc.queryForObject(
                "select password from sys_user where username = ?", String.class, account);
        assertThat(stored).startsWith("$2").doesNotContain("Portal123");
        // BP3: 建号即挂 supplier 角色 (写闸 act:supplier.selfEdit 的点集来源)
        Integer binds = jdbc.queryForObject("""
                select count(*) from sys_user_role ur
                join sys_user u on u.id = ur.user_id
                join sys_role r on r.id = ur.role_id
                where u.username = ? and r.role_key = 'supplier'
                """, Integer.class, account);
        assertThat(binds).isEqualTo(1);
        // token 重放 → SUP-0003
        assertThat(code(postAnon("/api/portal/activate", Map.of(
                "token", invited.get("token"), "password", "Portal123")))).isEqualTo("SUP-0003");
    }

    @Test
    void portalLoginFullChainFromActivateToSession() {
        Map<String, Object> invited = invite("门户档丁");
        String sid = (String) invited.get("id");
        // 激活建号挂 supplier 角色 (BP3), 响应即带门户会话
        var act = rest.postForEntity("/api/portal/activate", Map.of(
                "token", invited.get("token"), "password", "Portal123"), String.class);
        assertThat(act.getStatusCode().value()).isEqualTo(200);
        String portalCookie = sessionCookie(act.getHeaders());
        String account = (String) invited.get("account");
        // 待完善账号登录 → 放行 (2026-11-12 续填刀; 改前 B6b 是 SUP-0020, 再往前 SUP-0008)
        assertThat(code(postAnon("/api/portal/login",
                Map.of("account", account, "password", "Portal123")))).isEqualTo("OK");
        // 2026-10-16 BP2 B 案: 激活不建单 —— 开闸行由首填 /change-submit 承载 (壳档 diff 恒含
        // 开闸状态行, BP1 后放行单保留), 这张首填单就是商务的行动闸。
        // 测试库只跑 Flyway, supplier 角色无 sys_field_data 载体点 (dev 由 seed auth.sql 灌),
        // 照 WriteGateIntegrationTest.seedRoleCarrier 同构补灌 (夹具单源 SupplierTestSupport), 才能钉真实链路
        seedSupplierSelfEdit();
        // BP3 收口: 首填走激活建立的供应商会话直提 —— 账号挂 supplier 角色带 act:supplier.selfEdit
        // 点过写闸 (BP2 时零角色被拒 AUTH-403, 曾以商务会话代提, 本行即权限洞修复的验收主证)
        postAs(portalCookie, "/api/supplier/change-submit", profileBody(sid, "门户档丁"));
        Map<String, Object> firstReq = (Map<String, Object>) ((List<?>)
                supplierRow(sid).get("changeReqs")).get(0);
        String reqCode = (String) firstReq.get("id");
        // 首填单 fields 携带开闸状态行 (待供应商完善 → 启用)
        assertThat(firstReq.get("fields").toString()).contains("status");
        // 商务确认首填单 → 资料生效+置启用 → 门户登录成功 (Set-Cookie 会话)
        post("/api/supplier/change-review", Map.of("id", sid, "req", reqCode, "action", "confirm"));
        var resp = rest.postForEntity("/api/portal/login",
                Map.of("account", account, "password", "Portal123"), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        assertThat(resp.getBody()).contains("\"code\":\"OK\"");
        assertThat(resp.getHeaders().get("Set-Cookie")).isNotEmpty();
        // 错密码 / 不存在账号 → 统一 SUP-0008 (防状态枚举)
        assertThat(code(postAnon("/api/portal/login", Map.of("account", account, "password", "wrong")))).isEqualTo("SUP-0008");
        assertThat(code(postAnon("/api/portal/login", Map.of("account", "s9999", "password", "whatever")))).isEqualTo("SUP-0008");
    }

    @Test
    void reactivateKeepsSingleRoleBinding() {
        // 重发邀约 → 重激活 (复用旧账号改密): 绑定幂等补挂, 缺失才插 ——
        // BP2 前激活的无角色存量账号重走激活链即自愈, 不重复插行 (uk_sys_user_role 兜底)
        Map<String, Object> invited = invite("门户档己");
        String account = (String) invited.get("account");
        postAnon("/api/portal/activate", Map.of(
                "token", invited.get("token"), "password", "Portal123"));
        Map<String, Object> resent = read(post("/api/supplier/resend-invite",
                Map.of("id", invited.get("id"))), "$.data", Map.class);
        postAnon("/api/portal/activate", Map.of(
                "token", resent.get("token"), "password", "Portal456"));
        Integer binds = jdbc.queryForObject("""
                select count(*) from sys_user_role ur
                join sys_user u on u.id = ur.user_id
                join sys_role r on r.id = ur.role_id
                where u.username = ? and r.role_key = 'supplier'
                """, Integer.class, account);
        assertThat(binds).isEqualTo(1);
    }

    @Test
    void activateEstablishesSessionForSuppliers() {
        // 激活即登录 (D-portal 联调补): 激活响应带 Set-Cookie, 同客户端读端点可读 ——
        // 2026-11-12 起待完善无单档 login 也放行 (激活与登录两条道都能建立会话);
        // 已提交待审核仍被 SUP-0021 挡在 login 之外 (SupplierPortalLoginStateTest 钉)
        Map<String, Object> invited = invite("门户档戊");
        String sid = (String) invited.get("id");
        var resp = rest.postForEntity("/api/portal/activate", Map.of(
                "token", invited.get("token"), "password", "Portal123"), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        List<String> setCookies = resp.getHeaders().get(HttpHeaders.SET_COOKIE);
        assertThat(setCookies).as("activate 应建立后端会话").isNotEmpty();
        HttpHeaders session = new HttpHeaders();
        session.put(HttpHeaders.COOKIE, List.of(setCookies.get(0).split(";", 2)[0]));
        // 同客户端带会话调读端点: 200 且 suppliers 行含本档 (资料页首填的数据前提)
        var boot = rest.exchange("/api/suppliers", HttpMethod.GET,
                new HttpEntity<>(Map.of(), session), String.class);
        assertThat(boot.getStatusCode().value()).isEqualTo(200);
        assertThat(boot.getBody()).contains(sid);
    }

    @Test
    void portalLoginHonorsMustChangeThenPasswordUnlocks() {
        // F7/T-915 回归: 管理员重置 (must_change=true) 后门户登录须先改密 —— login 会话如实携带
        // mustChangePassword (PortalLoginView 下发实值), 全局 filter 拦业务接口, /api/auth/password 解锁
        Map<String, Object> invited = invite("门户档庚");
        String account = (String) invited.get("account");
        // 先激活建号 (自设 Portal123, upsert 新号分支 mustChange=false), 再模拟商务已确认启用+重置置位
        postAnon("/api/portal/activate", Map.of("token", invited.get("token"), "password", "Portal123"));
        jdbc.update("update sup_supplier set status = 0 where name = '门户档庚'");
        jdbc.update("update sys_user set must_change_password = true where username = ?", account);
        var resp = rest.postForEntity("/api/portal/login",
                Map.of("account", account, "password", "Portal123"), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        assertThat(resp.getBody()).contains("\"mustChangePassword\":true");
        HttpHeaders session = new HttpHeaders();
        session.put(HttpHeaders.COOKIE, List.of(sessionCookie(resp.getHeaders())));
        // mustChange 会话打业务接口 → 403 + 固定文案 (与主站同款 filter)
        var denied = rest.exchange("/api/suppliers", HttpMethod.GET,
                new HttpEntity<>(Map.of(), session), String.class);
        assertThat(denied.getStatusCode().value()).isEqualTo(403);
        assertThat(denied.getBody()).contains("请先修改初始密码");
        // 改密 (白名单端点) → 200, 同会话刷新主体解除限制 (session id 不变, 不重发 Set-Cookie)
        var changed = rest.postForEntity("/api/auth/password",
                sessionBody(session, Map.of("oldPassword", "Portal123", "newPassword", "Portal456")),
                String.class);
        assertThat(changed.getBody()).contains("\"code\":\"OK\"");
        var ok = rest.exchange("/api/suppliers", HttpMethod.GET,
                new HttpEntity<>(Map.of(), session), String.class);
        assertThat(ok.getStatusCode().value()).isEqualTo(200);
    }

    @Test
    void reloginWithStaleMustChangeSessionIsNotBlocked() {
        // kasim 2026-10-18 实测死锁回归: 门户登录会建立会话, mustChange=true 时前端只切改密卡不进页,
        // 会话留在浏览器; 用户下次重登带着旧会话 Cookie 打 /api/portal/login —— 该端点是认证前置
        // 匿名端点, 不得被改密闸拦 (否则登录接口自身 403, 清 Cookie 才能解)
        Map<String, Object> invited = invite("门户档壬");
        String account = (String) invited.get("account");
        // 先激活建号 (自设 Portal123, mustChange=false), 再模拟商务已确认启用+重置置位, 照 F7/T-915 夹具
        postAnon("/api/portal/activate", Map.of("token", invited.get("token"), "password", "Portal123"));
        jdbc.update("update sup_supplier set status = 0 where name = '门户档壬'");
        jdbc.update("update sys_user set must_change_password = true where username = ?", account);
        var first = rest.postForEntity("/api/portal/login",
                Map.of("account", account, "password", "Portal123"), String.class);
        assertThat(first.getStatusCode().value()).isEqualTo(200);
        assertThat(first.getBody()).contains("\"mustChangePassword\":true");
        HttpHeaders session = new HttpHeaders();
        session.put(HttpHeaders.COOKIE, List.of(sessionCookie(first.getHeaders())));
        // 带旧 mustChange 会话重打登录端点 → 200 且仍报 mustChangePassword=true (不被 403 拦)
        var relogin = rest.exchange("/api/portal/login", HttpMethod.POST,
                sessionBody(session, Map.of("account", account, "password", "Portal123")), String.class);
        assertThat(relogin.getStatusCode().value()).isEqualTo(200);
        assertThat(relogin.getBody()).contains("\"mustChangePassword\":true");
    }

    @Test
    void activateAfterResetClearsMustChange() {
        // 商务重置残留 must_change → 重发邀约 → 门户自设新密码即视为完成改密 (T-915 口径):
        // 激活会话不被拦, 库内标志清零
        Map<String, Object> invited = invite("门户档辛");
        String account = (String) invited.get("account");
        jdbc.update("update sys_user set must_change_password = true where username = ?", account);
        Map<String, Object> resent = read(post("/api/supplier/resend-invite",
                Map.of("id", invited.get("id"))), "$.data", Map.class);
        var resp = rest.postForEntity("/api/portal/activate", Map.of(
                "token", resent.get("token"), "password", "Portal789"), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        Boolean flag = jdbc.queryForObject(
                "select must_change_password from sys_user where username = ?", Boolean.class, account);
        assertThat(flag).isFalse();
        HttpHeaders session = new HttpHeaders();
        session.put(HttpHeaders.COOKIE, List.of(sessionCookie(resp.getHeaders())));
        assertThat(rest.exchange("/api/suppliers", HttpMethod.GET,
                new HttpEntity<>(Map.of(), session), String.class).getStatusCode().value()).isEqualTo(200);
    }

    private static HttpEntity<Map<String, Object>> sessionBody(HttpHeaders session, Map<String, Object> body) {
        return new HttpEntity<>(body, session);
    }
}
