package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.task.dto.TaskDispatchRequest;
import com.jc.oa.task.dto.TaskReminderRuleRequest;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.http.HttpEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 任务中心集成测试公共夹具 (2026-10-31 补, 此前该域零测试) —— 照 MsgTestSupport 模式: 真 HTTP + Session Cookie。
 *
 * <p>三个账号: 发起人 task_init / 目标人 task_recv 都是<b>普通账号</b> (四写端点不挂功能点、读键 task 全员可读,
 * 正好验「当事人闸与岗位无关」); 管理员 task_mgr 挂 admin (持 act:task.manage 看「全部任务」)。
 * {@code @BeforeEach} 清 V188 两表 (他域测试不碰, 全表清安全), 三人登录。请求体直接复用域 record
 * (null 字段要能发出去, Map.of 装不下 null)。</p>
 */
public abstract class TaskTestSupport extends OaIntegrationTest {

    protected static final String INIT_USER = "task_init";
    protected static final String RECV_USER = "task_recv";
    protected static final String MGR_USER = "task_mgr";
    protected static final String PASSWORD = "TaskSmoke123";

    protected static final String DISPATCH = "/api/task/dispatch";
    protected static final String EDIT = "/api/task/edit";
    protected static final String COMPLETE = "/api/task/complete";
    protected static final String RETRACT = "/api/task/retract";

    @Autowired
    protected PasswordEncoder passwordEncoder;
    @Autowired
    protected JdbcTemplate jdbc;

    protected String initCookie;
    protected String recvCookie;
    protected String mgrCookie;
    protected long initId;
    protected long recvId;
    protected long mgrId;

    @BeforeEach
    void establishTaskSessions() {
        cleanTables("task_reminder", "task_main");
        initCookie = loginAs(INIT_USER, "任务发起人", false);
        recvCookie = loginAs(RECV_USER, "任务目标人", false);
        mgrCookie = loginAs(MGR_USER, "任务管理员", true);
        initId = userIdOf(INIT_USER);
        recvId = userIdOf(RECV_USER);
        mgrId = userIdOf(MGR_USER);
    }

    /** 现建/复用账号并登录, 回 Session Cookie (造数保持 jdbc 直插原形; 登录段走基类单源) */
    private String loginAs(String username, String nickname, boolean admin) {
        List<Long> ids = jdbc.queryForList("select id from sys_user where username = ?", Long.class, username);
        if (ids.isEmpty()) {
            jdbc.update("""
                    insert into sys_user (username, nickname, user_type, status, password,
                        must_change_password, created_at, updated_at, deleted)
                    values (?, ?, 0, 0, ?, false, now(), now(), false)
                    """, username, nickname, passwordEncoder.encode(PASSWORD));
        }
        if (admin) {
            grantAdminRole(username);
        }
        return loginSession(username, PASSWORD);
    }

    protected long userIdOf(String username) {
        return jdbc.queryForObject("select id from sys_user where username = ?", Long.class, username);
    }

    /** 指定会话 POST (与基类 post(path, body) 默认会话版配对; 业务失败也恒 200, 断言交给 envelope code) */
    protected String postAs(String session, String path, Object body) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    /** GET /api/tasks?tab=&status=&keyword= 原始信封 (空参照常带, 后端按空处理) */
    protected String tasks(String cookie, String tab, String status, String keyword) {
        String url = String.format("/api/tasks?tab=%s&status=%s&keyword=%s", tab, status, keyword);
        ResponseEntity<String> resp = rest.exchange(url, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(cookie)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    /** 下发捷径: 普通紧急度、无说明; reminders 传 null = 未指定 */
    protected String dispatch(String cookie, String title, String dueAt,
            List<TaskReminderRuleRequest> reminders, Long... assigneeIds) {
        return postAs(cookie, DISPATCH, new TaskDispatchRequest(title, null, "1", dueAt, ids(assigneeIds), reminders));
    }

    protected static List<String> ids(Long... userIds) {
        return Arrays.stream(userIds).map(String::valueOf).toList();
    }

    protected static TaskReminderRuleRequest rule(String position, String value, String unit) {
        return new TaskReminderRuleRequest(position, value, unit);
    }

    /** N 天后 18:00 的分钟级线上形 (与行视图 dueAt 文案同形) */
    protected static String dueInDays(int days) {
        return OaTime.today().plusDays(days).atTime(18, 0).format(OaTime.MINUTE);
    }

    /** N 天后 18:00 的带秒线上形 (与提醒 fireAt 文案同形) */
    protected static String fireInDays(int days) {
        return OaTime.today().plusDays(days).atTime(18, 0).format(OaTime.DATE_TIME);
    }

    protected static String message(String json) {
        return JsonPath.parse(json).read("$.message", String.class);
    }

    /** 信封 $.data.rows (读端点与写回执同形) */
    @SuppressWarnings("unchecked")
    protected static List<Map<String, Object>> rows(String json) {
        return JsonPath.parse(json).read("$.data.rows", List.class);
    }

    protected static Map<String, Object> firstRow(String json) {
        return rows(json).get(0);
    }

    protected static String idOf(Map<String, Object> row) {
        return (String) row.get("id");
    }

    @SuppressWarnings("unchecked")
    protected static List<Map<String, Object>> remindersOf(Map<String, Object> row) {
        return (List<Map<String, Object>>) row.get("reminders");
    }

    /** 回执里目标人为 userId 的那一行 */
    protected static Map<String, Object> rowOfAssignee(List<Map<String, Object>> rows, long userId) {
        return rows.stream().filter(r -> String.valueOf(userId).equals(r.get("assigneeId"))).findFirst().orElseThrow();
    }

    /** 还活着的提醒计划行数: 作废走软删 (deleted=true), 裸 count(*) 会把作废行算进去 */
    protected int liveReminderCount() {
        return jdbc.queryForObject("select count(*) from task_reminder where deleted = false", Integer.class);
    }

}
