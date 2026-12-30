package com.jc.oa;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 手动分配集成测试 (2026-10-22 手工流转「分配」方向正规化复活) —— 受限直写
 * POST /api/asset/issue。「闲置」且不在借才可分: 状态闸与申请单领用钩子同判据
 * (ISSUE.allowedFrom, 两路状态机不打架) + loanOf 在借拦截; 同事务落 kind=1 领用一行
 * (who=手填使用人, created_at=领用日期当日零点, dueOn/srcInst 恒空 —— 落了 dueOn 会被
 * loanOf 现算成租借在外)。非闲置拒 (AST-0031)/在借拒 (AST-0032)/使用人与日期闸
 * (AST-0033~0035)/权限闸 (无点 403) 一并钉在此。
 */
public class AssetIssueChainTest extends AssetTestSupport {

    private static final String ISSUE = "/api/asset/issue";

    private String codeOf(String body) {
        return read(postJson(ISSUE, body), "$.code", String.class);
    }

    /** 在借闲置造法 (直插三行): 领用带预计归还日期 (在借+在用) → 送修 → 修复 ——
     *  修复回「闲置」但在借不清 (loanOf 口径: 送修/修复/盘点不清, 修着也欠着) */
    private void seedIdleOnLoan(String assetCode) {
        jdbc.update("""
                insert into asset_log (asset_code, kind, who, note, operator_name, created_at, due_on) values
                (?, 1, '赵敏', '租借', '孙黎', TIMESTAMPTZ '2026-09-01 00:00:00', DATE '2026-12-31'),
                (?, 4, NULL, '送修', '孙黎', TIMESTAMPTZ '2026-09-10 00:00:00', NULL),
                (?, 5, NULL, '修复', '孙黎', TIMESTAMPTZ '2026-09-20 00:00:00', NULL)
                """, assetCode, assetCode, assetCode);
    }

    @Test
    void issueLogsIdleAssetWithBusinessDate() {
        loadV35();
        assertThat(codeOf("{\"assetCode\":\"01-04-2026-00001\",\"who\":\"钱大\",\"issueOn\":\"2026-10-20\","
                + "\"note\":\"配发项目部\"}")).isEqualTo("OK");
        // 领用一行: kind=1, who=手填使用人 (不匹配 sys_user, 导入持有人同轨), operator=登记会话人,
        // created_at=领用日期当日零点 (业务日期语义), dueOn/srcInst 恒空
        assertThat(jdbc.queryForMap(
                "select kind, who, note, operator_name, due_on::text as due, src_inst,"
                        + " created_at::date::text as biz_date from asset_log"
                        + " where asset_code = ? order by id desc limit 1",
                "01-04-2026-00001"))
                .containsEntry("kind", 1).containsEntry("who", "钱大")
                .containsEntry("note", "配发项目部").containsEntry("operator_name", SMOKE_NAME)
                .containsEntry("due", null).containsEntry("src_inst", null)
                .containsEntry("biz_date", "2026-10-20");
    }

    @Test
    void issueDefaultsDateToToday() {
        loadV35();
        assertThat(codeOf("{\"assetCode\":\"01-04-2026-00001\",\"who\":\"钱大\",\"issueOn\":\"\"}")).isEqualTo("OK");
        String today = jdbc.queryForObject("select current_date::text", String.class);
        assertThat(jdbc.queryForObject(
                "select created_at::date::text from asset_log where asset_code = '01-04-2026-00001'",
                String.class)).isEqualTo(today);
    }

