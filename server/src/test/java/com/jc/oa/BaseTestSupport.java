package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 基地域集成测试公共夹具 (V219) —— 照 TaskTestSupport 模式: 真 HTTP + Session Cookie。
 *
 * <p>四账号: base_pm (项目负责人, 显示名钉进项目 pm/pms)、base_leader / base_member
 * (任务负责人/成员, 各带 hros_employee 档桥 sys_user_id)、base_admin (admin)。
 * {@code @BeforeEach} 清 base_* 八表 (新域独占, 他域不碰) 与域内考勤造数行;
 * 组织边界节点/客户/项目/基地档案按编号缺则插 (prj/cus 表他域测试共用, 不能全清)。</p>
 */
public abstract class BaseTestSupport extends OaIntegrationTest {

    protected static final String PM_USER = "base_pm";
    protected static final String PM_NAME = "基地项目负责人";
    protected static final String LEADER_USER = "base_leader";
    protected static final String LEADER_NAME = "基地任务负责人";
    protected static final String MEMBER_USER = "base_member";
    protected static final String MEMBER_NAME = "基地任务成员";
    protected static final String ADMIN_USER = "base_admin";
    protected static final String PASSWORD = "BaseSmoke123";

    protected static final String BASE_SAVE = "/api/base/save";
    protected static final String BASE_STATUS = "/api/base/status";
    protected static final String TASK_SAVE = "/api/base/task/save";
    protected static final String TASKS = "/api/base/tasks";
    protected static final String TASK_CLOSE = "/api/base/task/close";
    protected static final String TASK_LEADER = "/api/base/task/leader";
    protected static final String MEMBER = "/api/base/task/member";
    protected static final String SETTLE = "/api/base/task/settle";
    protected static final String DAILY = "/api/base/task/daily";
    protected static final String FLOOR_QTY = "/api/base/task/floor-qty";
    protected static final String OVERVIEW = "/api/base/fill-overview";
    protected static final String RECON = "/api/base/settle-recon";

    protected static final long DEPT_ID = 910001L;
    protected static final long DEPT_OTHER_ID = 910002L;
    protected static final String BASE_CODE = "BASE-T1";
    /** 项目桩的项目编号 (对外 id = prj_project.code, 基地任务接口按它收发) */
    protected static final String PROJECT_CODE = "BASE-T-P";

    @Autowired
    protected JdbcTemplate jdbc;
    @Autowired
    private PasswordEncoder passwordEncoder;

    protected String pmCookie;
    protected String leaderCookie;
    protected String memberCookie;
    protected String adminCookie;
    protected long leaderEmpId;
    protected long memberEmpId;
    protected long baseId;
    protected long baseId2;

    @BeforeEach
    void establishBaseSessions() {
        cleanTables("base_task_daily_log", "base_task_settle_row", "base_task_settle_log",
                "base_task_settle", "base_task_daily", "base_task_member", "base_task",
                "base_info");
        jdbc.update("delete from hros_att_daily where employee_id in "
                + "(select id from hros_employee where emp_no like 'SEED-BT-%')");
        ensureBoundaryDept(DEPT_ID, "基地测试子公司");
        ensureBoundaryDept(910003L, "三区测试子公司");
        ensureBoundaryDept(910004L, "四区测试子公司");
        ensureBoundaryDept(DEPT_OTHER_ID, "邻区测试子公司");
        ensureUserAccount(PM_USER, PM_NAME, false);
        grantPoints(PM_USER, "base_test_pm", "act:basetask.manage", "act:base.edit");
        leaderEmpId = ensureEmployee(LEADER_USER, LEADER_NAME, DEPT_ID);
        grantPoints(LEADER_USER, "base_test_leader", "act:basetask.member");
        memberEmpId = ensureEmployee(MEMBER_USER, MEMBER_NAME, DEPT_ID);
        ensureUserAccount(ADMIN_USER, "基地管理员", true);
        pmCookie = loginSession(PM_USER, PASSWORD);
        leaderCookie = loginSession(LEADER_USER, PASSWORD);
        memberCookie = loginSession(MEMBER_USER, PASSWORD);
        adminCookie = loginSession(ADMIN_USER, PASSWORD);
        ensureProjectWithSelfCombos();
        baseId = ensureBaseRow();
        baseId2 = ensureSecondBaseRow();
        // 造数消耗了 cus_customer/prj_project 的 identity 序列; cus_customer 复位必须
        // 避开 91880001~91880008 保留桩段 (CustomerTestSupport 同款守卫) —— 无守卫的
        // max(id) 复位会把序列推进保留段, 同 fork 后跑的普通插入类撞桩 pkey
        // (2026-11-12 发版门禁 ProjectNameDupUi4Test 显形, fork 装箱顺序敏感)
        jdbc.execute("select setval(pg_get_serial_sequence('cus_customer','id'), "
                + "greatest((select coalesce(max(id), 0) from cus_customer where id < 91880000), 1))");
        resetSequence("prj_project");
    }

