package com.jc.oa;

import com.fasterxml.jackson.databind.JsonNode;
import com.jc.oa.hros.datascope.OrgScopeConstants;
import com.jc.oa.system.entity.SysUserEntity;
import com.jc.oa.system.mapper.SysUserMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import com.fasterxml.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 组织数据域·行裁专项 (governance §12.4): 账号挂 employee 基线 + 「本部门」档,
 * 登录打真实读端点 —— 花名册只见本部门员工, 考勤打卡只见自己部门行, 范围外行不可见。
 * 夹具 89xx 段自建自清; 组织树用 V163 种子 (常州子公司 SEED-CZ / 毕节 SEED-BJ)。
 */
@Tag("data-safety")
class OrgScopeReadGateIntegrationTest extends OaIntegrationTest {

    private static final String PFX = "89";
    private static final String USER = "dscope_gate";
    private String cookie;

    @Autowired
    private TestRestTemplate rest;
    @Autowired
    private SysUserMapper sysUserMapper;
    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void setUp() {
        clearFixtures();
    }

    @AfterEach
    void tearDown() {
        clearFixtures();
    }

    /** 花名册: 本部门档只见常州同事, 毕节行不见; 打卡流水同闸 */
    @Test
    void rosterAndPunchesNarrowedToOwnDept() {
        long cz = deptId("SEED-CZ");
        long bj = deptId("SEED-BJ");
        long gateUser = insertUser(USER, cz, OrgScopeConstants.SCOPE_DEPT);
        long mateCz = insertEmployee("8901", "可见同事", cz);
        insertEmployee("8902", "范围外同事", bj);
        insertPunch(mateCz);
        insertPunch(insertEmployee("8903", "范围外打卡人", bj));

        login(gateUser);

        JsonNode roster = getJson("/api/personnel/employees").path("data").path("rows");
        assertThat(roster.toString()).contains("可见同事").doesNotContain("范围外同事");

        JsonNode punches = getJson("/api/attendance/punches").path("data").path("rows");
        assertThat(punches.toString()).doesNotContain("范围外打卡人");
        // 打卡行按 employeeId 折员工名, 可见同事行有无取决于端点投影; 范围外必不可见是硬口径
    }

    // ---- 夹具 ----

    private void clearFixtures() {
        jdbc.update("delete from hros_att_punch where employee_id in "
                + "(select id from hros_employee where emp_no like ?)", PFX + "%");
        jdbc.update("delete from hros_employee where emp_no like ?", PFX + "%");
        jdbc.update("delete from sys_user where username like 'dscope_%'");
    }

    /** 账号 (employee 基线 + 档位) + 员工档挂部门; punchEmployee 非空 = 顺带造打卡人员工 */
    private long insertUser(String username, long deptId, int scope) {
        SysUserEntity user = new SysUserEntity();
        user.setUsername(username);
        user.setNickname("域闸测试号");
        user.setUserType(0);
        user.setStatus(0);
        user.setPassword(passwordEncoder.encode("Dscope123"));
        user.setMustChangePassword(false);
        user.setDataScope(scope);
        sysUserMapper.insert(user);
        jdbc.update("""
                insert into hros_employee (emp_no, emp_name, sex, department_id, sys_user_id,
                    work_status, created_at, updated_at, deleted)
                OVERRIDING SYSTEM VALUE values ('8900', '域闸本人', 1, ?, ?, 1, now(), now(), false)
                """, deptId, user.getId());
        jdbc.update("""
                insert into sys_user_role (user_id, role_id)
                select ?, id from sys_role where role_key = 'employee'
                """, user.getId());
        return user.getId();
    }

    private long insertEmployee(String no, String name, long deptId) {
        jdbc.update("""
                insert into hros_employee (emp_no, emp_name, sex, department_id,
                    work_status, created_at, updated_at, deleted)
                OVERRIDING SYSTEM VALUE values (?, ?, 1, ?, 1, now(), now(), false)
                """, no, name, deptId);
        return jdbc.queryForObject("select id from hros_employee where emp_no = ?",
                Long.class, no);
    }

    private void insertPunch(long employeeId) {
        jdbc.update("""
                insert into hros_att_punch (employee_id, work_date, punch_type, punched_at,
                    source, created_at, updated_at, deleted)
                OVERRIDING SYSTEM VALUE values (?, current_date, 1, now(), 1, now(), now(), false)
                """, employeeId);
    }

    private void login(long userId) {
        SysUserEntity user = sysUserMapper.selectOne(Wrappers.<SysUserEntity>lambdaQuery()
                .eq(SysUserEntity::getId, userId).last("limit 1"));
        cookie = loginSession(user.getUsername(), "Dscope123");
    }

    private long deptId(String serialNo) {
        return jdbc.queryForObject(
                "select id from hros_department where serial_no = ? and deleted = false",
                Long.class, serialNo);
    }

    private JsonNode getJson(String path) {
        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.COOKIE, cookie);
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.GET,
                new HttpEntity<>(headers), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        try {
            return new ObjectMapper().readTree(resp.getBody());
        } catch (Exception e) {
            throw new AssertionError("响应不是合法 JSON", e);
        }
    }
}
