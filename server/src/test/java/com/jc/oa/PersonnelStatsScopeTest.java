package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.datascope.OrgScopeConstants;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 花名册 / 转正 / 离职三页页头卡的组织数据域闸格 (governance §12.2, 2026-11-07 拍板
 * 「列表页的页头统计卡与列表同数据范围」): 档位 3 本部门账号走真 HTTP, 卡上的数 = 同账号看到的列表条数 ——
 * 花名册七卡 (roster/stats) 对花名册各筛选 total; 转正四卡对试用期员工列表 total 与试用到期提醒行;
 * 离职五卡对待离职列表 total / 行离职日与已离职列表 total。技术部隐藏员工只进管理员全量。
 * 账号 dscope- 前缀自建自清; 员工 FLOW-PSS- / FLOW-DS- 段随父夹具 purge。
 */
@Tag("data-safety")
class PersonnelStatsScopeTest extends PersonnelFlowTestSupport {

    private static final String DEPT_USER = "dscope-pstats";
    private static final String DS_PASSWORD = "Dscope123";
    private static final String ROSTER_STATS = "/api/personnel/roster/stats";
    private static final String ROSTER = "/api/personnel/roster?page=1&size=1";
    private static final String EMPLOYEES = "/api/personnel/employees?page=1&size=1&workStatus=";
    private static final String PROBATION_STATS = "/api/personnel/employee/probation-stats";
    private static final String DEPARTURE_STATS = "/api/personnel/leave/departure-stats";

    @BeforeEach
    void purgeScopeAccounts() {
        jdbc.update("delete from sys_user_scope_node where user_id in "
                + "(select id from sys_user where username like 'dscope-%')");
        jdbc.update("delete from sys_user where username like 'dscope-%'");
    }

    @Test
    void rosterCardsEqualVisibleListTotals() {
        deptScopedUser();
        onboardMkt("FLOW-PSS-V1", "卡见甲", 3, OaTime.today().minusDays(30));
        onboardMkt("FLOW-PSS-V2", "卡见乙", 0, OaTime.today().minusDays(30));
        onboard("FLOW-PSS-H1", "卡藏甲", 3, OaTime.today().minusDays(30));
        onboard("FLOW-PSS-H2", "卡藏乙", 0, OaTime.today().minusDays(30));

        authSession(DEPT_USER, DS_PASSWORD);
        Map<String, Object> cards = view(get(ROSTER_STATS));
        assertThat(num(cards, "onDuty")).isEqualTo(total(get(ROSTER)));
        assertThat(num(cards, "probation")).isEqualTo(total(get(ROSTER + "&workStatus=1")));
        assertThat(num(cards, "formal")).isEqualTo(total(get(ROSTER + "&workStatus=2")));
        assertThat(num(cards, "preLeave")).isEqualTo(total(get(ROSTER + "&workStatus=3")));
        assertThat(num(cards, "fullTime")).isEqualTo(total(get(ROSTER + "&workType=0")));
        assertThat(num(cards, "intern")).isEqualTo(total(get(ROSTER + "&workType=1")));
        assertThat(num(cards, "other")).isEqualTo(total(get(ROSTER + "&workType=2,3,4")));
        // 账号本人档 + V1 (试用) + V2 (正式) 都挂市场部, 在可见集内
        assertThat(num(cards, "onDuty")).isGreaterThanOrEqualTo(3);

        authSession(SMOKE_USER, SMOKE_PASSWORD);
        Map<String, Object> full = view(get(ROSTER_STATS));
        // 技术部 H1 (试用) / H2 (正式) 只进管理员全量
        assertThat(num(full, "onDuty")).isGreaterThanOrEqualTo(num(cards, "onDuty") + 2);
        assertThat(num(full, "probation")).isGreaterThanOrEqualTo(num(cards, "probation") + 1);
        assertThat(num(full, "formal")).isGreaterThanOrEqualTo(num(cards, "formal") + 1);
    }

