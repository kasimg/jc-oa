package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * 工作汇报全流程集成测试 (2026-11-03 抽屉化拷问补线): 真 HTTP + 真 PG —— 首交 → 站内信落库
 * → 对方「收到的」可见 → 覆盖留痕 → 每次都通知; 权限段四条钉「全员统计」可见性 (无点
 * REPORT-1008 / 载体补点+授权索引放行 / admin 恒通 / supplier 整键不发)。周期归属日不猜
 * 当下时刻, 以服务端 today 上下文为准。四账号现建, {@code @BeforeEach} 清 V203 四表 +
 * 授权索引 + 站内信 + 模板复位 (SettleNotifyChainTest 同款卫生)。
 */
public class WorkReportFlowTest extends OaIntegrationTest {

    private static final String PASSWORD = "WrFlow123";
    private static final String PLAIN_ROLE = "wr_plain";
    private static final String SUP_ROLE = "wr_sup";
    private static final String SUBMIT = "/api/work-report/submit";
    private static final String CFG = "/api/work-report/receiver-cfg";
    private static final String READ = "/api/work-report";

    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    PasswordEncoder passwordEncoder;

    private String initCookie;
    private String recvCookie;
    private String mgrCookie;
    private String supCookie;
    private long recvId;

    @BeforeEach
    void setUp() {
        cleanTables("work_report_log", "work_report_remind", "work_report_receiver_cfg", "work_report");
        // 站内信清理 + 模板复位 (同 JVM 模板编辑用例不串); 授权索引一并清 (append-only 会跨用例泄漏)
        jdbc.update("delete from sys_message_status where message_id in "
                + "(select id from sys_message where msg_type in ('report_submitted','report_remind'))");
        jdbc.update("delete from sys_message where msg_type in ('report_submitted','report_remind')");
        jdbc.update("update sys_msg_template set title_tpl = default_title, "
                + "content_tpl = default_content where msg_type in ('report_submitted','report_remind')");
        ensureRole(PLAIN_ROLE, "汇报普通角色");
        ensureRole(SUP_ROLE, "汇报供应商角色");
        // 载体重置: 普通角色无点 (统计被拒基线) / 供应商角色 supplier 基线 (读键整键不发)
        seedRoleCarrier(PLAIN_ROLE, "employee", List.of());
        seedRoleCarrier(SUP_ROLE, "supplier", List.of());
        jdbc.update("delete from sys_role_menu where role_id in "
                + "(select id from sys_role where role_key in (?, ?))", PLAIN_ROLE, SUP_ROLE);
        initCookie = loginAs("wr_init", "汇报发起人", PLAIN_ROLE);
        recvCookie = loginAs("wr_recv", "汇报对象", PLAIN_ROLE);
        mgrCookie = loginAs("wr_mgr", "汇报管理员", "admin");
        supCookie = loginAs("wr_sup", "汇报供应商", SUP_ROLE);
        recvId = ensureBoundUser("wr_recv", "汇报对象", 2);
        cookie = initCookie; // 默认会话 = 提交人 (基类 get/post 直出用)
    }

    @AfterEach
    void cleanBridge() {
        jdbc.update("delete from hros_employee where emp_no like 'WR-%'");
    }

    @Test
    @DisplayName("全流程①: 首交 → 站内信落库 (内容/跳转) → 对方「收到的」可见 → 回执翻转")
    void submitNotifyReceiveFlow() {
        // 周期归属日以服务端 today 上下文为准 (起点前后归属不同日, 测试不猜钟点)
        String before = get(READ + "?tab=today");
        String period = JsonPath.parse(before).read("$.data.context.periodText", String.class);
        Boolean submittedBefore = JsonPath.parse(before).read("$.data.context.submitted");
        assertThat(submittedBefore).isFalse();
        String rowId = firstSubmit("接口联调与门禁");
        // 站内信落库: 汇报对象一行, 内容带提交人与周期, 跳转 /reports (V203 路由)
        Map<String, Object> msg = messageOf(recvId, period);
        assertThat(String.valueOf(msg.get("content"))).contains("汇报发起人").contains(period);
        assertThat(msg.get("jump_url")).isEqualTo("/reports");
        String received = getAs(recvCookie, READ + "?tab=received");
        assertThat(code(received)).isEqualTo("OK");
        assertThat(rows(received)).anySatisfy(r -> {
            assertThat(String.valueOf(r.get("id"))).isEqualTo(rowId);
            assertThat(String.valueOf(r.get("reporterName"))).isEqualTo("汇报发起人");
        });
        String after = get(READ + "?tab=today");
        Boolean submittedAfter = JsonPath.parse(after).read("$.data.context.submitted");
        assertThat(submittedAfter).isTrue();
    }

