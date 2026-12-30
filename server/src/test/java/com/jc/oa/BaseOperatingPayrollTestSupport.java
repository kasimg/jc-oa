package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 基地薪酬三层隔离、权限范围、初始化与月度计算集成测试夹具 (ticket 07).
 */
public abstract class BaseOperatingPayrollTestSupport extends BaseTestSupport {

    protected static final String PREFIX = "/api/base-operating/payroll";
    protected static final String ATT_PREFIX = "/api/base-operating/attendance";
    protected static final String HQ_ARCHIVE_SAVE = "/api/payroll/archive/save";
    protected static final String HQ_ARCHIVES = "/api/payroll/archives";
    protected static final String TOGGLE_URL = "/api/base/operating/toggle";
    protected static final String USER_SCOPE_URL = "/api/base-operating/user-scope";
    protected static final String PARAM_BASE_ID = "?baseId=";

    protected static final long DEPT_HQ = 919200L;
    protected static final long DEPT_A = 919201L;
    protected static final long DEPT_A_SUB = 919202L;
    protected static final long DEPT_B = 919203L;
    protected static final long DEPT_C = 919204L;
    protected static final String CODE_A = "BASE-BOP-A";
    protected static final String CODE_B = "BASE-BOP-B";
    protected static final String CODE_C = "BASE-BOP-C";
    protected static final String EMP_PREFIX = "SEED-BOP-%";
    protected static final String ATT_NAME_PREFIX = "BOP-ATT-%";

    @Autowired
    protected JdbcTemplate bopJdbc;

    protected long baseA;
    protected long baseB;
    protected long baseC;
    protected long empA1Id;
    protected long empA2Id;
    protected long empB1Id;
    protected long empC1Id;
    protected long userMgrId;
    protected String cookiePayrollA;
    protected String cookieViewOnly;
    protected String cookiePayConfirm;
    protected String cookieHqPayroll;
    protected String cookieMgr;

    @BeforeEach
    void setupBopPayrollFixtures() {
        cleanBopData();
        insertDept(DEPT_HQ, "基地薪资测试总部", 2, null);
        insertDept(DEPT_A, "常州基地测试部", 7, DEPT_HQ);
        insertDept(DEPT_A_SUB, "常州质检分组", 2, DEPT_A);
        insertDept(DEPT_B, "盐城基地测试部", 7, DEPT_HQ);
        insertDept(DEPT_C, "老基地未启用部门", 6, DEPT_HQ);

        baseA = insertBase(CODE_A, "常州测试基地", DEPT_A, false);
        baseB = insertBase(CODE_B, "盐城测试基地", DEPT_B, false);
        baseC = insertBase(CODE_C, "未启用老基地", DEPT_C, false);

        empA1Id = insertEmp("bop_pay_a1", "SEED-BOP-A1", "常州甲", DEPT_A_SUB, true);
        empA2Id = insertEmp(null, "SEED-BOP-A2", "常州乙", DEPT_A, false);
        empB1Id = insertEmp("bop_pay_b1", "SEED-BOP-B1", "盐城丙", DEPT_B, true);
        empC1Id = insertEmp(null, "SEED-BOP-C1", "老基地丁", DEPT_C, false);

        grantPoints("bop_pay_a1", "bop_role_payroll", "menu:base-operating", "act:baseoperating.payroll");
        cookiePayrollA = loginSession("bop_pay_a1", PASSWORD);
        setupOtherAccounts();
    }

    private void setupOtherAccounts() {
        insertEmp("bop_viewer", "SEED-BOP-VW", "只读员工", DEPT_A, true);
        grantPoints("bop_viewer", "bop_role_view", "menu:base-operating", "act:baseoperating.view");
        cookieViewOnly = loginSession("bop_viewer", PASSWORD);

        insertEmp("bop_confirm", "SEED-BOP-CF", "发薪出纳", DEPT_A, true);
        grantPoints("bop_confirm", "bop_role_payconf", "menu:base-operating", "act:baseoperating.payconfirm");
        cookiePayConfirm = loginSession("bop_confirm", PASSWORD);

        insertEmp("bop_hq_hr", "SEED-BOP-HR", "总部薪酬专员", DEPT_HQ, true);
        long hrId = userIdOf("bop_hq_hr");
        bopJdbc.update("update sys_user set data_scope = 1 where id = ?", hrId);
        grantPoints("bop_hq_hr", "bop_role_hq_pay",
                "menu:payroll", "page:payroll", "act:payroll.view", "act:payroll.archive.edit",
                "act:payroll.item.edit", "act:payroll.template.edit", "act:payroll.group.edit",
                "act:payroll.monthly.edit");
        cookieHqPayroll = loginSession("bop_hq_hr", PASSWORD);

        insertEmp("bop_mgr", "SEED-BOP-MGR", "总部基地兼管", DEPT_HQ, true);
        userMgrId = userIdOf("bop_mgr");
        bopJdbc.update("update sys_user set data_scope = 3 where id = ?", userMgrId);
        grantPoints("bop_mgr", "bop_role_mgr_pay", "menu:base-operating",
                "act:baseoperating.view", "act:baseoperating.payroll");
        cookieMgr = loginSession("bop_mgr", PASSWORD);
    }