    @Test
    void issueRefusedUnlessIdleAndNotOnLoan() {
        loadV35();
        // 在用 (ZC-2026-001 种子领用后无归还) 拒 AST-0031
        assertThat(codeOf("{\"assetCode\":\"ZC-2026-001\",\"who\":\"钱大\",\"issueOn\":\"\"}")).isEqualTo("AST-0031");
        // 闲置但在借 (借出→送修→修复回闲置, 在借不清) 拒 AST-0032
        seedIdleOnLoan("01-04-2026-00001");
        assertThat(codeOf("{\"assetCode\":\"01-04-2026-00001\",\"who\":\"钱大\",\"issueOn\":\"\"}")).isEqualTo("AST-0032");
        // 野编号照 AST-0006 指名
        assertThat(codeOf("{\"assetCode\":\"NO-SUCH\",\"who\":\"钱大\",\"issueOn\":\"\"}")).isEqualTo("AST-0006");
        // 拒绝零落账 (V35 种子 6 条 + 在借造行 3 条原样)
        assertThat(jdbc.queryForObject("select count(*) from asset_log", Long.class)).isEqualTo(9L);
    }

    @Test
    void issueValidatesWhoAndDate() {
        loadV35();
        assertThat(codeOf("{\"assetCode\":\"01-04-2026-00001\",\"who\":\" \",\"issueOn\":\"\"}")).isEqualTo("AST-0033");
        assertThat(codeOf("{\"assetCode\":\"01-04-2026-00001\",\"who\":\"" + "长".repeat(101) + "\",\"issueOn\":\"\"}"))
                .isEqualTo("AST-0034");
        assertThat(codeOf("{\"assetCode\":\"01-04-2026-00001\",\"who\":\"钱大\",\"issueOn\":\"10月20日\"}"))
                .isEqualTo("AST-0035");
        // 全拒后放行一支: V35 种子 6 条 + 落账恰一行
        assertThat(codeOf("{\"assetCode\":\"01-04-2026-00001\",\"who\":\"钱大\",\"issueOn\":\"\"}")).isEqualTo("OK");
        assertThat(jdbc.queryForObject("select count(*) from asset_log", Long.class)).isEqualTo(7L);
    }

    @Test
    void issueGatedByIssuePoint() {
        loadV35();
        // business 载体无 asset.issue (V80 授权先只 admin): 403 + AUTH-403
        String bizCookie = login(asUserWithRole("asset_issue_biz", "资产分配·商务", "business"));
        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.COOKIE, bizCookie);
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<String> denied = rest.exchange(ISSUE, HttpMethod.POST,
                new HttpEntity<>("{\"assetCode\":\"01-04-2026-00001\",\"who\":\"钱大\",\"issueOn\":\"\"}"
                        .getBytes(StandardCharsets.UTF_8), headers), String.class);
        assertThat(denied.getStatusCode().value()).isEqualTo(403);
        assertThat(denied.getBody()).contains("AUTH-403");
        // admin 会话 (夹具 SMOKE_USER) 有点 → 过闸走状态机 (闲置 OK)
        assertThat(codeOf("{\"assetCode\":\"01-04-2026-00001\",\"who\":\"钱大\",\"issueOn\":\"\"}")).isEqualTo("OK");
    }

    /** 现建账号并挂预置角色 (AssetRepairCloseChainTest 同款, 测试库只跑 Flyway 角色恒在) */
    private String asUserWithRole(String username, String nickname, String roleKey) {
        List<Long> ids = jdbc.queryForList("select id from sys_user where username = ?", Long.class, username);
        if (ids.isEmpty()) {
            jdbc.update("""
                    insert into sys_user (username, nickname, user_type, status, password,
                        must_change_password, created_at, updated_at, deleted)
                    values (?, ?, 0, 0, ?, false, now(), now(), false)
                    """, username, nickname, passwordEncoder.encode("AssetIssue123"));
        }
        Long roleId = jdbc.queryForObject("select id from sys_role where role_key = ?", Long.class, roleKey);
        Long userId = jdbc.queryForObject("select id from sys_user where username = ?", Long.class, username);
        jdbc.update("delete from sys_user_role where user_id = ?", userId);
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?)", userId, roleId);
        return username;
    }

    private String login(String username) {
        return loginSession(username, "AssetIssue123");
    }
}