    @Test
    @DisplayName("全流程②: 同周期覆盖 (id 不变/内容换新) → 留痕两行 → 每次都通知")
    void coverKeepsIdAndLogsTrail() {
        String rowId = firstSubmit("首交版日报");
        String second = post(SUBMIT, Map.of("today", "覆盖版日报",
                "receiverIds", List.of(String.valueOf(recvId))));
        assertThat(code(second)).isEqualTo("OK");
        assertThat(JsonPath.parse(second).read("$.data.id", String.class)).isEqualTo(rowId);
        assertThat(jdbc.queryForObject("select content->>'today' from work_report where id = ?",
                String.class, Long.parseLong(rowId))).isEqualTo("覆盖版日报");
        assertThat(jdbc.queryForList(
                "select action from work_report_log where report_id = ? order by id",
                String.class, Long.parseLong(rowId))).containsExactly("首交", "覆盖");
        // 重复提交每次都通知 (V203 模板口径): 提交两次 = 两行站内信
        assertThat(jdbc.queryForObject(
                "select count(*) from sys_message where msg_type = 'report_submitted' and receiver_id = ?",
                Integer.class, recvId)).isEqualTo(2);
    }

    @Test
    @DisplayName("记住配置: receiver-cfg 保存后 today 上下文带出默认汇报对象, stale=false")
    void receiverCfgRemembered() {
        assertThat(code(post(CFG, Map.of("receiverIds", List.of(String.valueOf(recvId)))))).isEqualTo("OK");
        String today = get(READ + "?tab=today");
        assertThat(JsonPath.parse(today).read("$.data.context.receiverCfg[0].id", String.class)).isEqualTo(String.valueOf(recvId));
        assertThat(JsonPath.parse(today).read("$.data.context.receiverCfgStale", Boolean.class)).isFalse();
        assertThat(code(post(SUBMIT, Map.of("today", "在册对象可交", "receiverIds", List.of(String.valueOf(recvId)))))).isEqualTo("OK");
    }

    @Test
    @DisplayName("B1 离职档案但账号启用: 保存/提交拒 REPORT-1005; today 剔除失效默认并带 stale=true")
    void resignedReceiverRejectedAndCfgStale() {
        long resignedId = ensureBoundUser("wr_resigned", "离职汇报对象", 4);
        assertThat(code(post(CFG, Map.of("receiverIds", List.of(String.valueOf(resignedId)))))).isEqualTo("REPORT-1005");
        assertThat(code(post(SUBMIT, Map.of("today", "选离职者", "receiverIds", List.of(String.valueOf(resignedId)))))).isEqualTo("REPORT-1005");
        // 存量失效默认 (绕过写口直落库): today 丢弃失效项只留可用项, 并标 stale
        jdbc.update("insert into work_report_receiver_cfg (user_id, receivers) values (?, ?::jsonb)",
                userIdOf("wr_init"), "[{\"id\":" + recvId + ",\"name\":\"汇报对象\"},{\"id\":"
                        + resignedId + ",\"name\":\"离职汇报对象\"}]");
        String today = get(READ + "?tab=today");
        assertThat(JsonPath.parse(today).read("$.data.context.receiverCfgStale", Boolean.class)).isTrue();
        assertThat(JsonPath.parse(today).read("$.data.context.receiverCfg.length()", Integer.class)).isEqualTo(1);
        assertThat(JsonPath.parse(today).read("$.data.context.receiverCfg[0].id", String.class)).isEqualTo(String.valueOf(recvId));
    }

