package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 基地访问范围、6 组功能权限与实时花名册集成与鉴权测试 (ticket 01).
 */
@Tag("data-safety")
class BaseOperatingScopeAuthTest extends BaseTestSupport {

    private static final String BASES_URL = "/api/base-operating/bases";
    private static final String ROSTER_URL = "/api/base-operating/roster";
    private static final String USER_SCOPE_URL = "/api/base-operating/user-scope";

    private static final long DEPT_HQ = 919100L;
    private static final long DEPT_A = 919101L;
    private static final long DEPT_A_SUB = 919102L;
    private static final long DEPT_B = 919103L;
    private static final long DEPT_C = 919104L;
    private static final long DEPT_A_NEW = 919105L;

    @Autowired
    private JdbcTemplate scopeJdbc;

    private long baseA;
    private long baseB;
    private long baseC;

    private long userHrId;
    private long userMgrId;
    private long empA1Id;
    private long empA2Id;
    private long empADepartedId;
    private long empB1Id;
    private long empCashierId;
    private long empNoPointId;
    private long empANewId;

    private String cookieA;
    private String cookieHr;
    private String cookieMgr;
    private String cookieCashier;
    private String cookieNoPoint;

    @BeforeEach
    void setupScopeFixtures() {
        cleanTables("base_user_scope_item", "base_user_scope");
        scopeJdbc.update("delete from hros_employee where emp_no like 'SEED-BO-%'");
        scopeJdbc.update("delete from hros_department where id between 919100 and 919109");

        insertDept(DEPT_HQ, "集团总部", 2, null);
        insertDept(DEPT_A, "常州基地分公司", 7, DEPT_HQ);
        insertDept(DEPT_A_SUB, "常州质检部", 2, DEPT_A);
        insertDept(DEPT_B, "盐城基地分公司", 7, DEPT_HQ);
        insertDept(DEPT_C, "未启用老基地子公司", 6, DEPT_HQ);
        insertDept(DEPT_A_NEW, "常州新迁分公司", 7, DEPT_HQ);

        baseA = insertBase("BASE-BO-A", "常州基地", DEPT_A, true);
        baseB = insertBase("BASE-BO-B", "盐城基地", DEPT_B, true);
        baseC = insertBase("BASE-BO-C", "未启用老基地", DEPT_C, false);

        empA1Id = insertEmployee("bo_emp_a1", "SEED-BO-A1", "常州在职甲", DEPT_A_SUB, 2, true);
        empA2Id = insertEmployee(null, "SEED-BO-A2", "常州试用乙", DEPT_A, 1, false);
        empADepartedId = insertEmployee(null, "SEED-BO-A3", "常州已离职", DEPT_A, 4, false);
        empB1Id = insertEmployee("bo_emp_b1", "SEED-BO-B1", "盐城在职丙", DEPT_B, 2, true);
        empANewId = insertEmployee(null, "SEED-BO-AN", "常州新驻员工", DEPT_A_NEW, 2, false);
        setupTestUsers();
    }

    private void setupTestUsers() {
        grantPoints("bo_emp_a1", "bo_role_view", "menu:base-operating", "act:baseoperating.view");
        cookieA = loginSession("bo_emp_a1", PASSWORD);
        insertEmployee("bo_hr", "SEED-BO-HR", "总部人事", DEPT_HQ, 2, true);
        userHrId = userIdOf("bo_hr");
        scopeJdbc.update("update sys_user set data_scope = 1 where id = ?", userHrId);
        grantPoints("bo_hr", "bo_role_view", "menu:base-operating", "act:baseoperating.view");
        cookieHr = loginSession("bo_hr", PASSWORD);
        insertEmployee("bo_mgr", "SEED-BO-MGR", "总部兼管", DEPT_HQ, 2, true);
        userMgrId = userIdOf("bo_mgr");
        grantPoints("bo_mgr", "bo_role_view", "menu:base-operating", "act:baseoperating.view");
        cookieMgr = loginSession("bo_mgr", PASSWORD);
        empCashierId = insertEmployee("bo_cashier", "SEED-BO-CSH", "常州出纳", DEPT_A, 2, true);
        grantPoints("bo_cashier", "bo_role_payconfirm", "menu:base-operating", "act:baseoperating.payconfirm");
        cookieCashier = loginSession("bo_cashier", PASSWORD);
        empNoPointId = insertEmployee("bo_nopoint", "SEED-BO-NOP", "无点员工", DEPT_A, 2, true);
        grantPoints("bo_nopoint", "bo_role_menu_only", "menu:base-operating");
        cookieNoPoint = loginSession("bo_nopoint", PASSWORD);
    }

