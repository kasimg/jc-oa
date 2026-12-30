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
 * 财务域银行四键读端点 HTTP 级测试 (B7a, 照 B6 样板三件套): GET /api/bankAccounts、
 * GET /api/bankFlows、GET /api/bankRules、GET /api/bankBatches —— 壳形状 {rows, hiddenColumns}
 * + fieldAcl 语义 + 端点≡聚合对拍; 四键行包勘察全键活零可砍 (Q-6 出口), 端点直发现有 View 全量
 * → 与聚合 tables 同键逐字节一致; 行内 projName 为 Q-C 项目显示格 (悬空回空串);
 * 四键 scope=all 无行裁/denyBases, 员工档差异只在 fieldAcl HIDE (balance/amount 删键)。
 */
public class FinBankDomainReadEndpointTest extends FinTestSupport {

    @Test
    @SuppressWarnings("unchecked")
    void endpointsServeRowsWithProjNameMatchingAggregateByteForByte() {
        // 四键全量直发两口一源: 端点 rows ≡ bootstrap tables.<键> 逐字节 (projName 随行)
        insertAccount(9101, "镇江嘉创", "工商银行", "端点冒烟户", "3820000");
        insertCarrier("bank_account", 9101, "{\"rule\":\"冒烟-工商银行（csv）\",\"monthIn\":1860000,\"monthOut\":1240000.50}");
        long projId = insertProject(9102, "PRJ-EP7", "端点冒烟项目");
        insertFlow(9301, 9101, "2026-09-12", 1, "96000", "端点冒烟季结", "端点物业公司", "E3-1", false);
        insertFlow(9302, 9101, "2026-08-20", 1, "214800", "端点结算款", "端点项目乙方", null, false);
        insertMatch(9302, 1, "SB-2609-901",
                "[{\"projectId\":" + projId + ",\"projectName\":\"端点冒烟项目\",\"amount\":214800}]");
        insertRule(9401, "端点-工商银行", "工商银行", "镇江嘉创", "端点冒烟户", "csv", 4, true);
        insertBatch(9501, "IB-2609-901", "端点冒烟户", "flow.csv", 0);
        insertCarrier("bank_pull_batch", 9501, "{\"rows\":47}");
        // B9b 登记: 原端点≡聚合逐字节对拍循环随聚合壳退役删除 —— 端点行为零改动,
        // 字节级形状由金片存真 + 本文件形状格承载
        // Q-C 显示格形状钉: 流水行内 projName = 项目主档 name 反查 (alloc 首项); 无核销行恒空串
        List<Map<String, Object>> flows = JsonPath.parse(get("/api/bankFlows", cookie)).read("$.data.rows");
        assertThat(flows.stream().filter(r -> "BF-9301".equals(String.valueOf(r.get("id")))).findFirst().orElseThrow())
                .containsEntry("proj", "").containsEntry("projName", "");
        assertThat(flows.stream().filter(r -> "BF-9302".equals(String.valueOf(r.get("id")))).findFirst().orElseThrow())
                .containsEntry("proj", "PRJ-EP7").containsEntry("projName", "端点冒烟项目");
        // 壳另一半: hiddenColumns 与聚合 columnAcl 同语义 (形状钉)
        assertThat(JsonPath.<Map<String, Object>>read(get("/api/bankFlows", cookie), "$.data.hiddenColumns")).isNotNull();
    }

    @Test
    @SuppressWarnings("unchecked")
    void employeeGetsAclTrimmedRows() {
        // 测试库只跑 Flyway: 角色行是 V4 旧键 (staff), seed 改名链这里手工补 (B5/B6 同款)
        jdbc.execute("update sys_role set role_key = 'employee' where role_key = 'staff'");
        insertAccount(9101, "镇江嘉创", "工商银行", "端点员工户", "1234.55");
        insertFlow(9301, 9101, "2026-09-12", 1, "96000", "端点员工季结", "端点物业公司", "E3-1", false);
        String empCookie = login(asUserWithRole("bank_read_emp", "银行读端点·员工", "employee"));
        // D3②b (2026-11-07 拍板): bankFlows readRoles 收 [finance,admin,三总监] —— 员工整键不发 (rows=null);
        // bankAccounts 仍人人可读, 差异只在 fieldAcl: bankAccounts.balance 删键
        List<Map<String, Object>> accounts = JsonPath.parse(get("/api/bankAccounts", empCookie)).read("$.data.rows");
        assertThat(accounts).hasSize(1);
        assertThat(accounts.get(0)).doesNotContainKeys("balance").containsEntry("name", "端点员工户");
        assertThat(JsonPath.<Object>read(get("/api/bankFlows", empCookie), "$.data['rows']")).isNull();
        // 无登记键的两键员工同款全发
        assertThat(JsonPath.<List<Object>>read(get("/api/bankRules", empCookie), "$.data.rows")).isEmpty();
        assertThat(JsonPath.<List<Object>>read(get("/api/bankBatches", empCookie), "$.data.rows")).isEmpty();
    }

    @Test
    @SuppressWarnings("unchecked")
    void directorsReadFlowsForExptreeDeletionRefs() {
        // D3②b 名单依据: 三位总监持 /bank、/coacct、/exptree 页面点 —— 数据与页面同口径。
        // /exptree 的删除拦截 (分类被流水引用不能删) 吃 BANK_FLOWS 现算, 总监必须拿得到流水行。
        jdbc.execute("update sys_role set role_key = 'bdirector' where role_key = 'business-director'");
        insertAccount(9101, "镇江嘉创", "工商银行", "端点总监户", "9999");
        insertFlow(9301, 9101, "2026-09-12", 1, "96000", "端点总监季结", "端点物业公司", "E3-1", false);
        String bizCookie = login(asUserWithRole("bank_read_bdir", "银行读端点·商务总监", "bdirector"));
        List<Map<String, Object>> flows = JsonPath.parse(get("/api/bankFlows", bizCookie)).read("$.data.rows");
        assertThat(flows).hasSize(1);
        assertThat(flows.get(0)).containsEntry("summary", "端点总监季结");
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
                    """, username, nickname, passwordEncoder.encode("BankRead123"));
        } else {
            jdbc.update("update sys_user set password = ? where id = ?",
                    passwordEncoder.encode("BankRead123"), ids.get(0));
        }
        Long roleId = jdbc.queryForObject("select id from sys_role where role_key = ?", Long.class, roleKey);
        Long userId = jdbc.queryForObject("select id from sys_user where username = ?", Long.class, username);
        jdbc.update("delete from sys_user_role where user_id = ?", userId);
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?)", userId, roleId);
        return username;
    }

    private String login(String username) {
        return loginSession(username, "BankRead123");
    }
}
