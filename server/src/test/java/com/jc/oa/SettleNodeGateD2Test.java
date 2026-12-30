package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * D2 结算 pass 节点身份闸 (一格一身份, 2026-10-17 拍板): 四角色账号逐格推进全链到已结算;
 * 越格会话 STL-0019 — 商务会话按供应商格 / 供应商会话按总经办格 / 仅持 bizApprove 的商务
 * 会话按财务格。admin 基线豁免路径 (留痕记实) 由 {@code SettleApplyFlowTest
 * .passChainAdvancesFiveNodesToSettled} 覆盖 (冒烟账号 = admin 基线全链通)。
 * 供应商会话 who 缺省回落会话名 (SettleWhoGuard 契约), 与身份闸两层不冲突。
 */
public class SettleNodeGateD2Test extends SettleTestSupport {

    @Autowired
    private JdbcTemplate jdbc;

    /** 四角色载体快照 (seed 前捕获一次; AfterEach 原样还原) */
    private List<Map<String, Object>> carrierSnapshot;

    @Test
    @SuppressWarnings("unchecked")
    void nodeGatesRejectCrossRoleSessionsAndOwnersAdvance() {
        insertSup(9101, "流测供应商", "张三", "4402****9101");
        insertProject(9101, "PRJ-Q1", "流测项目");
        insertSupItem(9101, 9101, "语音转写", "条", "");
        // 角色点集载体只在 seed (auth.sql), migration-only 测试库无 → 给本用例四角色补最小点集
        // (仅 settle 相关点, 够过写闸+身份闸; on conflict do nothing 不动既有载体)
        snapshotCarriers();
        seedRolePoints("business", List.of("act:settle.bizApprove"));
        seedRolePoints("supplier", List.of("act:settle.confirm"));
        seedRolePoints("gm", List.of("act:settle.approve"));
        seedRolePoints("finance", List.of("act:settle.finApprove"));
        String bizUser = asUserWithRole("d2_biz", "D2商务", "business");
        String supUser = asUserWithRole("d2_sup", "D2供应商", "supplier");
        String gmUser = asUserWithRole("d2_gm", "D2总经办", "gm");
        asUserWithRole("d2_fin", "D2财务", "finance");
        // 商务格行级资格: 项目 biz_owners 指向 business 账号昵称; 供应商格: 联系人挂 supplier 账号
        jdbc.update("update prj_project set biz_owners = '[\"D2商务\"]'::jsonb where id = 9101");
        jdbc.update("""
                update sup_contact set user_id = (select id from sys_user where username = ?)
                where supplier_id = 9101
                """, supUser);

        String id = createSubmitted();
        // 商务格: biz 会话 (项目商务负责人) 过
        assertThat(code(postAs(bizUser, "/api/settle/pass", Map.of("id", id)))).isEqualTo("OK");
        assertThat(applyRow(id)).containsEntry("state", "待供应商确认");
        // 供应商格: 商务会话 (持 bizApprove, 非该单供应商侧) → STL-0019; 供应商会话过
        assertThat(code(postAs(bizUser, "/api/settle/pass", Map.of("id", id)))).isEqualTo("STL-0019");
        assertThat(code(postAs(supUser, "/api/settle/pass", Map.of("id", id)))).isEqualTo("OK");
        // 总经办格: 供应商会话 (持 confirm, 无 approve) → STL-0019; gm 会话过
        assertThat(code(postAs(supUser, "/api/settle/pass", Map.of("id", id)))).isEqualTo("STL-0019");
        assertThat(code(postAs(gmUser, "/api/settle/pass", Map.of("id", id)))).isEqualTo("OK");
        // 财务格: 商务会话 (仅 bizApprove, 无 finApprove) → STL-0019; finance 会话推到已结算
        assertThat(code(postAs(bizUser, "/api/settle/pass", Map.of("id", id)))).isEqualTo("STL-0019");
        assertThat(code(postAs("d2_fin", "/api/settle/pass", Map.of("id", id)))).isEqualTo("OK");
        assertThat(applyRow(id)).containsEntry("state", "已结算");
    }

    /**
     * 007 案回归 (2026-10-20): 门户账号标准形状 = s00xx + user_type=1 + supplier 角色
     * (BP3 起激活 ensureRole 在位), 不写 sup_contact.user_id —— 供应商格旧口径单靠
     * 联系人挂载判定, 标准门户账号确认必 STL-0019 假阳性; 修后走 SupplierScopeSource
     * 编号约定②级过闸。负钉两枚: 别家编号串号拦; 撞 s00xx 形状的员工号 (user_type≠1,
     * ②级 user_type 守卫) 拦。
     */
    @Test
    void supplierNodePassesPortalShapedAccountAndBlocksOthers() {
        seedRolePoints("supplier", List.of("act:settle.confirm"));
        asPortalSupplier("s9101", "D2门户供应商甲");
        asPortalSupplier("s9102", "D2门户供应商乙");
        asUserWithRole("s9103", "D2员工撞形状", "supplier");

        String code1 = applyCode(insertApply(9301, "SA-2609-901", 9101, "流测供应商", 9101,
                "2026-09", 2, 1, "镇江嘉创", 3, "1000"));
        assertThat(code(postAs("s9101", "/api/settle/pass", Map.of("id", code1)))).isEqualTo("OK");
        assertThat(applyRow(code1)).containsEntry("state", "待总经办审批");
        // 串号: 别家门户账号 (编号解析 9102 ≠ 该单 9101) → 2026-11-01 起 P2 装死 STL-0001 先于节点
        // 身份闸 (原 STL-0019 会揭示单号存在性, 四域测试 §3②); 撞 s00xx 形状的员工号 (user_type≠1
        // 解析不出供应商档案, 非供应商会话) 仍 STL-0019
        String code2 = applyCode(insertApply(9302, "SA-2609-902", 9101, "流测供应商", 9101,
                "2026-09", 2, 1, "镇江嘉创", 3, "1000"));
        assertThat(code(postAs("s9102", "/api/settle/pass", Map.of("id", code2)))).isEqualTo("STL-0001");
        assertThat(code(postAs("s9103", "/api/settle/pass", Map.of("id", code2)))).isEqualTo("STL-0019");
    }

