package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.OaTime;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Ticket 04 基地经营任务与量结集成测试公共夹具。
 */
@SuppressWarnings("unchecked")
abstract class BaseOperatingTaskTestSupport extends BaseTestSupport {

    static final String OP_TASK_OPTIONS = "/api/base-operating/tasks/options";
    static final String OP_TASK_DETAIL = "/api/base-operating/tasks/detail";
    static final String OP_TASK_RECON = "/api/base-operating/tasks/reconciliation";
    static final String OP_TASK_DAILY_LOGS = "/api/base-operating/tasks/daily-logs";
    static final String OP_TASK_SAVE = "/api/base-operating/tasks/save";
    static final String OP_TASK_MEMBER = "/api/base-operating/tasks/member";
    static final String OP_TASK_DAILY = "/api/base-operating/tasks/daily";
    static final String OP_TASK_SETTLE = "/api/base-operating/tasks/settle";
    static final String OP_TASK_UNLOCK = "/api/base-operating/tasks/unlock";

    static final long DEPT_HQ = 919400L;
    static final long DEPT_BASE_A = 919401L;
    static final long DEPT_BASE_B = 919402L;
    static final long DEPT_BASE_C = 919403L;

    protected long opBaseA;
    protected long opBaseB;
    protected long opBaseDisabledC;
    protected long empBaseA;
    protected long empLeadA;
    protected long empHq;
    protected long empBaseB;
    protected String leadACookie;
    protected String empACookie;
    protected String pmOpCookie;
    protected long detail1Id;
    protected long detail2Id;
    protected long detail3Id;
    protected long projectId;

    @Autowired
    protected PasswordEncoder testPasswordEncoder;

    @BeforeEach
    void setupOperatingTaskFixtures() {
        OaTime.pinForTest(YearMonth.of(2026, 12).atDay(20).atTime(10, 0));
        cleanOperatingTaskData();
        seedDeptsAndBases();
        seedUsers();
        seedProjectAndMountedDetails();
    }

    @AfterEach
    void releaseClockAndCleanup() {
        OaTime.pinForTest(null);
        cleanOperatingTaskData();
    }

    protected void cleanOperatingTaskData() {
        cleanTables("base_op_task_settle_daily", "base_op_task_settle");
        for (String table : List.of("prj_pricing_base", "prj_pricing", "prj_pricing_line", "prj_customer_pricing")) {
            jdbc.update("delete from " + table + " where project_id in (select id from prj_project where code = ?)",
                    PROJECT_CODE);
        }
        jdbc.update("delete from hros_att_daily where employee_id in (select id from hros_employee where emp_no like 'SEED-BOT-%')");
        jdbc.update("delete from hros_att_monthly where employee_id in (select id from hros_employee where emp_no like 'SEED-BOT-%')");
        jdbc.update("delete from hros_employee where emp_no like 'SEED-BOT-%'");
        jdbc.update("delete from hros_department where id between 919400 and 919410");
    }

    protected void seedDeptsAndBases() {
        insertDept(DEPT_HQ, "经营总部", 2, null);
        insertDept(DEPT_BASE_A, "经营基地甲", 7, DEPT_HQ);
        insertDept(DEPT_BASE_B, "经营基地乙", 7, DEPT_HQ);
        insertDept(DEPT_BASE_C, "停用经营基地丙", 7, DEPT_HQ);
        opBaseA = insertBase("BASE-BOT-A", "经营基地甲", DEPT_BASE_A, true);
        opBaseB = insertBase("BASE-BOT-B", "经营基地乙", DEPT_BASE_B, true);
        opBaseDisabledC = insertBase("BASE-BOT-C", "停用经营基地丙", DEPT_BASE_C, false);
    }

    protected void seedUsers() {
        empLeadA = insertEmp("bot_lead_a", "SEED-BOT-1", "甲基地组长", DEPT_BASE_A);
        grantPoints("bot_lead_a", "bot_role_lead_a", "menu:base-operating",
                "act:baseoperating.view", "act:baseoperating.task");
        leadACookie = loginSession("bot_lead_a", PASSWORD);
        empBaseA = insertEmp("bot_emp_a", "SEED-BOT-2", "甲基地员工", DEPT_BASE_A);
        empACookie = loginSession("bot_emp_a", PASSWORD);
        empHq = insertEmp("bot_emp_hq", "SEED-BOT-3", "总部支援员工", DEPT_HQ);
        empBaseB = insertEmp("bot_emp_b", "SEED-BOT-4", "乙基地支援员工", DEPT_BASE_B);
        insertEmp("bot_pm", "SEED-BOT-5", PM_NAME, DEPT_HQ);
        grantPoints("bot_pm", "bot_role_pm", "act:project.party", "act:project.price", "act:basetask.manage");
        pmOpCookie = loginSession("bot_pm", PASSWORD);
    }

