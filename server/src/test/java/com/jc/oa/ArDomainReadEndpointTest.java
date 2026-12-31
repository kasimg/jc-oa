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
 * AR 域读端点 HTTP 级测试 (B5, 照 B2 样板三件套 + B4 数据钉): GET /api/receivables、
 * GET /api/invoices、GET /api/custMap —— 端点可用性 + 壳形状 {rows, hiddenColumns} + 行裁语义;
 * 双轨对拍的本体已在 {@link com.jc.oa.permission.ReadGateParityTest} 纯函数级兜住, 这里钉 HTTP 层:
 * receivables 行 = 列表行包 (砍 remark/logs/dunLogs/settleFiles 四零消费死键, Q-6 形状钉),
 * invoices/custMap 端点行 ≡ 聚合 tables 同键 (全量直发两口一源), employee mine 行裁空 +
 * custMap denyBases[employee,pm] (B4 词表钉) 端点轨整键不发。
 */
public class ArDomainReadEndpointTest extends ArTestSupport {

    @Test
    @SuppressWarnings("unchecked")
    void receivablesEndpointServesListRowPackage() {
        // 夹具名全仓唯一 (cus_customer.name uk 全表唯一): 与客户域端点夹具旧同名「端点冒烟客户」时,
        // 他类残留行使 on conflict do nothing 静默不插 → short_name 更新空挥 → customerShort 读空串
        insertCust(9101, "AR端点冒烟客户");
        jdbc.update("update cus_customer set short_name = '冒烟' where id = 9101");
        insertReceivable(9301, "AR-2607-01", 9101, "AR端点冒烟客户", null, "412000", 1, null, null, null);
        String body = get("/api/receivables", cookie);
        List<Map<String, Object>> rows = JsonPath.parse(body).read("$.data.rows");
        Map<String, Object> row = rows.stream()
                .filter(r -> "AR-2607-01".equals(r.get("id"))).findFirst().orElseThrow();
        // 列表行包: 页面消费面 ∪ 写覆盖面 ∪ 现算派生面十活键 + Q-C 显示格
        assertThat(row).containsKeys("id", "customer", "customerShort", "proj", "amount",
                "state", "due", "gotAt", "invoice", "dunning");
        assertThat(row.get("customerShort")).isEqualTo("冒烟");
        // Q-6 砍键钉: 零消费死键 (催收回显 UI 原站即无, 前端只写不读) 不出线
        assertThat(row).doesNotContainKeys("remark", "logs", "dunLogs", "settleFiles");
        // 壳另一半: hiddenColumns 与聚合 columnAcl 同语义 (形状钉)
        assertThat(JsonPath.<Map<String, Object>>read(body, "$.data.hiddenColumns")).isNotNull();
    }

    // B9b 登记: 原「invoices/custMap 端点 ≡ 聚合逐字节」对拍格随聚合壳退役删除 —— 端点行为
    // 零改动, 字节级形状由金片 face2 存真 + 本文件形状格承载 (对拍第二轨已不存在)

    @Test
    @SuppressWarnings("unchecked")
    void invoicesEndpointServesTenLiveKeys() {
        // 原对拍格换代 (B9b): 端点行形状钉 —— invoices 10 键全活 (B5 勘察登记, 进项全键被
        // settles 合成行消费), 端点直发不缩水
        insertCust(9101, "端点对拍客户");
        jdbc.update("update cus_customer set short_name = '对拍' where id = 9101");
        insertInvoice(9401, "25********01", 1, "2026-07-08", "412000", "0.06", 1, 1, 9101L, null, null);
        List<Map<String, Object>> rows = JsonPath.parse(get("/api/invoices", cookie)).read("$.data.rows");
        Map<String, Object> row = rows.stream()
                .filter(r -> "25********01".equals(r.get("no"))).findFirst().orElseThrow();
        assertThat(row).containsKeys("no", "customerShort"); // Q-C 显示格 + 哨兵行在场; 全键集钉在金片 face2
        assertThat(JsonPath.<Map<String, Object>>read(get("/api/custMap", cookie), "$.data.hiddenColumns"))
                .isNotNull();
    }

    @Test
    @SuppressWarnings("unchecked")
    void employeeMineTrimmedAndCustMapDenied() {
        // 测试库只跑 Flyway: 角色行是 V4 旧键 (staff), seed 改名链这里手工补 (B2 同款)
        jdbc.execute("update sys_role set role_key = 'employee' where role_key = 'staff'");
        insertCust(9101, "端点员工客户");
        insertReceivable(9302, "AR-2608-01", 9101, "端点员工客户", null, "100", 0, null, null, null);
        insertCustMap(9502, "北京达佳互联信息技术有限公司", 9101, "达佳互联");
        String empCookie = login(asUserWithRole("ar_read_emp", "AR域读端点·员工", "employee"));
        // receivables/invoices mine scope: 员工不挂行裁组 → 键在行空 (0 行合法, 与 projects 同判)
        assertThat(JsonPath.<List<Object>>read(get("/api/receivables", empCookie), "$.data.rows")).isEmpty();
        assertThat(JsonPath.<List<Object>>read(get("/api/invoices", empCookie), "$.data.rows")).isEmpty();
        // ADR 0027 工单 03: custMap 移除 employee denyBases 改 serverFiltered + act:customer.map.view 显式点控制 → []
        assertThat(JsonPath.<List<Object>>read(get("/api/custMap", empCookie), "$.data.rows")).isEmpty();
    }

    @Test
    @SuppressWarnings("unchecked")
    void pmIsDeniedCustMapEndpoint() {
        // 测试库 pm 角色行 V4 即 role_key='pm' (employee 才有 staff→employee 改名链), 直接挂载
        insertCust(9101, "端点pm客户");
        insertCustMap(9503, "小马智行（北京）科技有限公司", 9101, "小马智行");
        String pmCookie = login(asUserWithRole("ar_read_pm", "AR域读端点·项目经理", "pm"));
        // ADR 0027 工单 03: custMap 移除 pm denyBases 改 serverFiltered + act:customer.map.view 显式点控制 → []
        assertThat(JsonPath.<List<Object>>read(get("/api/custMap", pmCookie), "$.data.rows")).isEmpty();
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
                    """, username, nickname, passwordEncoder.encode("ArRead123"));
        } else {
            jdbc.update("update sys_user set password = ? where id = ?",
                    passwordEncoder.encode("ArRead123"), ids.get(0));
        }
        Long roleId = jdbc.queryForObject("select id from sys_role where role_key = ?", Long.class, roleKey);
        Long userId = jdbc.queryForObject("select id from sys_user where username = ?", Long.class, username);
        jdbc.update("delete from sys_user_role where user_id = ?", userId);
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?)", userId, roleId);
        return username;
    }

    private String login(String username) {
        return loginSession(username, "ArRead123");
    }
}