    @Test
    void probationAndDepartureCardsEqualVisibleListTotals() {
        deptScopedUser();
        // 入职 120 天前 + 试用 3 个月 → 应转正日约 30 天前 = 超期未转正
        LocalDate longAgo = OaTime.today().minusDays(120);
        onboardMkt("FLOW-PSS-V1", "卡见甲", 3, longAgo);
        long visibleLeaving = onboardMkt("FLOW-PSS-V2", "卡见乙", 0, OaTime.today().minusDays(30));
        onboard("FLOW-PSS-H1", "卡藏甲", 3, longAgo);
        long hiddenLeaving = onboard("FLOW-PSS-H2", "卡藏乙", 0, OaTime.today().minusDays(30));
        applyLeave(visibleLeaving, OaTime.today().minusDays(1));
        applyLeave(hiddenLeaving, OaTime.today().minusDays(1));

        authSession(DEPT_USER, DS_PASSWORD);
        Map<String, Object> probation = view(get(PROBATION_STATS));
        assertThat(num(probation, "total")).isEqualTo(total(get(EMPLOYEES + "1")));
        List<Long> daysLeft = plainRows(get("/api/personnel/employee/probations")).stream()
                .map(r -> Long.parseLong(String.valueOf(r.get("daysLeft")))).toList();
        assertThat(num(probation, "overdue")).isPositive()
                .isEqualTo(daysLeft.stream().filter(d -> d < 0).count());
        assertThat(num(probation, "dueToday")).isEqualTo(daysLeft.stream().filter(d -> d == 0).count());
        assertThat(num(probation, "within30")).isEqualTo(daysLeft.stream().filter(d -> d > 0).count());

        Map<String, Object> departure = view(get(DEPARTURE_STATS));
        String onLeave = get("/api/personnel/leave/on-leave-list?page=1&size=200");
        assertThat(num(departure, "pending")).isEqualTo(total(onLeave));
        assertThat(num(departure, "left")).isEqualTo(total(get(EMPLOYEES + "4")));
        List<LocalDate> leaveDates = rows(onLeave).stream()
                .map(r -> LocalDate.parse(String.valueOf(r.get("leaveDate")), OaTime.DATE)).toList();
        assertThat(num(departure, "overdue")).isPositive()
                .isEqualTo(leaveDates.stream().filter(d -> d.isBefore(OaTime.today())).count());

        authSession(SMOKE_USER, SMOKE_PASSWORD);
        Map<String, Object> fullProbation = view(get(PROBATION_STATS));
        Map<String, Object> fullDeparture = view(get(DEPARTURE_STATS));
        // 技术部 H1 (超期试用) / H2 (昨日离职单) 只进管理员全量
        assertThat(num(fullProbation, "total")).isGreaterThanOrEqualTo(num(probation, "total") + 1);
        assertThat(num(fullProbation, "overdue")).isGreaterThanOrEqualTo(num(probation, "overdue") + 1);
        assertThat(num(fullDeparture, "pending")).isGreaterThanOrEqualTo(num(departure, "pending") + 1);
        assertThat(num(fullDeparture, "overdue")).isGreaterThanOrEqualTo(num(departure, "overdue") + 1);
    }

    // ---- 夹具 ----

    /** 档位 3 本部门账号 + 本人员工档挂市场部 (emp_no FLOW-DS- 段随父夹具 purge) */
    private void deptScopedUser() {
        long userId = ensureUser(DEPT_USER, "人事卡域测", DS_PASSWORD);
        jdbc.update("update sys_user set data_scope = ? where id = ?",
                OrgScopeConstants.SCOPE_DEPT, userId);
        jdbc.update("""
                insert into hros_employee (emp_no, emp_name, sex, department_id, sys_user_id,
                    work_status, created_at, updated_at, deleted)
                OVERRIDING SYSTEM VALUE values ('FLOW-DS-PSS', '卡域档员', 1, ?, ?, 1,
                    now(), now(), false)
                """, deptMkt, userId);
    }

    /** onboard 的市场部变体 (可见侧): 同 save + confirm-entry, probation=0 → 正式, >0 → 试用 */
    private long onboardMkt(String empNo, String name, int probationMonths, LocalDate hireDate) {
        String hire = OaTime.DATE.format(hireDate);
        String saved = post("/api/personnel/employee/save", Map.of(
                "empNo", empNo, "empName", name, "sex", 1,
                "departmentId", String.valueOf(deptMkt),
                "positionId", String.valueOf(posDev),
                "hireDate", hire, "probationMonths", probationMonths));
        assertThat(code(saved)).isEqualTo("OK");
        long id = Long.parseLong(dataValue(saved, "id"));
        assertThat(code(post("/api/personnel/employee/confirm-entry", Map.of(
                "id", String.valueOf(id), "hireDate", hire,
                "probationMonths", probationMonths)))).isEqualTo("OK");
        return id;
    }

    /** 离职申请 (待确认单, 员工即置 3 待离职); 离职日给过去 = 超期未离职 */
    private void applyLeave(long employeeId, LocalDate leaveDate) {
        assertThat(code(post("/api/personnel/leave/apply", Map.of(
                "employeeId", String.valueOf(employeeId), "leaveType", 4, "leaveReason", 19,
                "leaveDate", OaTime.DATE.format(leaveDate))))).isEqualTo("OK");
    }

    /** 计数卡视图 ($.data.rows 单对象) */
    private static Map<String, Object> view(String json) {
        assertThat(code(json)).isEqualTo("OK");
        return JsonPath.parse(json).read("$.data.rows");
    }

    /** 计数字段 (Long 经全局 Jackson 出字符串, 收 long) */
    private static long num(Map<String, Object> view, String key) {
        Object value = view.get(key);
        assertThat(value).as(key).isNotNull();
        return Long.parseLong(String.valueOf(value));
    }

    /** 分页读端点总数 ($.data.rows.total) */
    private static long total(String json) {
        Object value = JsonPath.parse(json).read("$.data.rows.total", Object.class);
        assertThat(value).isNotNull();
        return Long.parseLong(String.valueOf(value));
    }
}
