package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.datascope.OrgScopeConstants;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 合同人头两页 + stats 的组织数据域闸格 (governance §12): 受限账号走真 HTTP —
 * 档位 3 本部门: 两页行与 total 只算可见员工 (行裁对 hidden 员工生效);
 * 档位 2 手动清单空: 两页空页 total=0 (空集短路), stats 五计数全 0;
 * stats 五计数是列表页头卡, 与列表同账号数据范围 (2026-11-07 拍板翻转; 改前钉的是「不随数据域收窄」):
 * 受限视角「在职未签」= 未签页 total、「30 天内到期」= 已签台账到期筛选 total, 隐藏员工只进管理员全量。
 * 合同 7 键 scope=all 登录即可读, 裁剪发生在 service 层 visibleEmployeeIdsOrNull。
 * 账号 dscope- 前缀自建自清; 员工 FLOW-CSR-/FLOW-DS- 段随父夹具 purge。
 */
@Tag("data-safety")
class ContractRosterScopeTest extends ContractFlowTestSupport {

    private static final String KEYWORD = "FLOW-CSR-";
    private static final String DEPT_USER = "dscope-dept";
    private static final String MANUAL_USER = "dscope-manual";
    private static final String DS_PASSWORD = "Dscope123";
    private static final List<String> STAT_KEYS = List.of(
            "expireCount", "unsignCount", "unrenewCount", "abnormalCount", "signCount");

    @BeforeEach
    void purgeScopeAccounts() {
        jdbc.update("delete from sys_user_scope_node where user_id in "
                + "(select id from sys_user where username like 'dscope-%')");
        jdbc.update("delete from sys_user where username like 'dscope-%'");
    }

    @Test
    void deptScopeNarrowsRosterPagesAndStats() {
        long userId = ensureUser(DEPT_USER, "合同域测甲", DS_PASSWORD);
        jdbc.update("update sys_user set data_scope = ? where id = ?",
                OrgScopeConstants.SCOPE_DEPT, userId);
        seedAccountEmployee(userId);
        long visibleTerminating = onboardIn("FLOW-CSR-S1", "域见甲", deptMkt);
        long visibleNotSigned = onboardIn("FLOW-CSR-S2", "域见乙", deptMkt);
        long hiddenTerminating = onboard("FLOW-CSR-T1", "域藏甲", 0, OaTime.today().minusDays(40));
        long hiddenNotSigned = onboard("FLOW-CSR-T2", "域藏乙", 0, OaTime.today().minusDays(40));
        signId(visibleTerminating, typeId(1), "FLOW-CSR-901",
                OaTime.today().minusDays(10), OaTime.today().plusDays(200));
        signId(hiddenTerminating, typeId(1), "FLOW-CSR-902",
                OaTime.today().minusDays(10), OaTime.today().plusDays(200));
        applyLeave(visibleTerminating);
        applyLeave(hiddenTerminating);
        long removedContract = signId(hiddenNotSigned, typeId(1), "FLOW-CTR-903",
                OaTime.today().minusDays(10), OaTime.today().plusDays(200));
        assertThat(code(post("/api/personnel/contract/remove", Map.of(
                "id", String.valueOf(removedContract),
                "date", OaTime.DATE.format(OaTime.today()))))).isEqualTo("OK");

        Map<String, Object> narrowedStats = narrowedDeptView();

        Map<String, Object> fullStats = fullBaselineView();
        // 隐藏员工 T2 (技术部, 在职且唯一合同已解除) 各贡献 1 条未签 + 1 条异常: 只进全量, 不进受限
        assertThat(statOf(fullStats, "unsignCount"))
                .isGreaterThanOrEqualTo(statOf(narrowedStats, "unsignCount") + 1);
        assertThat(statOf(fullStats, "abnormalCount"))
                .isGreaterThanOrEqualTo(statOf(narrowedStats, "abnormalCount") + 1);
    }

    @Test
    void emptyManualScopeYieldsEmptyPagesAndZeroStats() {
        onboard("FLOW-CSR-E1", "域空甲", 0, OaTime.today().minusDays(30));
        long userId = ensureUser(MANUAL_USER, "合同域测空", DS_PASSWORD);
        jdbc.update("update sys_user set data_scope = ? where id = ?",
                OrgScopeConstants.SCOPE_MANUAL, userId);
        authSession(MANUAL_USER, DS_PASSWORD);
        String narrowedPage = get("/api/personnel/contract/not-signed?keyword=" + KEYWORD
                + "&page=1&size=200");
        assertThat(total(narrowedPage)).isZero();
        assertThat(rows(narrowedPage)).isEmpty();
        String terminate = get("/api/personnel/contract/need-terminate?page=1&size=200");
        assertThat(total(terminate)).isZero();
        assertThat(rows(terminate)).isEmpty();
        Map<String, Object> narrowedStats = stats();
        for (String key : STAT_KEYS) {
            assertThat(statOf(narrowedStats, key)).as(key).isZero();
        }

        // 对照: 管理员全量视角下 E1 (在职无合同) 计入在职未签 —— 受限账号的 0 来自范围收窄
        authSession(SMOKE_USER, SMOKE_PASSWORD);
        assertThat(statOf(stats(), "unsignCount")).isPositive();
    }

