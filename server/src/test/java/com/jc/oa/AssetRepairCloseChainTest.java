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
 * 维修闭环集成测试 (契约 asset.md §5) —— 受限登记修复 POST /api/asset/repairClose
 * (2026-10-20 手工流转收口: /api/asset/flow 退役, 本端点是维修闭环唯一手工入口)。
 * 「维修中」才可修: 同事务落 kind=5 修复流转一行 (who/operator=登记会话人) + 该 asset_code
 * 全部在修维修记录置 已完成+done_on=登记日; 前置维修行/送修流转用 jdbc 直插造。
 * 静默幂等腿 (无维修单行不炸)、非维修中拒 (AST-0026)、权限闸 (无点 403) 与 bootstrap
 * assetRepairs 第四键形状/排序一并钉在此。
 */
public class AssetRepairCloseChainTest extends AssetTestSupport {

    private static final String REPAIR_CLOSE = "/api/asset/repairClose";

    /** 直插四行前置: AS0001 两条在修 + 一条已完成历史行; ZC-2026-002 一条在修 (不牵连对照) */
    private void seedRepairs() {
        jdbc.update("""
                insert into asset_repair (asset_code, sent_at, vendor, fee, state, done_on, note, src_inst) values
                ('AS0001', DATE '2026-09-10', '荣耀售后', 280.50, '维修中', NULL, '键盘更换', 'FA-ASSET-REPAIR-26101101'),
                ('AS0001', DATE '2026-09-20', '荣耀售后', 120.00, '维修中', NULL, '触控板', 'FA-ASSET-REPAIR-26101102'),
                ('AS0001', DATE '2026-08-01', '荣耀售后', 99.00, '已完成', DATE '2026-08-15', '历史维修', 'FA-ASSET-REPAIR-26080101'),
                ('ZC-2026-002', DATE '2026-09-25', '戴尔售后', NULL, '维修中', NULL, '主板', 'FA-ASSET-REPAIR-26092501')
                """);
    }

    /** 送修流转直插 (把资产推进「维修中」—— 手工流转端点已退役, 日志直插造状态) */
    private void seedRepairing(String assetCode) {
        jdbc.update("""
                insert into asset_log (asset_code, kind, who, note, operator_name, created_at)
                values (?, 4, NULL, '送修', '孙黎', TIMESTAMPTZ '2026-09-09 00:00:00')
                """, assetCode);
    }

    private String codeOf(String body) {
        return read(postJson(REPAIR_CLOSE, body), "$.code", String.class);
    }

    @Test
    void repairCloseClosesOpenRepairsAndLogsFixedRow() {
        loadV35();
        seedRepairs();
        seedRepairing("AS0001");
        assertThat(codeOf("{\"assetCode\":\"AS0001\",\"note\":\"修好了\"}")).isEqualTo("OK");
        // 修复流转一行: kind=5, who/operator=登记会话人 (SMOKE_NAME), 无 dueOn/srcInst
        // (种子 AS0001 带 领→归→送修→修复 四条历史日志, 取最新一行断言)
        assertThat(jdbc.queryForMap(
                "select kind, who, note, operator_name, due_on::text as due, src_inst"
                        + " from asset_log where asset_code = ? order by id desc limit 1",
                "AS0001"))
                .containsEntry("kind", 5).containsEntry("who", SMOKE_NAME)
                .containsEntry("note", "修好了").containsEntry("operator_name", SMOKE_NAME)
                .containsEntry("due", null).containsEntry("src_inst", null);
        // 在修两行: state 置已完成、done_on=登记日 (今天), src_inst/费用保真 (闭环只动 state/done_on)
        String today = jdbc.queryForObject("select current_date::text", String.class);
        assertThat(jdbc.queryForMap(
                "select state, done_on::date::text as done, fee::text from asset_repair where src_inst = 'FA-ASSET-REPAIR-26101101'"))
                .containsEntry("state", "已完成").containsEntry("done", today).containsEntry("fee", "280.50");
        assertThat(jdbc.queryForMap(
                "select state, done_on::date::text as done, src_inst from asset_repair where src_inst = 'FA-ASSET-REPAIR-26101102'"))
                .containsEntry("state", "已完成").containsEntry("done", today)
                .containsEntry("src_inst", "FA-ASSET-REPAIR-26101102");
        // 已完成历史行 (done_on 原值) 与他资产在修行不被牵连
        assertThat(jdbc.queryForMap(
                "select state, done_on::date::text as done from asset_repair where src_inst = 'FA-ASSET-REPAIR-26080101'"))
                .containsEntry("state", "已完成").containsEntry("done", "2026-08-15");
        assertThat(jdbc.queryForObject(
                "select state from asset_repair where src_inst = 'FA-ASSET-REPAIR-26092501'", String.class))
                .isEqualTo("维修中");
    }