    protected void seedProjectAndMountedDetails() {
        projectId = jdbc.queryForObject("select id from prj_project where code = ?", Long.class, PROJECT_CODE);
        jdbc.update("insert into prj_customer_pricing (project_id, data_type, unit, sort_no) values (?, '语音转写', '条', 1)", projectId);
        long cpId = jdbc.queryForObject("select id from prj_customer_pricing where project_id = ? and deleted = false limit 1",
                Long.class, projectId);
        jdbc.update("insert into prj_pricing_line (project_id, stage, customer_pricing_id, sort_no) values (?, '标注', ?, 1)",
                projectId, cpId);
        long lineId = jdbc.queryForObject("select id from prj_pricing_line where project_id = ? and deleted = false limit 1",
                Long.class, projectId);
        jdbc.update("""
                insert into prj_pricing (project_id, parent_line_id, customer_pricing_id, supplier_id,
                    data_type, unit, stage, sort_no, disabled)
                values (?, ?, ?, null, '语音转写', '条', '标注', 1, false),
                       (?, ?, ?, null, '短视频分类', '条', '标注', 2, false),
                       (?, ?, ?, null, '文本情感', '条', '标注', 3, false)
                """, projectId, lineId, cpId, projectId, lineId, cpId, projectId, lineId, cpId);
        List<Long> ids = jdbc.queryForList(
                "select id from prj_pricing where project_id = ? and supplier_id is null and deleted = false order by sort_no",
                Long.class, projectId);
        detail1Id = ids.get(0);
        detail2Id = ids.get(1);
        detail3Id = ids.get(2);
        jdbc.update("""
                insert into prj_pricing_base (project_id, execution_detail_id, base_id, customer_pricing_id, ap_price, sort_no)
                values (?, ?, ?, ?, 1.5000, 1)
                """, projectId, detail1Id, opBaseA, cpId);
    }

    protected long createOperatingTask(String cookie, long targetBaseId, long detailId,
            boolean calcPerf, long leaderId) {
        String resp = postAs(cookie, OP_TASK_SAVE, Map.of(
                "projectCode", PROJECT_CODE, "baseId", targetBaseId,
                "pricingDetailId", detailId, "calcPerf", calcPerf, "leaderEmpId", leaderId));
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        return idOf(resp);
    }

    protected String addOperatingMember(long taskId, long empId, String joinDate) {
        String resp = postAs(leadACookie, OP_TASK_MEMBER, Map.of(
                "taskId", taskId, "empId", empId, "action", 1, "joinDate", joinDate));
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        return resp;
    }

    protected long createLegacyTaskWithDaily(String ymDate, int qty, boolean settleMonth) {
        String legacyResp = postAs(pmCookie, TASK_SAVE, Map.of(
                "projectCode", PROJECT_CODE, "baseId", baseId,
                "dataType", "语音转写", "unit", "条", "stage", "标注", "leaderEmpId", leaderEmpId));
        long legacyId = idOf(legacyResp);
        joinMember(legacyId, memberEmpId, "2026-11-01");
        assertThat(code(daily(memberCookie, legacyId, ymDate, memberEmpId, qty))).isEqualTo("OK");
        if (settleMonth) {
            assertThat(code(postAs(leaderCookie, SETTLE, Map.of("taskId", legacyId, "ym", ymDate.substring(0, 7)))))
                    .isEqualTo("OK");
        }
        return legacyId;
    }

    protected Map<String, Map<String, Object>> reconCellsByDate(long taskId, String ym) {
        Map<String, Object> recon = (Map<String, Object>) rows(
                fetchAs(OP_TASK_RECON + "?taskId=" + taskId + "&ym=" + ym, leadACookie)).get(0);
        List<Map<String, Object>> members = (List<Map<String, Object>>) recon.get("members");
        assertThat(members).hasSize(1);
        assertThat(members.get(0).get("hasDiscrepancy")).isEqualTo(true);
        Map<String, Map<String, Object>> byDate = new LinkedHashMap<>();
        for (Map<String, Object> c : (List<Map<String, Object>>) members.get(0).get("cells")) {
            byDate.put(String.valueOf(c.get("date")), c);
        }
        return byDate;
    }

    protected long idOf(String json) {
        return Long.parseLong(String.valueOf(JsonPath.parse(json).read("$.data.id", Object.class)));
    }

    protected String daily(String cookie, long taskId, String date, long empId, int qty) {
        return postAs(cookie, DAILY, Map.of(
                "taskId", taskId, "reportDate", date, "empId", empId, "qty", qty));
    }

    private void insertDept(long id, String name, int category, Long parentId) {
        jdbc.update("""
                insert into hros_department (id, parent_id, name, category, status)
                overriding system value values (?, ?, ?, ?, 2)
                """, id, parentId, name, category);
    }

    private long insertBase(String code, String name, long deptId, boolean operatingEnabled) {
        jdbc.update("insert into base_info (dept_id, code, name, status, operating_enabled) values (?, ?, ?, 1, ?)",
                deptId, code, name, operatingEnabled);
        return jdbc.queryForObject("select id from base_info where code = ?", Long.class, code);
    }

    protected long insertEmp(String username, String empNo, String empName, long deptId) {
        if (jdbc.queryForList("select id from sys_user where username = ?", Long.class, username).isEmpty()) {
            jdbc.update("""
                    insert into sys_user (username, nickname, user_type, status, password,
                        must_change_password, created_at, updated_at, deleted)
                    values (?, ?, 0, 0, ?, false, now(), now(), false)
                    """, username, empName, testPasswordEncoder.encode(PASSWORD));
        }
        long userId = jdbc.queryForObject("select id from sys_user where username = ?", Long.class, username);
        jdbc.update("""
                insert into hros_employee (emp_no, emp_name, sex, department_id, work_status, hire_date, sys_user_id)
                values (?, ?, 1, ?, 2, current_date - 90, ?)
                """, empNo, empName, deptId, userId);
        return jdbc.queryForObject("select id from hros_employee where emp_no = ?", Long.class, empNo);
    }
}