    /** 第二基地档案 (挂 910003; 双任务用例用 —— 项目×基地唯一, 第二任务须另一基地) */
    private long ensureSecondBaseRow() {
        jdbc.update("""
                insert into base_info (dept_id, code, name, status)
                select ?, ?, '第二测试基地', 1
                where not exists (select 1 from base_info where code = ?)
                """, 910003L, "BASE-T3", "BASE-T3");
        return jdbc.queryForObject("select id from base_info where code = 'BASE-T3'", Long.class);
    }

    /** 边界类型组织节点 (category=6 子公司; 缺则插, 供一对一挂接) */
    private void ensureBoundaryDept(long id, String name) {
        jdbc.update("""
                insert into hros_department (id, name, category, status)
                OVERRIDING SYSTEM VALUE select ?, ?, 6, 2
                where not exists (select 1 from hros_department where id = ?)
                """, id, name, id);
    }

    private void ensureUserAccount(String username, String nickname, boolean admin) {
        List<Long> ids = jdbc.queryForList("select id from sys_user where username = ?",
                Long.class, username);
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
    }

    /**
     * 功能点角色桩 (照 RolePointsGateSeed 双轨先例): 建角色 + sys_field_data 载体
     * (base=employee + points 词表) + sys_role_menu 若依索引 + 绑账号 —— 载体缺行时
     * RoleView 装配不完整, 写闸双轨任一缺即 403。
     */
    protected void grantPoints(String username, String roleKey, String... perms) {
        jdbc.update("""
                insert into sys_role (name, role_key, order_num, data_scope, status, deleted)
                select ?, ?, 99, 1, 0, false
                where not exists (select 1 from sys_role where role_key = ?)
                """, roleKey, roleKey, roleKey);
        jdbc.update("""
                delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id in
                (select id from sys_role where role_key = ? and deleted = false)
                """, roleKey);
        jdbc.update("""
                insert into sys_field_data (biz_object, biz_id, data)
                select 'sysadmin.role', id,
                       jsonb_build_object('base', 'employee',
                           'points', to_jsonb(string_to_array(?, ',')::text[]))
                from sys_role where role_key = ? and deleted = false
                """, String.join(",", perms), roleKey);
        for (String perm : perms) {
            jdbc.update("""
                    insert into sys_role_menu (role_id, menu_id)
                    select r.id, m.id from sys_role r, sys_menu m
                    where r.role_key = ? and r.deleted = false and m.perms = ?
                    on conflict (role_id, menu_id) do nothing
                    """, roleKey, perm);
        }
        jdbc.update("""
                insert into sys_user_role (user_id, role_id)
                select u.id, r.id from sys_user u, sys_role r
                where u.username = ? and r.role_key = ? and not u.deleted and not r.deleted
                on conflict (user_id, role_id) do nothing
                """, username, roleKey);
    }

    /** 员工档 + sys_user_id 桥接 (负责人/成员当事人闸的桥接列; work_status=2 正式在职) */
    protected long ensureEmployee(String username, String empName, long deptId) {
        ensureUserAccount(username, empName, false);
        long userId = jdbc.queryForObject("select id from sys_user where username = ?",
                Long.class, username);
        List<Long> ids = jdbc.queryForList("select id from hros_employee where emp_no = ?",
                Long.class, "SEED-BT-" + username);
        if (ids.isEmpty()) {
            jdbc.update("""
                    insert into hros_employee (emp_no, emp_name, sex, department_id, work_status,
                        hire_date, sys_user_id)
                    values (?, ?, 1, ?, 2, current_date - 90, ?)
                    """, "SEED-BT-" + username, empName, deptId, userId);
        } else {
            jdbc.update("update hros_employee set department_id = ?, work_status = 2, "
                    + "sys_user_id = ? where id = ?", deptId, userId, ids.get(0));
        }
        return jdbc.queryForObject("select id from hros_employee where emp_no = ?",
                Long.class, "SEED-BT-" + username);
    }