    @AfterEach
    void cleanBopData() {
        cleanTables("base_user_scope_item", "base_user_scope");
        for (String t : List.of("hros_sal_op_log", "hros_sal_monthly_edit_log", "hros_sal_slip_row",
                "hros_sal_slip_batch", "hros_sal_pay_batch", "hros_sal_settlement", "hros_sal_monthly",
                "hros_sal_group_month", "hros_sal_group", "hros_sal_archive", "hros_sal_template", "hros_sal_item")) {
            bopJdbc.update("delete from " + t + " where zone = 2");
        }
        bopJdbc.update("delete from hros_sal_archive where employee_id in "
                + "(select id from hros_employee where emp_no like ?)", EMP_PREFIX);
        bopJdbc.update("delete from hros_soc_record where employee_id in "
                + "(select id from hros_employee where emp_no like ?)", EMP_PREFIX);
        bopJdbc.update("delete from hros_att_group_month_member where employee_id in "
                + "(select id from hros_employee where emp_no like ?)", EMP_PREFIX);
        bopJdbc.update("delete from hros_att_group_month where group_id in "
                + "(select id from hros_att_group where name like ?)", ATT_NAME_PREFIX);
        bopJdbc.update("delete from hros_att_group_member where employee_id in "
                + "(select id from hros_employee where emp_no like ?)", EMP_PREFIX);
        bopJdbc.update("delete from hros_att_monthly where employee_id in "
                + "(select id from hros_employee where emp_no like ?)", EMP_PREFIX);
        bopJdbc.update("delete from hros_att_group where name like ?", ATT_NAME_PREFIX);
        bopJdbc.update("delete from hros_employee where emp_no like ?", EMP_PREFIX);
        bopJdbc.update("delete from hros_department where id between 919200 and 919209");
    }

    protected void toggleOperating(long baseId, boolean enabled) {
        String resp = postAs(adminCookie, TOGGLE_URL, Map.of("id", baseId, "operatingEnabled", enabled));
        assertThat(code(resp)).as(resp).isEqualTo("OK");
    }

    protected String uploadXlsx(String session, String url, byte[] bytes, String fileName) {
        MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("file", new ByteArrayResource(bytes) {
            @Override
            public String getFilename() {
                return fileName;
            }
        });
        HttpHeaders headers = cookieHeader(session);
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        ResponseEntity<String> resp = rest.exchange(url, HttpMethod.POST,
                new HttpEntity<>(form, headers), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    protected void insertDept(long id, String name, int category, Long parentId) {
        bopJdbc.update("""
                insert into hros_department (id, name, category, status, parent_id)
                OVERRIDING SYSTEM VALUE values (?, ?, ?, 2, ?)
                """, id, name, category, parentId);
    }

    protected long insertBase(String code, String name, long deptId, boolean operatingEnabled) {
        bopJdbc.update("""
                insert into base_info (dept_id, code, name, status, operating_enabled)
                values (?, ?, ?, 1, ?)
                """, deptId, code, name, operatingEnabled);
        return bopJdbc.queryForObject("select id from base_info where code = ?", Long.class, code);
    }

    protected long insertEmp(String username, String empNo, String empName, long deptId, boolean withAcc) {
        Long sysUserId = null;
        if (withAcc && username != null) {
            ensureEmployee(username, empName, deptId);
            sysUserId = userIdOf(username);
            bopJdbc.update("delete from hros_employee where emp_no = ?", "SEED-BT-" + username);
        }
        bopJdbc.update("""
                insert into hros_employee (emp_no, emp_name, sex, department_id, work_status,
                    hire_date, sys_user_id)
                values (?, ?, 1, ?, 2, current_date - 90, ?)
                """, empNo, empName, deptId, sysUserId);
        return bopJdbc.queryForObject("select id from hros_employee where emp_no = ?", Long.class, empNo);
    }

    protected long userIdOf(String username) {
        return bopJdbc.queryForObject("select id from sys_user where username = ? and deleted = false",
                Long.class, username);
    }

    protected static List<Map<String, Object>> rowList(String json) {
        return JsonPath.parse(json).read("$.data.rows");
    }
}