    @Test
    @DisplayName("B3 无档案 / 离职档案 / 账号停用 均拒 REPORT-1005 (submit 与 receiver-cfg 同闸)")
    void unavailableReceiversRejected() {
        long noEmpId = ensureUser("wr_noemp", "无档案账号", 0);
        long resignedId = ensureBoundUser("wr_resigned", "离职汇报对象", 4);
        long disabledId = ensureBoundUser("wr_disabled", "停用账号", 2);
        jdbc.update("update sys_user set status = 1 where id = ?", disabledId);
        for (long badId : List.of(noEmpId, resignedId, disabledId)) {
            String ids = String.valueOf(badId);
            assertThat(code(post(CFG, Map.of("receiverIds", List.of(ids))))).isEqualTo("REPORT-1005");
            assertThat(code(post(SUBMIT, Map.of("today", "不可用对象", "receiverIds", List.of(ids))))).isEqualTo("REPORT-1005");
        }
    }

    @Test
    @DisplayName("入参闸: 今日工作空 REPORT-1001 / 汇报对象空 REPORT-1003 (submit 与 receiver-cfg 同闸)")
    void inputGates() {
        assertThat(code(post(SUBMIT, Map.of("today", " ",
                "receiverIds", List.of(String.valueOf(recvId)))))).isEqualTo("REPORT-1001");
        assertThat(code(post(SUBMIT, Map.of("today", "有内容",
                "receiverIds", List.of())))).isEqualTo("REPORT-1003");
        assertThat(code(post(CFG, Map.of("receiverIds", List.of())))).isEqualTo("REPORT-1003");
    }

    // ---------- 旧全员统计下线 (D21) ----------

    @Test
    @DisplayName("旧全员统计已下线: tab=stats → REPORT-1007 (普通角色与管理角色同拒)")
    void statsViewRetired() {
        assertThat(code(get(READ + "?tab=stats"))).isEqualTo("REPORT-1007");
        assertThat(code(getAs(mgrCookie, READ + "?tab=stats"))).isEqualTo("REPORT-1007");
    }

    @Test
    @DisplayName("供应商基线整键不发: rows 与 context 双 null")
    void supplierWholeKeyDenied() {
        String body = getAs(supCookie, READ + "?tab=mine");
        assertThat(code(body)).isEqualTo("OK");
        Object rows = JsonPath.parse(body).read("$.data.rows");
        Object context = JsonPath.parse(body).read("$.data.context");
        assertThat(rows).isNull();
        assertThat(context).isNull();
    }

    // ---------- 夹具 ----------

    /** 首交捷径: 提交一句日报给汇报对象, 回行 id */
    private String firstSubmit(String today) {
        String res = post(SUBMIT, Map.of("today", today,
                "receiverIds", List.of(String.valueOf(recvId))));
        assertThat(code(res)).isEqualTo("OK");
        return JsonPath.parse(res).read("$.data.id", String.class);
    }

    /** 现建/复用角色 (测试库无 seed, 预置角色 key 会被兄弟用例改名, 自带角色免疫) */
    private void ensureRole(String roleKey, String name) {
        Integer count = jdbc.queryForObject(
                "select count(*) from sys_role where role_key = ?", Integer.class, roleKey);
        if (count == null || count == 0) {
            jdbc.update("insert into sys_role (name, role_key, order_num, data_scope, status, is_preset) "
                    + "values (?, ?, 999, 1, 0, false)", name, roleKey);
        }
    }

    /** 给角色 upsert 实例层载体 (base + 树点), 语义与 db/seed/auth.sql §4 同构 (WriteGate 先例) */
    private void seedRoleCarrier(String roleKey, String base, List<String> acts) {
        Long roleId = jdbc.queryForObject("select id from sys_role where role_key = ?", Long.class, roleKey);
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id = ?", roleId);
        String points = acts.stream().map(a -> "\"" + a + "\"").reduce((a, b) -> a + "," + b).orElse("");
        jdbc.update("""
                insert into sys_field_data (biz_object, biz_id, data)
                select 'sysadmin.role', id, ('{"base":"%s","points":[%s]}'::jsonb) from sys_role where role_key = ?
                """.formatted(base, points), roleKey);
    }

