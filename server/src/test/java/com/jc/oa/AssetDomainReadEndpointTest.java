package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import java.sql.Timestamp;
import org.assertj.core.api.InstanceOfAssertFactories;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 资产域四读键读端点 HTTP 级测试 (B8a, 照 B7b 样板三件套): GET /api/assetItems、/api/assetLogs、
 * /api/assetWarn、/api/assetRepairs —— 壳形状 {rows, hiddenColumns} + 端点≡聚合对拍 + scope 语义。
 * 四键行包勘察全键活零可砍 (Q-6 出口)。items 直发 {@code AssetItemView} 注解 View (projectName
 * Q-C 项目显示格 VISIBLE identity), 与聚合直发同对象树逐字节一致; logs/warn record 直发 vs 聚合
 * toMap 桥同形同序; repairs 行 id=Long 全局 mapper 转 string, 与聚合桥 number 有意差异不对拍
 * (键集/行数/倒序钉)。四键键级 scope=all, readRoles 白名单六角色 (固资数据权限刀切片 2:
 * admin/gm/bdirector/odirector/hr/assetadmin, employee 视角整键拒另测于 AssetDataScopeIntegrationTest);
 * 行裁落域内闸 (V325 数据域刀), 本测试账号全不受限档 (admin/默认全部) 全量照发。
 * 第五口 GET /api/asset/self (员工中心刀2, 2026-11-15): 行裁在 service 按会话人姓名现算
 * holder 过滤, 壳形状同款, N=0 空数组, 未登录 401。
 */
public class AssetDomainReadEndpointTest extends AssetTestSupport {

    @Test
    @SuppressWarnings("unchecked")
    void fourEndpointsMatchAggregateAndProjectNameShape() {
        long prjId = insertProject(9401L, "PMU4TEST01", "资产读端点·测试项目");
        insertItem("AST-RD-01", "挂项目机器", "PMU4TEST01", "2026-10-01 10:00:00");
        insertItem("AST-RD-02", "悬空项目机器", "PMU-GONE", "2026-10-02 10:00:00");
        insertItem("AST-RD-03", "公共机器", null, "2026-10-03 10:00:00");
        seedWarnAndRepair();
        // 三键端点≡聚合逐字节 (items 注解 View 直发与聚合同对象树; logs/warn record 直发 vs 桥同形同序)
        // B9b 登记: 原端点≡聚合逐字节对拍循环随聚合壳退役删除 —— 端点行为零改动,
        // 字节级形状由金片存真 + 本文件形状格承载
        assertItemsShapeAndProjectName();
        assertRepairsShape();
        // 壳另一半: hiddenColumns 与聚合 columnAcl 同语义 (形状钉)
        assertThat(JsonPath.<Map<String, Object>>read(get("/api/assetWarn", cookie), "$.data.hiddenColumns"))
                .isNotNull();
        jdbc.update("delete from prj_project where id = ?", prjId);
    }

    /** Q-C 显示格 + 行形状钉 (公开方法之外收小方法控 40 行): 悬空/空挂回空串, 挂项目行回显名 */
    private void assertItemsShapeAndProjectName() {
        // code 命中回显名 / 悬空与空挂回空串 (wire 键独立, 紧跟 project 之后);
        // 行序 = 创建时间倒序 (批次6.5 裁决): RD-03 > RD-02 > RD-01
        List<Map<String, Object>> items = JsonPath.parse(get("/api/assetItems", cookie)).read("$.data.rows");
        assertThat(items).hasSize(3);
        assertThat(items.get(0)).containsEntry("projectName", "");
        assertThat(items.get(1)).containsEntry("projectName", "");
        assertThat(items.get(2)).containsEntry("projectName", "资产读端点·测试项目");
        // 流转日志行形状钉 (本用例零日志)
        assertThat(JsonPath.<List<Object>>read(get("/api/assetLogs", cookie), "$.data.rows")).isEmpty();
    }