    @AfterEach
    void cleanupScopeFixtures() {
        cleanTables("base_user_scope_item", "base_user_scope");
        scopeJdbc.update("delete from hros_employee where emp_no like 'SEED-BO-%'");
        scopeJdbc.update("delete from hros_department where id between 919100 and 919109");
    }

    @Test
    void ordinaryBaseEmployee_seesOnlyOwnBaseAndRoster_andCannotCrossBaseOrOmitBaseId() {
        List<Map<String, Object>> bases = rows(fetchAs(BASES_URL, cookieA));
        assertThat(bases).extracting(r -> String.valueOf(r.get("id")))
                .containsExactly(String.valueOf(baseA));

        String rosterJson = fetchAs(ROSTER_URL + "?baseId=" + baseA, cookieA);
        assertThat(code(rosterJson)).isEqualTo("OK");
        List<Map<String, Object>> roster = rows(rosterJson);
        assertThat(roster).extracting(r -> String.valueOf(r.get("empId")))
                .containsExactlyInAnyOrder(String.valueOf(empA1Id), String.valueOf(empA2Id),
                        String.valueOf(empCashierId), String.valueOf(empNoPointId))
                .doesNotContain(String.valueOf(empADepartedId), String.valueOf(empB1Id));
        // 花名册严禁包含任何逐人工资字段
        assertThat(roster.get(0).keySet())
                .doesNotContain("salary", "baseSalary", "netPay", "grossPay", "taxAmount");

        // 跨基地探测拒
        assertThat(code(fetchAs(ROSTER_URL + "?baseId=" + baseB, cookieA))).isEqualTo("BASEOP-1001");
        // 未启用基地拒
        assertThat(code(fetchAs(ROSTER_URL + "?baseId=" + baseC, cookieA))).isEqualTo("BASEOP-1002");
        // 空条件 (未传 baseId) 拒，绝不放宽
        assertThat(code(fetchAs(ROSTER_URL, cookieA))).isEqualTo("BASEOP-1003");
    }

    @Test
    void hrOrgScopeDoesNotExpandBaseScope_andHqConcurrentManagerGrantWorks() {
        assertThat(rows(fetchAs(BASES_URL, cookieHr))).isEmpty();
        assertThat(code(fetchAs(ROSTER_URL + "?baseId=" + baseA, cookieHr))).isEqualTo("BASEOP-1001");
        assertThat(rows(fetchAs(BASES_URL, cookieMgr))).isEmpty();
        assertThat(code(fetchAs(ROSTER_URL + "?baseId=" + baseA, cookieMgr))).isEqualTo("BASEOP-1001");
        assertThat(statusOf(cookieMgr, USER_SCOPE_URL, Map.of(
                "userId", userMgrId, "scopeMode", "ALL", "baseIds", List.of()))).isEqualTo(403);
        assertThat(code(fetchAs(USER_SCOPE_URL + "?userId=" + userMgrId, cookieMgr))).isEqualTo("BASEOP-1007");
        assertThat(code(postAs(adminCookie, USER_SCOPE_URL, Map.of(
                "userId", userMgrId, "scopeMode", "SPECIFIED", "baseIds", List.of())))).isEqualTo("BASEOP-1005");
        assertThat(code(postAs(adminCookie, USER_SCOPE_URL, Map.of(
                "userId", userMgrId, "scopeMode", "SPECIFIED", "baseIds", List.of(baseC))))).isEqualTo("BASEOP-1002");

        grantMgrScopeAndVerify();
    }

    private void grantMgrScopeAndVerify() {
        assertThat(code(postAs(adminCookie, USER_SCOPE_URL, Map.of(
                "userId", userMgrId, "scopeMode", "SPECIFIED", "baseIds", List.of(baseB))))).isEqualTo("OK");
        assertThat(rows(fetchAs(BASES_URL, cookieMgr))).extracting(r -> String.valueOf(r.get("id")))
                .containsExactly(String.valueOf(baseB));
        assertThat(rows(fetchAs(ROSTER_URL + "?baseId=" + baseB, cookieMgr)))
                .extracting(r -> String.valueOf(r.get("empId"))).containsExactly(String.valueOf(empB1Id));
        assertThat(code(fetchAs(ROSTER_URL + "?baseId=" + baseA, cookieMgr))).isEqualTo("BASEOP-1001");
        assertThat(code(postAs(adminCookie, USER_SCOPE_URL, Map.of(
                "userId", userMgrId, "scopeMode", "ALL", "baseIds", List.of())))).isEqualTo("OK");
        assertThat(rows(fetchAs(BASES_URL, cookieMgr))).extracting(r -> String.valueOf(r.get("id")))
                .containsExactlyInAnyOrder(String.valueOf(baseA), String.valueOf(baseB));
        assertThat(code(fetchAs(ROSTER_URL + "?baseId=" + baseA, cookieMgr))).isEqualTo("OK");
        assertThat(code(fetchAs(ROSTER_URL + "?baseId=" + baseC, cookieMgr))).isEqualTo("BASEOP-1002");
    }