    /** 现建/复用账号 (不经登录; status 0 启用 / 1 停用) */
    private long ensureUser(String username, String nickname, int status) {
        List<Long> ids = jdbc.queryForList("select id from sys_user where username = ?", Long.class, username);
        if (ids.isEmpty()) {
            jdbc.update("""
                    insert into sys_user (username, nickname, user_type, status, password,
                        must_change_password, created_at, updated_at, deleted)
                    values (?, ?, 0, ?, ?, false, now(), now(), false)
                    """, username, nickname, status, passwordEncoder.encode(PASSWORD));
        } else {
            jdbc.update("update sys_user set status = ?, deleted = false where id = ?", status, ids.get(0));
        }
        return userIdOf(username);
    }

    /** 绑在册/离职员工档案 (直插 hros_employee; work_status 1~3 在册, 4 离职) */
    private long ensureBoundUser(String username, String empName, int workStatus) {
        long userId = ensureUser(username, empName, 0);
        String empNo = "WR-" + username;
        Long existing = jdbc.queryForObject(
                "select count(*) from hros_employee where emp_no = ?", Long.class, empNo);
        if (existing == null || existing == 0) {
            long deptTech = jdbc.queryForObject("select id from hros_department "
                    + "where serial_no = 'SEED-TECH' and deleted = false", Long.class);
            jdbc.update("""
                    insert into hros_employee (emp_no, emp_name, sex, department_id, work_status,
                        sys_user_id, created_at, updated_at)
                    values (?, ?, 1, ?, ?, ?, now(), now())
                    """, empNo, empName, deptTech, workStatus, userId);
        } else {
            jdbc.update("update hros_employee set deleted = false, work_status = ?, sys_user_id = ? "
                    + "where emp_no = ?", workStatus, userId, empNo);
        }
        return userId;
    }

    /** 现建/复用账号并挂角色, 回会话 cookie (造数 jdbc 直插原形; 登录段走基类单源) */
    private String loginAs(String username, String nickname, String roleKey) {
        List<Long> ids = jdbc.queryForList("select id from sys_user where username = ?", Long.class, username);
        if (ids.isEmpty()) {
            jdbc.update("""
                    insert into sys_user (username, nickname, user_type, status, password,
                        must_change_password, created_at, updated_at, deleted)
                    values (?, ?, 0, 0, ?, false, now(), now(), false)
                    """, username, nickname, passwordEncoder.encode(PASSWORD));
        }
        long userId = userIdOf(username);
        Long roleId = jdbc.queryForObject("select id from sys_role where role_key = ?", Long.class, roleKey);
        jdbc.update("delete from sys_user_role where user_id = ?", userId);
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?) "
                + "on conflict (user_id, role_id) do nothing", userId, roleId);
        return loginSession(username, PASSWORD);
    }

    private long userIdOf(String username) {
        return jdbc.queryForObject("select id from sys_user where username = ?", Long.class, username);
    }

    /** 指定会话 GET (第二账号视角; 业务失败也恒 200, 断言交给 envelope code) */
    private String getAs(String session, String path) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> rows(String json) {
        return JsonPath.parse(json).read("$.data.rows", List.class);
    }

    /** 提交通知落库行 (SettleNotifyChainTest.messageOf 同款口径) */
    private Map<String, Object> messageOf(long receiverId, String period) {
        List<Map<String, Object>> found = jdbc.queryForList(
                "select title, content, jump_url from sys_message where msg_type = 'report_submitted' "
                        + "and receiver_id = ? and content like ? order by id desc",
                receiverId, "%" + period + "%");
        assertThat(found).isNotEmpty();
        return found.get(0);
    }
}