    /** repairs 有意差异不对拍 (id Long→string), 形状钉: 9 键 + 行数 (id 具体值不断言 ——
     *  identity 序列随清表复位只保单调, B5 repairs 行同律) */
    private void assertRepairsShape() {
        List<Map<String, Object>> repairs = JsonPath.parse(get("/api/assetRepairs", cookie)).read("$.data.rows");
        assertThat(repairs).hasSize(1);
        assertThat(repairs.get(0)).containsKeys("id", "assetCode", "sentOn", "vendor", "fee",
                "state", "doneOn", "note", "srcInst");
        assertThat(repairs.get(0).get("id")).asInstanceOf(InstanceOfAssertFactories.STRING)
                .isNotBlank();
    }

    /** 预警配置一行 + 维修记录一行 (B8a 端点对拍桩) */
    private void seedWarnAndRepair() {
        jdbc.update("""
                insert into asset_warn_cfg (asset_cat, min_qty, updated_at, updated_by)
                values ('BJBDN', 3, now(), '管理员')
                """);
        jdbc.update("""
                insert into asset_repair (asset_code, sent_at, vendor, fee, state, done_on, note, src_inst,
                    created_by, created_at, updated_by, updated_at, deleted)
                values ('AST-RD-01', DATE '2026-10-12', '测试维修商', 280.5, '维修中', NULL, '主板故障', 'FA-TEST-1',
                    ?, now(), ?, now(), false)
                """, smokeUserId, smokeUserId);
    }

    @Test
    void employeeGetsFullRowsWithProjectNameVisible() {
        // 测试库只跑 Flyway: 角色行是 V4 旧键 (staff), seed 改名链这里手工补 (B5/B6/B7 同款)
        jdbc.execute("update sys_role set role_key = 'employee' where role_key = 'staff'");
        long prjId = insertProject(9402L, "PMU4TEST02", "资产读端点·员工档项目");
        insertItem("AST-EMP-01", "员工档挂项目机器", "PMU4TEST02", "2026-10-04 10:00:00");
        // 切片 2 (2026-12-17): readRoles 收敛白名单后 employee 视角资产四键整键拒 —— 本用例换
        // assetadmin 视角 (V326 随临时库 Flyway 自动建; 账号无员工档 = 数据范围默认全部):
        // 四键照发 + projectName VISIBLE identity 登记默认在场, 行数断言语义不变
        String empCookie = login(asUserWithRole("asset_read_emp", "资产读端点·资产管理员", "assetadmin"));
        List<Map<String, Object>> items = JsonPath.parse(get("/api/assetItems", empCookie)).read("$.data.rows");
        assertThat(items).hasSize(1);
        assertThat(items.get(0)).containsEntry("projectName", "资产读端点·员工档项目");
        assertThat(JsonPath.<List<Object>>read(get("/api/assetLogs", empCookie), "$.data.rows")).isEmpty();
        assertThat(JsonPath.<List<Object>>read(get("/api/assetWarn", empCookie), "$.data.rows")).isEmpty();
        assertThat(JsonPath.<List<Object>>read(get("/api/assetRepairs", empCookie), "$.data.rows")).isEmpty();
        jdbc.update("delete from prj_project where id = ?", prjId);
    }

    // ---------- /api/asset/self (员工中心刀2) ----------

