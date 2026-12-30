package com.jc.oa;

import com.jc.oa.hros.datascope.OrgDataScopeService;
import com.jc.oa.hros.datascope.OrgScopeConstants;
import com.jc.oa.hros.datascope.OrgScopeResult;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 组织数据域解析集成测试 (governance §12, 方案 D): 六档可见集 + 白名单四条。
 * 夹具走 V163 演示树 (基地运营部 SEED-BASEOPS 下六边界; 常州子公司 SEED-CZ) 只读,
 * 账号/员工走 88xx 段自建自清 (数据域闸测试互不污染)。
 */
@Tag("data-safety")
class OrgDataScopeIntegrationTest extends OaIntegrationTest {

    private static final String SEED_PFX = "88";

    @Autowired
    private OrgDataScopeService dataScope;

    /** 档位缺省 (列默认 1/null) = 全部; admin 角色恒全部 */
    @Test
    void defaultAndAdminAreUnrestricted() {
        long userId = fixture("8810", null);
        assertThat(dataScope.scopeOf(userId, "employee").restricted()).isFalse();
        long patched = fixture("8811", OrgScopeConstants.SCOPE_DEPT);
        assertThat(dataScope.scopeOf(patched, "admin").restricted()).isFalse();
    }

    /** 白名单: 无员工档且受限档 (本部门) → 空集; 非法档位 → 空集 */
    @Test
    void missingEmployeeAndIllegalScopeFailClosed() {
        long userId = fixture("8820", OrgScopeConstants.SCOPE_DEPT);
        OrgScopeResult scope = dataScope.scopeOf(userId, "employee");
        assertThat(scope.restricted()).isTrue();
        assertThat(scope.deptIds()).isEmpty();
        assertThat(scope.employeeIds()).isEmpty();
        long illegal = fixture("8821", 9);
        assertThat(dataScope.scopeOf(illegal, "employee").employeeIds()).isEmpty();
    }

    /** 档位 3 本部门: 只见常州; 档位 4 本部门及以下: 常州子树 (含子孙) */
    @Test
    void deptAndDeptSubtreeScope() {
        long czDept = deptId("SEED-CZ");
        long employee = fixtureWithEmployee("8830", czDept, OrgScopeConstants.SCOPE_DEPT);
        OrgScopeResult dept = dataScope.scopeOf(employee, "employee");
        assertThat(dept.deptIds()).containsExactly(czDept);
        // 可见员工集 = 常州子树内全部员工 (含同类其他用例的常州夹具), 至少含自己
        assertThat(dept.employeeIds()).contains(employeeIdOf("8830"));

        long subtree = fixtureWithEmployee("8831", czDept, OrgScopeConstants.SCOPE_DEPT_SUBTREE);
        OrgScopeResult sub = dataScope.scopeOf(subtree, "employee");
        assertThat(sub.deptIds()).contains(czDept);
        assertThat(sub.deptIds().size()).isGreaterThanOrEqualTo(1);
        assertThat(sub.employeeIds()).contains(employeeIdOf("8831"));
    }

    /** 档位 6 所在分公司子树: 常州人见常州子树; 总部人 (技术部, 无边界祖先) 回落全部 */
    @Test
    void branchScopeAndHqFallback() {
        long cz = fixtureWithEmployee("8840", deptId("SEED-CZ"), OrgScopeConstants.SCOPE_BRANCH);
        OrgScopeResult czScope = dataScope.scopeOf(cz, "employee");
        assertThat(czScope.restricted()).isTrue();
        assertThat(czScope.deptIds()).contains(deptId("SEED-CZ"));

        long hq = fixtureWithEmployee("8841", deptId("SEED-TECH"), OrgScopeConstants.SCOPE_BRANCH);
        assertThat(dataScope.scopeOf(hq, "employee").restricted()).isFalse();
    }

    /** 档位 5 仅个人: 员工集 = 自己; 组织集 null (招聘面全拒) */
    @Test
    void ownOnlyScope() {
        long self = fixtureWithEmployee("8850", deptId("SEED-CZ"), OrgScopeConstants.SCOPE_OWN);
        OrgScopeResult scope = dataScope.scopeOf(self, "employee");
        assertThat(scope.employeeIds()).containsExactly(employeeIdOf("8850"));
        assertThat(scope.deptIds()).isNull();
    }

    /** 档位 2 手动清单: 勾基地运营部 = 六基地子树并集; 空清单 = 空集 */
    @Test
    void manualScope() {
        long userId = fixture("8860", OrgScopeConstants.SCOPE_MANUAL);
        jdbc.update("insert into sys_user_scope_node (user_id, dept_id) values (?, ?)",
                userId, deptId("SEED-BASEOPS"));
        OrgScopeResult scope = dataScope.scopeOf(userId, "employee");
        assertThat(scope.restricted()).isTrue();
        assertThat(scope.deptIds()).contains(deptId("SEED-ZJK"), deptId("SEED-CZ"),
                deptId("SEED-ZQ"));

        long empty = fixture("8861", OrgScopeConstants.SCOPE_MANUAL);
        assertThat(dataScope.scopeOf(empty, "employee").employeeIds()).isEmpty();
    }

    // ---- 夹具 ----

    /** 账号 + 档位; employeeNo 同时作员工姓名占位; 档位 null = 不设 (列默认 1) */
    private long fixture(String no, Integer scope) {
        long userId = insertUserOnly(no);
        if (scope != null) {
            jdbc.update("update sys_user set data_scope = ? where id = ?", scope, userId);
        }
        return userId;
    }

    /** 账号 + 员工档 (挂部门) + 档位; 返回 userId */
    private long fixtureWithEmployee(String no, long deptId, int scope) {
        long userId = insertUserOnly(no);
        jdbc.update("""
                insert into hros_employee (emp_no, emp_name, sex, department_id, sys_user_id,
                    work_status, created_at, updated_at, deleted)
                OVERRIDING SYSTEM VALUE values (?, ?, 1, ?, ?, 1, now(), now(), false)
                """, SEED_PFX + no, "域测" + no, deptId, userId);
        jdbc.update("update sys_user set data_scope = ? where id = ?", scope, userId);
        return userId;
    }

    private long insertUserOnly(String suffix) {
        jdbc.update("""
                insert into sys_user (username, nickname, user_type, password, status,
                    must_change_password, pwd_wrong_count, created_at, updated_at, deleted)
                OVERRIDING SYSTEM VALUE values (?, ?, 0, 'x', 0, false, 0, now(), now(), false)
                """, "dscope_" + suffix, "域测" + suffix);
        return jdbc.queryForObject(
                "select id from sys_user where username = ?", Long.class, "dscope_" + suffix);
    }

    private long employeeIdOf(String no) {
        return jdbc.queryForObject("select id from hros_employee where emp_no = ? and deleted = false",
                Long.class, SEED_PFX + no);
    }

    private long deptId(String serialNo) {
        return jdbc.queryForObject(
                "select id from hros_department where serial_no = ? and deleted = false",
                Long.class, serialNo);
    }
}