    // ---------- 夹具 ----------

    /** 角色载体回收: seed 前快照, AfterEach 原样还原。曾只删不还 —— 目录序让本类先跑时,
     *  auth.sql 的 68 点 business 载体被裸删, 跑在其后的 SysadminDomainTest 就地撞墙
     *  (2026-10-22 Mac 执行序债定凶; 2026-10-26 hros 并入全量套件复现, 改快照-还原收口) */
    private void snapshotCarriers() {
        if (carrierSnapshot != null) {
            return;
        }
        carrierSnapshot = jdbc.queryForList(
                "select biz_id, data from sys_field_data where biz_object = 'sysadmin.role' "
                        + "and biz_id in (select id from sys_role where role_key in "
                        + "('business','supplier','gm','finance'))");
    }

    @AfterEach
    void restoreSeededRoleCarriers() {
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' "
                + "and biz_id in (select id from sys_role where role_key in "
                + "('business','supplier','gm','finance'))");
        if (carrierSnapshot == null) {
            return;
        }
        for (Map<String, Object> row : carrierSnapshot) {
            jdbc.update("insert into sys_field_data (biz_object, biz_id, data) "
                            + "values ('sysadmin.role', ?, ?::jsonb)",
                    row.get("biz_id"), String.valueOf(row.get("data")));
        }
    }

    /** 角色点集最小载体 (载体全量在 seed; migration-only 测试库无 seed 载体, delete+insert 强控不依赖他类遗留) */
    private void seedRolePoints(String roleKey, List<String> acts) {
        Long roleId = jdbc.queryForObject("select id from sys_role where role_key = ?", Long.class, roleKey);
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id = ?", roleId);
        String points = acts.stream().map(a -> "\"" + a + "\"").reduce((a, b) -> a + "," + b).orElse("");
        jdbc.update("""
                insert into sys_field_data (biz_object, biz_id, data)
                values ('sysadmin.role', ?, jsonb_build_object('base', ?, 'points',
                            ('[' || ? || ']')::jsonb))
                """, roleId, roleKey, points);
    }

    /** 现建账号并挂预置角色, 回用户名 */
    private String asUserWithRole(String username, String nickname, String roleKey) {
        return asUserWithRole(username, nickname, roleKey, 0);
    }

    /** user_type 变体 (1 = 门户供应商形状, 007 案回归用) */
    private String asUserWithRole(String username, String nickname, String roleKey, int userType) {
        List<Long> ids = jdbc.queryForList("select id from sys_user where username = ?", Long.class, username);
        if (ids.isEmpty()) {
            jdbc.update("""
                    insert into sys_user (username, nickname, user_type, status, password,
                        must_change_password, created_at, updated_at, deleted)
                    values (?, ?, ?, 0, ?, false, now(), now(), false)
                    """, username, nickname, userType, passwordEncoder.encode(SMOKE_PASSWORD));
        } else {
            // 他类 insertSup 可能留同号门户账号 (user_type=1), 夹具钉回本次 user_type 防执行序串
            jdbc.update("""
                    update sys_user set nickname = ?, user_type = ?, status = 0, deleted = false,
                        password = ?, must_change_password = false where username = ?
                    """, nickname, userType, passwordEncoder.encode(SMOKE_PASSWORD), username);
        }
        Long roleId = jdbc.queryForObject("select id from sys_role where role_key = ?", Long.class, roleKey);
        Long userId = jdbc.queryForObject("select id from sys_user where username = ?", Long.class, username);
        jdbc.update("delete from sys_user_role where user_id = ?", userId);
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?) "
                + "on conflict (user_id, role_id) do nothing", userId, roleId);
        return username;
    }

    /** 门户形状账号: s00xx + user_type=1 + supplier 角色, 零联系人挂载 (007 案标准形状) */
    private void asPortalSupplier(String username, String nickname) {
        asUserWithRole(username, nickname, "supplier", 1);
    }

    /** 桩 id 反查单号 (/pass 的 id 参数 = 单号) */
    private String applyCode(long id) {
        return jdbc.queryForObject("select code from settle_apply where id = ?", String.class, id);
    }

    /** 提交态申请 (复用 SettleApplyFlowTest 同款造数: PRJ-Q1 × S-9101) */
    @SuppressWarnings("unchecked")
    private String createSubmitted() {
        post("/api/settle/create", Map.of(
                "proj", "PRJ-Q1", "sup", "S-9101", "month", "2026-09", "payMonth", "2026-10",
                "payer", "镇江嘉创", "way", "月末全付",
                "lines", List.of(Map.of("type", "语音转写", "unit", "条", "qty", 100,
                        "price", 10, "amount", "", "bonus", 0, "note", "")), "asDraft", false));
        List<Map<String, Object>> rows = (List<Map<String, Object>>) rows("settleApplies");
        assertThat(rows).isNotEmpty();
        return (String) rows.get(0).get("id");
    }

    /** 指定账号的会话 cookie (Set-Cookie 首段) */
    private String loginCookie(String username) {
        return loginSession(username, SMOKE_PASSWORD);
    }

    /** 指定账号会话的 POST (业务失败恒 200, 断言交给 envelope code, 与基类 post() 同口径) */
    private String postAs(String username, String path, Object body) {
        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.COOKIE, loginCookie(username));
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, headers), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }
}