    @Test
    void permissionPoints_blockUnauthorizedAndSegregatePayConfirmFromRoster() {
        // 无任何基地经营功能点 -> 基地列表与花名册均被拦截
        assertThat(code(fetchAs(BASES_URL, cookieNoPoint))).isEqualTo("BASEOP-1007");
        assertThat(code(fetchAs(ROSTER_URL + "?baseId=" + baseA, cookieNoPoint))).isEqualTo("BASEOP-1007");

        // 仅持「基地薪酬发放确认」的出纳可拉取基地切换器，但不能读取基地经营花名册
        assertThat(code(fetchAs(BASES_URL, cookieCashier))).isEqualTo("OK");
        assertThat(code(fetchAs(ROSTER_URL + "?baseId=" + baseA, cookieCashier))).isEqualTo("BASEOP-1007");
    }

    @Test
    void rebindBaseOrg_updatesRosterImmediatelyWithoutChangingHistoricalRecords() {
        String taskRes = postAs(pmCookie, TASK_SAVE, Map.of(
                "projectCode", PROJECT_CODE, "baseId", baseA,
                "dataType", "语音转写", "unit", "条", "stage", "标注"));
        assertThat(code(taskRes)).isEqualTo("OK");
        long taskId = Long.parseLong(String.valueOf(JsonPath.parse(taskRes).read("$.data.id", Object.class)));

        // 改绑到新分公司节点 (二次确认)
        assertThat(code(postAs(adminCookie, BASE_SAVE, Map.of(
                "id", baseA, "name", "常州基地", "deptId", DEPT_A_NEW, "status", 1, "confirmRebind", true))))
                .isEqualTo("OK");

        // 管理员实时花名册切至新子树在职员工
        List<Map<String, Object>> roster = rows(fetchAs(ROSTER_URL + "?baseId=" + baseA, adminCookie));
        assertThat(roster).extracting(r -> String.valueOf(r.get("empId")))
                .containsExactly(String.valueOf(empANewId));
        // 历史任务归属基地保持不变
        assertThat(scopeJdbc.queryForObject("select base_id from base_task where id = ?", Long.class, taskId))
                .isEqualTo(baseA);
    }

    private void insertDept(long id, String name, int category, Long parentId) {
        scopeJdbc.update("""
                insert into hros_department (id, name, category, status, parent_id)
                OVERRIDING SYSTEM VALUE values (?, ?, ?, 2, ?)
                """, id, name, category, parentId);
    }

    private long insertBase(String code, String name, long deptId, boolean operatingEnabled) {
        scopeJdbc.update("""
                insert into base_info (dept_id, code, name, status, operating_enabled)
                values (?, ?, ?, 1, ?)
                """, deptId, code, name, operatingEnabled);
        return scopeJdbc.queryForObject("select id from base_info where code = ?", Long.class, code);
    }

    private long insertEmployee(String username, String empNo, String empName, long deptId,
            int workStatus, boolean withAccount) {
        Long sysUserId = null;
        if (withAccount && username != null) {
            ensureEmployee(username, empName, deptId);
            sysUserId = userIdOf(username);
            scopeJdbc.update("delete from hros_employee where emp_no = ?", "SEED-BT-" + username);
        }
        scopeJdbc.update("""
                insert into hros_employee (emp_no, emp_name, sex, department_id, work_status,
                    hire_date, sys_user_id)
                values (?, ?, 1, ?, ?, current_date - 30, ?)
                """, empNo, empName, deptId, workStatus, sysUserId);
        return scopeJdbc.queryForObject("select id from hros_employee where emp_no = ?", Long.class, empNo);
    }

    private long userIdOf(String username) {
        return scopeJdbc.queryForObject("select id from sys_user where username = ? and deleted = false",
                Long.class, username);
    }
}
