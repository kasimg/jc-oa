package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * finCashExpense 读端点集成测试 (看板后台化 2026-11-07, D3②b 消费承接):
 * ①③ 两腿 + 按单核销合计行与原前端 paidExpenseRows 算法逐项等价 (同一份数据手算镜像);
 * scope=mine 行裁: pm 档只含自己可见项目的行, 非项目行 (proj='') 不发 (拍板口径);
 * 合计行对 mine 档同样按 proj 连带 (他人项目的核销合计不发)。
 * 流水桩判据镜像: 剔除行/待核销行不进; 收入方向只进合计不进两腿 (docMatchedAmt 方向不限
 * 与前端判据同); 工资类 (summary 词面) 不进无单据补认腿。
 */
public class FinCashExpenseEndpointTest extends FinTestSupport {

    /** 项目 P-A (mine 命中) / P-B (他人): 9702/9703 显式段 (FinTestSupport @BeforeEach 只清 9100 段项目, 自清) */
    private static final long PROJ_A = 9702L;
    private static final long PROJ_B = 9703L;

    @Test
    @SuppressWarnings("unchecked")
    void rowsMatchFrontendAlgorithmLegByLeg() {
        seedCashFixture();
        List<Map<String, Object>> rows = JsonPath.parse(get("/api/finCashExpense", cookie)).read("$.data.rows");
        // admin 档 (scope=all) 全发; 行序 = 流水 trade_date DESC + id DESC 单遍 (f2 → f1), 合计行收口追加尾部
        assertThat(rows).extracting(r -> r.get("src")).containsExactly(
                "无单据补认", "流水核销", "核销合计", "核销合计");
        // 两腿逐项 (proj = alloc 首项项目 code; 无挂点/空 alloc 回空串)
        assertThat(rows.get(0)).containsEntry("date", "2026-09-13").containsEntry("amount", 250)
                .containsEntry("proj", "").containsEntry("src", "无单据补认");
        assertThat(rows.get(1)).containsEntry("date", "2026-09-12").containsEntry("amount", 400)
                .containsEntry("proj", "PRJ-CA").containsEntry("src", "流水核销");
        // 合计行 (doc 指向单号): SB-CA-01=400 (f1), BX-CA-01=30 (f4, 收入方向也计); 剔除行的 SB-CA-02 不在
        Map<String, Object> totals = new HashMap<>();
        for (Map<String, Object> r : rows) {
            if ("核销合计".equals(r.get("src"))) totals.put(String.valueOf(r.get("doc")), r.get("amount"));
        }
        assertThat(totals).containsOnlyKeys("SB-CA-01", "BX-CA-01")
                .containsEntry("SB-CA-01", 400).containsEntry("BX-CA-01", 30);
    }

    @Test
    @SuppressWarnings("unchecked")
    void pmSeesOnlyOwnProjectRowsAndNoNonProjectRows() {
        // 测试库 V4 快照 pm data_scope=1 行裁只在 5 生效 (NarrowedView 同款); 项目段自清防 9702/9703 跨例残留
        jdbc.execute("update sys_role set data_scope = 5 where role_key = 'pm'");
        jdbc.update("delete from prj_project where id in (?, ?)", PROJ_A, PROJ_B);
        insertAccount(9101, "镇江嘉创", "工商银行", "聚合户乙", "1000");
        // V178 项目必属客户: 兜底客户先落 (FinTestSupport.insertProject 同款内联客户); 显式 id 不推序列
        jdbc.update("""
                insert into cus_customer (id, name, code, status, biz_owners, biz_owner)
                OVERRIDING SYSTEM VALUE values (91880004, '聚合兜底客户', 'FIN-C9189', 0, '管理员', '管理员')
                on conflict (id) do nothing
                """);
        jdbc.execute("select setval(pg_get_serial_sequence('cus_customer','id'), "
                + "greatest((select coalesce(max(id), 0) from cus_customer where id < 91880000), 1))");
        // P-A 归 pm (昵称同串, mine 谓词判显示名), P-B 归别人
        jdbc.update("""
                insert into prj_project (id, code, name, start_on, status, customer_id, pm, pms, biz_owners, biz_owner)
                OVERRIDING SYSTEM VALUE values (?, 'PRJ-PA', '聚合项目A', DATE '2026-08-01', 1, 91880004,
                    '聚合项目经理', '["聚合项目经理"]'::jsonb, '["管理员"]'::jsonb, '管理员')
                """, PROJ_A);
        jdbc.update("""
                insert into prj_project (id, code, name, start_on, status, customer_id, pm, pms, biz_owners, biz_owner)
                OVERRIDING SYSTEM VALUE values (?, 'PRJ-PB', '聚合项目B', DATE '2026-08-01', 1, 91880004,
                    '管理员', '["管理员"]'::jsonb, '["管理员"]'::jsonb, '管理员')
                """, PROJ_B);
        // 两腿各一: f1 挂 P-A (pm 自己的), f2 挂 P-B (他人的), f3 未挂单 (proj='')
        insertFlow(9301, 9101, "2026-09-12", 1, "100", "聚合甲款", "端点物业公司", null, false);
        insertMatch(9301, 1, "SB-PA-01", "[{\"projectId\":" + PROJ_A + ",\"projectName\":\"聚合项目A\",\"amount\":100}]");
        insertFlow(9302, 9101, "2026-09-13", 1, "200", "聚合乙款", "端点物业公司", null, false);
        insertMatch(9302, 1, "SB-PB-01", "[{\"projectId\":" + PROJ_B + ",\"projectName\":\"聚合项目B\",\"amount\":200}]");
        insertFlow(9303, 9101, "2026-09-14", 1, "50", "聚合杂费", "端点物业公司", null, false);
        insertMatch(9303, 3, "", "[]", null);

        String pmCookie = login(asUserWithRole("fin_cash_pm", "聚合项目经理", "pm"));
        List<Map<String, Object>> rows = JsonPath.parse(get("/api/finCashExpense", pmCookie)).read("$.data.rows");
        // 只含 P-A: 自己的流水核销行; 他人项目行/合计与非项目行 (proj='') 一律不发 (拍板口径)
        assertThat(rows).containsExactly(Map.of(
                "date", "2026-09-12", "amount", 100, "proj", "PRJ-PA", "src", "流水核销"));
        assertThat(JsonPath.parse(rows).jsonString())
                .doesNotContain("SB-PB-01").doesNotContain("PRJ-PB");
    }