    @Test
    void repairCloseWithoutRepairRowsIsSilentlyIdempotent() {
        loadV35();
        // 01-04-2026-00001 零维修行: 送修进维修中 → 修复 OK 静默, 零行更新不炸
        seedRepairing("01-04-2026-00001");
        assertThat(codeOf("{\"assetCode\":\"01-04-2026-00001\",\"note\":\"\"}")).isEqualTo("OK");
        assertThat(jdbc.queryForObject(
                "select count(*) from asset_repair where asset_code = '01-04-2026-00001'", Long.class)).isZero();
    }

    @Test
    void repairCloseRefusedUnlessRepairing() {
        loadV35();
        // 闲置 (01-04 零日志) 拒 / 在用 (ZC-2026-001 种子领用后无归还) 拒 —— 只有「维修中」可修
        assertThat(codeOf("{\"assetCode\":\"01-04-2026-00001\",\"note\":\"\"}")).isEqualTo("AST-0026");
        assertThat(codeOf("{\"assetCode\":\"ZC-2026-001\",\"note\":\"\"}")).isEqualTo("AST-0026");
        // 野编号照 AST-0006 指名
        assertThat(codeOf("{\"assetCode\":\"NO-SUCH\",\"note\":\"\"}")).isEqualTo("AST-0006");
        // 拒绝零落账 (V35 种子 6 条原样)
        assertThat(jdbc.queryForObject("select count(*) from asset_log", Long.class)).isEqualTo(6L);
    }

    @Test
    void repairCloseGatedByRepairClosePoint() {
        loadV35();
        seedRepairing("AS0001");
        // business 载体无 asset.repairClose (V71 授权先只 admin): 403 + AUTH-403
        String bizCookie = login(asUserWithRole("asset_rc_biz", "资产登记修复·商务", "business"));
        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.COOKIE, bizCookie);
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<String> denied = rest.exchange(REPAIR_CLOSE, HttpMethod.POST,
                new HttpEntity<>("{\"assetCode\":\"AS0001\",\"note\":\"\"}".getBytes(StandardCharsets.UTF_8),
                        headers), String.class);
        assertThat(denied.getStatusCode().value()).isEqualTo(403);
        assertThat(denied.getBody()).contains("AUTH-403");
        // admin 会话 (夹具 SMOKE_USER) 有点 → 过闸走状态机 (维修中 OK)
        assertThat(codeOf("{\"assetCode\":\"AS0001\",\"note\":\"\"}")).isEqualTo("OK");
    }

    @Test
    void bootstrapKeySortedBySentOnDescAndShaped() {
        loadV35();
        seedRepairs();
        // 第四键可见: 送修日倒序 (id 倒序稳定); 行形状照前端 AssetRepairRow (fee null 出 null = 未登记)
        assertThat(rows("assetRepairs")).extracting(r -> r.get("sentOn")).containsExactly(
                "2026-09-25", "2026-09-20", "2026-09-10", "2026-08-01");
        assertThat(rows("assetRepairs").stream()
                .filter(r -> "FA-ASSET-REPAIR-26092501".equals(r.get("srcInst"))).findFirst().orElseThrow())
                .containsEntry("assetCode", "ZC-2026-002").containsEntry("vendor", "戴尔售后")
                .containsEntry("fee", null).containsEntry("state", "维修中")
                .containsEntry("doneOn", "").containsEntry("note", "主板");
    }

    /** 现建账号并挂预置角色 (CustomerDomainReadEndpointTest 同款, 测试库只跑 Flyway 角色恒在) */
    private String asUserWithRole(String username, String nickname, String roleKey) {
        List<Long> ids = jdbc.queryForList("select id from sys_user where username = ?", Long.class, username);
        if (ids.isEmpty()) {
            jdbc.update("""
                    insert into sys_user (username, nickname, user_type, status, password,
                        must_change_password, created_at, updated_at, deleted)
                    values (?, ?, 0, 0, ?, false, now(), now(), false)
                    """, username, nickname, passwordEncoder.encode("AssetRc123"));
        }
        Long roleId = jdbc.queryForObject("select id from sys_role where role_key = ?", Long.class, roleKey);
        Long userId = jdbc.queryForObject("select id from sys_user where username = ?", Long.class, username);
        jdbc.update("delete from sys_user_role where user_id = ?", userId);
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?)", userId, roleId);
        return username;
    }

    private String login(String username) {
        return loginSession(username, "AssetRc123");
    }
}