    /** 只出 holder=本人姓名的行: 本人挂一行领用 (kind=1) / 他人挂一行, 断言只出本人那台;
     *  壳形状 {rows, hiddenColumns} 一并钉 */
    @Test
    void selfReturnsOnlyRowsHeldBySessionNickname() {
        insertItem("AST-SELF-01", "冒烟账号的机器", null, "2026-10-05 10:00:00");
        insertItem("AST-SELF-02", "别人的机器", null, "2026-10-06 10:00:00");
        seedIssue("AST-SELF-01", SMOKE_NAME);
        seedIssue("AST-SELF-02", "另一个人");
        String body = get("/api/asset/self", cookie);
        assertThat(JsonPath.<Map<String, Object>>read(body, "$.data.hiddenColumns")).isEmpty();
        List<Map<String, Object>> rows = JsonPath.parse(body).read("$.data.rows");
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0)).containsEntry("id", "AST-SELF-01").containsEntry("name", "冒烟账号的机器");
    }

    /** N=0 返回空数组不报错 */
    @Test
    void selfReturnsEmptyRowsWhenNothingHeld() {
        assertThat(JsonPath.<List<Object>>read(get("/api/asset/self", cookie), "$.data.rows")).isEmpty();
    }

    /** 未登录 → 401 (安全闸在 ReadGate 之前) */
    @Test
    void selfRequiresLogin() {
        ResponseEntity<String> anon = rest.getForEntity("/api/asset/self", String.class);
        assertThat(anon.getStatusCode().value()).isEqualTo(401);
        assertThat(anon.getBody()).contains("AUTH-401");
    }

    /** 领用日志桩 (holder 现算的唯一输入; kind=1 落 who, operator_name 占位) */
    private void seedIssue(String assetCode, String who) {
        jdbc.update("""
                insert into asset_log (asset_code, kind, who, note, operator_name, created_at)
                values (?, 1, ?, '测试领用', '管理员', now())
                """, assetCode, who);
    }

    // ---------- 夹具 ----------

    /** 直插项目桩 (ArTestSupport 同款列集; on conflict 不炸; V178 闸: 挂兜底客户+负责人必填) */
    private long insertProject(long id, String code, String name) {
        jdbc.update("""
                insert into cus_customer (id, name, code, status, biz_owners, biz_owner)
                OVERRIDING SYSTEM VALUE values (91880006, '资产读桩客户', 'AS-C9188', 0, '管理员', '管理员')
                on conflict (id) do nothing
                """);
        jdbc.update("""
                insert into prj_project (id, code, name, start_on, status, customer_id, pm, pms, biz_owners, biz_owner, created_by, created_at, updated_at)
                OVERRIDING SYSTEM VALUE values (?, ?, ?, DATE '2026-08-01', 2, 91880006, '管理员', '["管理员"]'::jsonb, '["管理员"]'::jsonb, '管理员', ?, now(), now())
                on conflict do nothing
                """, id, code, name, smokeUserId);
        return id;
    }

    /** 直插台账桩 (V23 底座 + V35 补列最小集; created_at 显式给稳排序; org 引部门 id 文本 V325) */
    private void insertItem(String code, String name, String project, String createdAt) {
        jdbc.update("""
                insert into asset_item (code, name, cat, buy_on, price, org, dept, project, record_by, created_at)
                values (?, ?, 'BJBDN', DATE '2026-10-01', 100, ?, NULL, ?, '管理员', ?)
                """, code, name, deptId("SEED-GM"), project, Timestamp.valueOf(createdAt));
    }

    private String get(String path, String session) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    private String asUserWithRole(String username, String nickname, String roleKey) {
        List<Long> ids = jdbc.queryForList("select id from sys_user where username = ?", Long.class, username);
        if (ids.isEmpty()) {
            jdbc.update("""
                    insert into sys_user (username, nickname, user_type, status, password,
                        must_change_password, created_at, updated_at, deleted)
                    values (?, ?, 0, 0, ?, false, now(), now(), false)
                    """, username, nickname, passwordEncoder.encode("AssetRead123"));
        } else {
            jdbc.update("update sys_user set password = ? where id = ?",
                    passwordEncoder.encode("AssetRead123"), ids.get(0));
        }
        Long roleId = jdbc.queryForObject("select id from sys_role where role_key = ?", Long.class, roleKey);
        Long userId = jdbc.queryForObject("select id from sys_user where username = ?", Long.class, username);
        jdbc.update("delete from sys_user_role where user_id = ?", userId);
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?)", userId, roleId);
        return username;
    }

    private String login(String username) {
        return loginSession(username, "AssetRead123");
    }
}