    // ---- 夹具 ----

    /** onboard 的部门变体: 同 save+confirm-entry, 部门自选 (试用期非目标断言面, 恒传 0) */
    private long onboardIn(String empNo, String name, long departmentId) {
        String hire = OaTime.DATE.format(OaTime.today().minusDays(30));
        String saved = post("/api/personnel/employee/save", Map.of(
                "empNo", empNo, "empName", name, "sex", 1,
                "departmentId", String.valueOf(departmentId),
                "positionId", String.valueOf(posDev),
                "hireDate", hire, "probationMonths", 0));
        assertThat(code(saved)).isEqualTo("OK");
        long id = Long.parseLong(dataValue(saved, "id"));
        assertThat(code(post("/api/personnel/employee/confirm-entry", Map.of(
                "id", String.valueOf(id), "hireDate", hire,
                "probationMonths", 0)))).isEqualTo("OK");
        return id;
    }

    /** 账号员工档 (档位 3 求部门用): 挂市场部, emp_no FLOW-DS- 段随父夹具 purge */
    private void seedAccountEmployee(long userId) {
        jdbc.update("""
                insert into hros_employee (emp_no, emp_name, sex, department_id, sys_user_id,
                    work_status, created_at, updated_at, deleted)
                OVERRIDING SYSTEM VALUE values ('FLOW-DS-ACCT', '域测档员', 1, ?, ?, 1,
                    now(), now(), false)
                """, deptMkt, userId);
    }

    /** 离职申请 (确认中 = confirm_status 0): 待解除行的进列前提 */
    private void applyLeave(long employeeId) {
        assertThat(code(post("/api/personnel/leave/apply", Map.of(
                "employeeId", String.valueOf(employeeId), "leaveType", 4, "leaveReason", 19,
                "leaveDate", OaTime.DATE.format(OaTime.today().plusDays(5)))))).isEqualTo("OK");
    }

    /** 受限视角: 两页只回可见员工 (keyword 同段); stats 页头卡 = 同账号列表条数, 返回该快照 */
    private Map<String, Object> narrowedDeptView() {
        authSession(DEPT_USER, DS_PASSWORD);
        String narrowedPage = get("/api/personnel/contract/not-signed?keyword=" + KEYWORD
                + "&page=1&size=200");
        assertThat(total(narrowedPage)).isEqualTo(1);
        assertThat(empNos(rows(narrowedPage))).containsExactly("FLOW-CSR-S2");
        List<Map<String, Object>> narrowedTerminate = rows(
                get("/api/personnel/contract/need-terminate?page=1&size=200"));
        assertThat(empNos(narrowedTerminate)).contains("FLOW-CSR-S1")
                .doesNotContain("FLOW-CSR-T1");
        Map<String, Object> narrowedStats = stats();
        assertThat(statOf(narrowedStats, "unsignCount")).isEqualTo(
                total(get("/api/personnel/contract/not-signed?page=1&size=1")));
        assertThat(statOf(narrowedStats, "expireCount")).isEqualTo(
                total(get("/api/personnel/contract/signed?expiring=1&page=1&size=1")));
        return narrowedStats;
    }

    /** 全量对照 (管理员基线): 同 keyword 两页全量可见, 返回同刻 stats 快照 */
    private Map<String, Object> fullBaselineView() {
        authSession(SMOKE_USER, SMOKE_PASSWORD);
        assertThat(total(get("/api/personnel/contract/not-signed?keyword=" + KEYWORD
                + "&page=1&size=200"))).isEqualTo(2);
        assertThat(empNos(rows(get("/api/personnel/contract/need-terminate?page=1&size=200"))))
                .contains("FLOW-CSR-S1", "FLOW-CSR-T1");
        return stats();
    }

    private static long total(String json) {
        Object value = JsonPath.parse(json).read("$.data.rows.total", Object.class);
        assertThat(value).isNotNull();
        return Long.parseLong(String.valueOf(value));
    }

    private static List<String> empNos(List<Map<String, Object>> rows) {
        return rows.stream().map(r -> String.valueOf(r.get("empNo"))).toList();
    }
}
