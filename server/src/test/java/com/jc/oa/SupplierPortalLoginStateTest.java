package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 门户登录子状态 (2026-11-07 待拍板清账 B6b 拍板; 2026-11-12 放行待完善续填): 密码验对之后才按
 * 档案 / 账号子状态分流 —— 待完善无待审单 (从未提交 / 已被驳回) 放行进门户续填 (曾用 SUP-0020 拦,
 * 随刀退役)、待完善且已提交待商务确认 SUP-0021、停用档或账号停用 SUP-0022; 错密码 / 账号不存在 /
 * 非门户账号仍统一 SUP-0008 (防账号枚举)。失败计数口径钉在 PortalLoginLockTest (验对即清零)。
 */
@Tag("data-safety")
class SupplierPortalLoginStateTest extends SupplierTestSupport {

    private static final String PWD = "Portal123";

    @Test
    @DisplayName("待完善 + 未提交 → 放行登录进门户续填 (2026-11-12); 同档错密码仍 SUP-0008 不漏状态")
    void pendingWithoutSubmissionLogsIn() {
        String account = activated("登录态档甲")[1];
        assertThat(code(login(account, PWD))).as("待完善无单放行").isEqualTo("OK");
        assertThat(code(login(account, "wrong"))).isEqualTo("SUP-0008");
        assertThat(code(login("nosuch_portal_acct", PWD))).isEqualTo("SUP-0008");
    }

    @Test
    @DisplayName("待完善 + 已提交待商务确认 → SUP-0021; 商务驳回后 → 放行重登改资料; 再确认后登录成功")
    @SuppressWarnings("unchecked")
    void submittedThenRejectedThenConfirmed() {
        String[] s = activated("登录态档乙");
        // 首填单由冒烟管理员会话代提 (写闸 admin 基线恒通; 供应商会话直提的写闸链路由 SupplierPortalTest 钉)
        post("/api/supplier/change-submit", profileBody(s[0], "登录态档乙"));
        String body = login(s[1], PWD);
        assertThat(code(body)).isEqualTo("SUP-0021");
        assertThat(read(body, "$.message", String.class)).isEqualTo("资料已提交，正在等待商务确认，确认后即可登录");
        String first = (String) ((Map<String, Object>) ((List<?>) supplierRow(s[0]).get("changeReqs")).get(0)).get("id");
        post("/api/supplier/change-review", Map.of("id", s[0], "req", first, "action", "reject", "reason", "执照照片看不清"));
        assertThat(code(login(s[1], PWD))).as("驳回后无待审单, 放行重登改后重提 (2026-11-12)").isEqualTo("OK");
        post("/api/supplier/change-submit", profileBody(s[0], "登录态档乙"));
        String second = (String) ((Map<String, Object>) ((List<?>) supplierRow(s[0]).get("changeReqs")).get(0)).get("id");
        assertThat(code(login(s[1], PWD))).as("重提后又有待审单, 回到 SUP-0021").isEqualTo("SUP-0021");
        post("/api/supplier/change-review", Map.of("id", s[0], "req", second, "action", "confirm"));
        assertThat(code(login(s[1], PWD))).isEqualTo("OK");
    }

    @Test
    @DisplayName("停用档 / 门户账号停用 → SUP-0022 (账号停用优先于待完善); 两者都启用 → 登录成功")
    void disabledArchiveOrAccountIsSup0022() {
        String account = activated("登录态档丙")[1];
        jdbc.update("update sys_user set status = 1 where username = ?", account);
        assertThat(code(login(account, PWD))).as("待完善档 + 账号停用").isEqualTo("SUP-0022");
        jdbc.update("update sup_supplier set status = 1 where name = '登录态档丙'");
        jdbc.update("update sys_user set status = 0 where username = ?", account);
        String body = login(account, PWD);
        assertThat(code(body)).as("停用档 + 账号启用").isEqualTo("SUP-0022");
        assertThat(read(body, "$.message", String.class)).isEqualTo("账号已停用，请联系对接商务");
        jdbc.update("update sup_supplier set status = 0 where name = '登录态档丙'");
        assertThat(code(login(account, PWD))).isEqualTo("OK");
    }

    // ---------------------------------------------------------------- 夹具

    /** 邀约 + 自设密码激活 (档案停在待供应商完善), 返回 [档案编号 S-00xx, 门户账号 s00xx] */
    private String[] activated(String name) {
        Map<String, Object> invited = invite(name);
        postAnon("/api/portal/activate", Map.of("token", invited.get("token"), "password", PWD));
        return new String[] {(String) invited.get("id"), (String) invited.get("account")};
    }

    private String login(String account, String password) {
        return postAnon("/api/portal/login", Map.of("account", account, "password", password));
    }
}
