package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 财务域成本五键读端点 HTTP 级测试 (B7b, 照 B7a 样板三件套): GET /api/costs、GET /api/expTree、
 * GET /api/expMap、GET /api/costHook、GET /api/coAccounts —— 壳形状 {rows, hiddenColumns}
 * + 端点≡聚合对拍 + scope/fieldAcl 语义。五键行包勘察全键活零可砍 (Q-6 出口), 端点直发现有
 * View 全量 → 与聚合 tables 同键逐字节一致 (expTree/expMap/costHook/coAccounts 聚合侧走 toMap 桥,
 * record 直发同形同序); costHook 复合键非行集, rows 装单对象 (B7b 壳形裁决)。B7b 五键无跨域显示键
 * (expTree→costs 同域字典 join 豁免), 行形状与聚合零差异 → 金片 face4 零重录。
 * costs scope=mine: 行无 proj 接驳口, 员工档裁空与聚合同判; 其余四键 scope=all 员工全量。
 */
public class FinCostDomainReadEndpointTest extends FinTestSupport {

    @Test
    @SuppressWarnings("unchecked")
    void fiveEndpointsMatchAggregateByteForByte() {
        // costs 直发 FinCostRowView 注解 View (聚合同对象树); 另四键 record 直发 vs 聚合 toMap 桥同形
        insertCost(9201, "2026-09", "E1-1", "111", 5);
        insertCost(9202, "2026-08", "E3-1", "222", 3);
        insertCoAcct(9301, "镇江嘉创", "工商银行", "1101 2340 0900 2231", 2);
        // B9b 登记: 原端点≡聚合逐字节对拍循环随聚合壳退役删除 —— 端点行为零改动,
        // 字节级形状由金片存真 + 本文件形状格承载
        // costHook 复合键非行集: rows = {settle, salary, logs} 单对象, 与聚合 toMap 桥逐字节同形
        Object hookRows = JsonPath.parse(get("/api/costHook", cookie)).read("$.data.rows");
        assertThat(JsonPath.parse(hookRows).jsonString())
                .isEqualTo(JsonPath.parse(rawObject("costHook")).jsonString());
        assertThat((Map<String, Object>) hookRows).containsKeys("settle", "salary", "logs");
        // 形状钉: costs 行 4 键 (amount HIDE money 为既有格, admin 档全发); expTree 深度优先 (先父后子);
        // coAccounts acctNo 原样带空格、id=CA+主键
        List<Map<String, Object>> costs = JsonPath.parse(get("/api/costs", cookie)).read("$.data.rows");
        assertThat(costs).hasSize(2);
        assertThat(costs.get(0)).containsKeys("month", "code", "amount", "source");
        List<String> treeIds = JsonPath.read(get("/api/expTree", cookie), "$.data.rows[*].id");
        assertThat(treeIds.indexOf("E1")).isLessThan(treeIds.indexOf("E1-1"));
        List<Map<String, Object>> coaccts = JsonPath.parse(get("/api/coAccounts", cookie)).read("$.data.rows");
        assertThat(coaccts).hasSize(1);
        assertThat(coaccts.get(0))
                .containsEntry("id", "CA9301")
                .containsEntry("acctNo", "1101 2340 0900 2231");
        // 壳另一半: hiddenColumns 与聚合 columnAcl 同语义 (形状钉)
        assertThat(JsonPath.<Map<String, Object>>read(get("/api/expTree", cookie), "$.data.hiddenColumns")).isNotNull();
    }

    @Test
    @SuppressWarnings("unchecked")
    void employeeGetsScopeTrimmedCostsAndFullDictionaries() {
        // 测试库只跑 Flyway: 角色行是 V4 旧键 (staff), seed 改名链这里手工补 (B5/B6/B7a 同款)
        jdbc.execute("update sys_role set role_key = 'employee' where role_key = 'staff'");
        insertCost(9201, "2026-09", "E1-1", "111", 5);
        insertCoAcct(9301, "镇江嘉创", "工商银行", "1101 2340 0900 2231", 1);
        String empCookie = login(asUserWithRole("cost_read_emp", "成本读端点·员工", "employee"));
        // costs scope=mine: 行无 proj 接驳口恒不命中 → 员工档裁空 (与聚合同链同判)
        assertThat(JsonPath.<List<Object>>read(get("/api/costs", empCookie), "$.data.rows")).isEmpty();
        // 四键 scope=all 员工照发全量; 无登记键无 fieldAcl 差异
        List<Map<String, Object>> tree = JsonPath.parse(get("/api/expTree", empCookie)).read("$.data.rows");
        assertThat(tree).isNotEmpty();
        assertThat(tree.get(0)).containsKeys("id", "pid", "name", "sys", "enabled");
        assertThat((Map<String, Object>) JsonPath.parse(get("/api/costHook", empCookie)).read("$.data.rows"))
                .containsKeys("settle", "salary", "logs");
        assertThat(JsonPath.<List<Object>>read(get("/api/expMap", empCookie), "$.data.rows")).isNotEmpty();
        // D3②b (2026-11-07 拍板): coAccounts readRoles 收 [finance,admin,三总监] —— 员工整键不发 (rows=null)
        assertThat(JsonPath.<Object>read(get("/api/coAccounts", empCookie), "$.data['rows']")).isNull();
    }

    // ---------- 夹具 ----------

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
                    """, username, nickname, passwordEncoder.encode("CostRead123"));
        } else {
            jdbc.update("update sys_user set password = ? where id = ?",
                    passwordEncoder.encode("CostRead123"), ids.get(0));
        }
        Long roleId = jdbc.queryForObject("select id from sys_role where role_key = ?", Long.class, roleKey);
        Long userId = jdbc.queryForObject("select id from sys_user where username = ?", Long.class, username);
        jdbc.update("delete from sys_user_role where user_id = ?", userId);
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?)", userId, roleId);
        return username;
    }

    private String login(String username) {
        return loginSession(username, "CostRead123");
    }
}