    // ---------- 夹具 ----------

    /** 等价性夹具: f1 ①挂单(P-A) / f2 ③未挂单 / f3 工资类 / f4 收入挂单 / f5 剔除 / f6 待核销 */
    private void seedCashFixture() {
        jdbc.update("delete from prj_project where id in (?, ?)", PROJ_A, PROJ_B);
        insertAccount(9101, "镇江嘉创", "工商银行", "聚合户", "1000");
        insertProject(PROJ_A, "PRJ-CA", "聚合项目甲");
        insertProject(PROJ_B, "PRJ-CB", "聚合项目乙");
        insertFlow(9301, 9101, "2026-09-12", 1, "400", "聚合季结", "端点物业公司", "E3-1", false);
        insertMatch(9301, 1, "SB-CA-01", "[{\"projectId\":" + PROJ_A + ",\"projectName\":\"聚合项目甲\",\"amount\":400}]");
        insertFlow(9302, 9101, "2026-09-13", 1, "250", "杂费补认", "端点物业公司", null, false);
        insertMatch(9302, 3, "", "[]", "无单据补认");
        insertFlow(9303, 9101, "2026-09-14", 1, "90", "9月工资代发", "端点物业公司", null, false);
        insertMatch(9303, 3, "", "[]", null);
        insertFlow(9304, 9101, "2026-09-15", 2, "30", "退款冲销", "端点物业公司", null, false);
        insertMatch(9304, 2, "BX-CA-01", "[]");
        insertFlow(9305, 9101, "2026-09-16", 1, "999", "被剔除流水", "端点物业公司", null, false);
        insertMatch(9305, 1, "SB-CA-02", "[]");
        jdbc.update("update bank_flow set excluded = 1 where id = 9305");
        insertFlow(9306, 9101, "2026-09-17", 1, "70", "待核销流水", "端点物业公司", null, false);
    }

    private String get(String path, String session) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    /** 现建账号并挂角色 (照 FinBankDomainReadEndpointTest 同款帮手) */
    private String asUserWithRole(String username, String nickname, String roleKey) {
        List<Long> ids = jdbc.queryForList("select id from sys_user where username = ?", Long.class, username);
        if (ids.isEmpty()) {
            jdbc.update("""
                    insert into sys_user (username, nickname, user_type, status, password,
                        must_change_password, created_at, updated_at, deleted)
                    values (?, ?, 0, 0, ?, false, now(), now(), false)
                    """, username, nickname, passwordEncoder.encode("FinCash123"));
        }
        Long roleId = jdbc.queryForObject("select id from sys_role where role_key = ?", Long.class, roleKey);
        Long userId = jdbc.queryForObject("select id from sys_user where username = ?", Long.class, username);
        jdbc.update("delete from sys_user_role where user_id = ?", userId);
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?)", userId, roleId);
        return username;
    }

    private String login(String username) {
        return loginSession(username, "FinCash123");
    }
}