    /** 项目桩 (pm/pms = base_pm 显示名) + 两组合 self 计价行 (语音转写/条 + 短视频分类/条) */
    private void ensureProjectWithSelfCombos() {
        // 固定 id 与项目桩 91010002 配对 (桩段 9100-9199 外, 不耗 identity 也不被段清连坐)
        jdbc.update("insert into cus_customer (id, code, name, short_name, status, biz_owners, biz_owner)"
                + " OVERRIDING SYSTEM VALUE values (91010001, 'BASE-T-C', '基地测试客户', '基地测试',"
                + " 0, jsonb_build_array(?), ?) on conflict do nothing", PM_NAME, PM_NAME);
        Long custId = jdbc.queryForObject(
                "select id from cus_customer where code = 'BASE-T-C'", Long.class);
        jdbc.update("""
                insert into prj_project (id, code, name, status, customer_id, pm, pms, biz_owners,
                    biz_owner, start_on, acceptance_stages, tags, members)
                OVERRIDING SYSTEM VALUE
                select 91010002, 'BASE-T-P', '基地测试项目', 1, ?, jsonb_build_array(?),
                       jsonb_build_array(?), jsonb_build_array(?), ?, current_date,
                       '["标注"]'::jsonb, '[]'::jsonb, '[]'::jsonb
                on conflict (id) do nothing
                """, custId, PM_NAME, PM_NAME, PM_NAME, PM_NAME);
        long pid = 91010002L;
        jdbc.update("""
                insert into prj_pricing (project_id, supplier_id, data_type, unit, stage,
                    est_qty, done_qty, sort_no, ranges, base_done)
                select ?, null, x.t, x.u, '标注', 0, 0, 0, '[]'::jsonb, 0
                from (values ('语音转写', '条'), ('短视频分类', '条')) as x(t, u)
                where not exists (select 1 from prj_pricing p
                                   where p.project_id = ? and p.supplier_id is null
                                     and p.data_type = x.t and p.unit = x.u)
                """, pid, pid);
    }

    /** 基地档案桩 (挂 DEPT_ID; V221 起带名称列) */
    private long ensureBaseRow() {
        jdbc.update("""
                insert into base_info (dept_id, code, name, status)
                select ?, ?, '主测试基地', 1
                where not exists (select 1 from base_info where code = ?)
                """, DEPT_ID, BASE_CODE, BASE_CODE);
        return jdbc.queryForObject("select id from base_info where code = ?", Long.class, BASE_CODE);
    }

    /** 考勤日结造数 (status: 1 正常 / 2 迟到 / 6 请假; 只造「有行」的天, 无行天 = 无考勤记录) */
    protected void attDay(long empId, String date, int status) {
        jdbc.update("insert into hros_att_daily (employee_id, group_id, work_date, should_attend, "
                + "status) values (?, 0, ?::date, true, ?)", empId, date, status);
    }

    /** 成员绑定捷径 (leader 会话; joinDate 传 null = 今天) */
    protected void joinMember(long taskId, long empId, String joinDate) {
        Map<String, Object> body = new HashMap<>();
        body.put("taskId", taskId);
        body.put("empId", empId);
        body.put("action", 1);
        body.put("joinDate", joinDate);
        postAs(leaderCookie, MEMBER, body);
    }

    /** 日报捷径 (member 会话自填; V233 一任务一单位单量) */
    protected String daily(long taskId, String date, long empId, Object qty) {
        return dailyAs(memberCookie, taskId, date, empId, qty);
    }

    /** 日报捷径 (指定会话; leader 代改/成员自填双轨共用, V238 落痕按会话人记) */
    protected String dailyAs(String session, long taskId, String date, long empId, Object qty) {
        Map<String, Object> body = new HashMap<>();
        body.put("taskId", taskId);
        body.put("reportDate", date);
        body.put("empId", empId);
        body.put("qty", qty);
        return postAs(session, DAILY, body);
    }

    /** 保底量后设捷径 (leader 会话; V238 定案 20②) */
    protected String setFloorQty(long taskId, Object qty) {
        return postAs(leaderCookie, FLOOR_QTY, Map.of("taskId", taskId, "floorQty", qty));
    }

    /** 预期非 200 的 POST (写闸 403 面), 回 HTTP 状态码 */
    protected int statusOf(String session, String path, Object body) {
        return rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), String.class).getStatusCode().value();
    }

    protected String postAs(String session, String path, Object body) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    /** 带会话 GET (基类 get(path) 走成员 cookie; 多会话形另名 fetchAs 避夹具词表) */
    protected String fetchAs(String path, String session) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    @SuppressWarnings("unchecked")
    protected static List<Map<String, Object>> rows(String json) {
        return JsonPath.parse(json).read("$.data.rows", List.class);
    }

    protected static long idOf(Map<String, Object> row) {
        return Long.parseLong(String.valueOf(row.get("id")));
    }
}
