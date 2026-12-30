package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.datascope.OrgScopeConstants;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 薪酬月表统计头的组织数据域闸格 (governance §12.2「列表页的页头统计卡一律与列表同数据范围」, 2026-11-07):
 * 档位 3 本部门账号走真 HTTP, 统计头上的数 = 同账号月表列表看到的条数 —— 「在职」= 本组本月计薪单 total,
 * 「考勤未确认」= 列表里打考勤未确认标注的行数; 新入职/转正只数可见组员, 「离职」= 同账号花名册已离职 total。
 * 夹具: 自建考勤组 (成员, 挂种子「标准月度工资表」薪资配置), 市场部 2 人 (可见) + 技术部 2 人 (隐藏) 当月入职,
 * 各一人试用 / 一人正式 (probation=0 → formal_dt = 入职日); 可见与隐藏各一人造当月未确认考勤月报。
 * 账号 dscope- 前缀自建自清; 员工 FLOW-PMS- / FLOW-DS- 段随父夹具 purge; 考勤组/薪资配置/计薪单/月报行 @AfterEach 物理清。
 */
@Tag("data-safety")
class PayrollMonthlyStatsScopeTest extends PersonnelFlowTestSupport {

    private static final String DEPT_USER = "dscope-salstats";
    private static final String DS_PASSWORD = "Dscope123";
    private static final String ATT_UNCONFIRMED = "考勤未确认";

    private final List<Long> attMonthlyIds = new ArrayList<>();

    @BeforeEach
    void purgeScopeAccounts() {
        jdbc.update("delete from sys_user_scope_node where user_id in "
                + "(select id from sys_user where username like 'dscope-%')");
        jdbc.update("delete from sys_user where username like 'dscope-%'");
    }

    @AfterEach
    void purgePayrollFixtures() {
        for (Long id : attMonthlyIds) {
            jdbc.update("delete from hros_att_monthly where id = ?", id);
        }
        jdbc.update("delete from hros_sal_monthly where group_id in (select id from hros_sal_group "
                + "where att_group_id in (select id from hros_att_group where name like 'PMS-%'))");
        jdbc.update("delete from hros_sal_group where att_group_id in "
                + "(select id from hros_att_group where name like 'PMS-%')");
        jdbc.update("delete from hros_att_group_member where group_id in "
                + "(select id from hros_att_group where name like 'PMS-%')");
        jdbc.update("delete from hros_att_group where name like 'PMS-%'");
    }

    @Test
    void monthHeaderEqualsVisibleMonthlyList() {
        deptScopedUser();
        YearMonth ym = YearMonth.from(OaTime.today());
        LocalDate hire = ym.atDay(1);
        long visibleProbation = onboardIn("FLOW-PMS-V1", "薪见甲", deptMkt, 3, hire);
        long visibleFormal = onboardIn("FLOW-PMS-V2", "薪见乙", deptMkt, 0, hire);
        long hiddenProbation = onboardIn("FLOW-PMS-H1", "薪藏甲", deptTech, 3, hire);
        long hiddenFormal = onboardIn("FLOW-PMS-H2", "薪藏乙", deptTech, 0, hire);
        long groupId = payrollGroupWith(List.of(visibleProbation, visibleFormal, hiddenProbation, hiddenFormal));
        seedMonthlies(groupId, List.of(visibleProbation, visibleFormal, hiddenProbation, hiddenFormal), ym);
        unconfirmedAttendance(visibleProbation, ym);
        unconfirmedAttendance(hiddenProbation, ym);
        String query = "groupId=" + groupId + "&year=" + ym.getYear() + "&month=" + ym.getMonthValue();

        authSession(DEPT_USER, DS_PASSWORD);
        assertHeaderMatchesList(query, 2, 1, 1);

        // 员工姓名模糊筛选: 与数据范围叠加 (搜不可见的隐藏员工也回空), 姓名包含命中, 查无回空列表
        String hit = get("/api/payroll/monthlies?" + query + "&keyword=薪见&page=1&size=200");
        assertThat(total(hit)).isEqualTo(2);
        assertThat(rows(hit)).extracting(r -> r.get("employeeName"))
                .containsExactlyInAnyOrder("薪见甲", "薪见乙");
        assertThat(total(get("/api/payroll/monthlies?" + query + "&keyword=薪见甲&page=1&size=200")))
                .isEqualTo(1);
        assertThat(total(get("/api/payroll/monthlies?" + query + "&keyword=薪藏&page=1&size=200")))
                .isZero();
        assertThat(total(get("/api/payroll/monthlies?" + query + "&keyword=不存在&page=1&size=200")))
                .isZero();

        // 对照: 管理员全量视角下技术部两人也计入 (月表列表同样看得见)
        authSession(SMOKE_USER, SMOKE_PASSWORD);
        assertHeaderMatchesList(query, 4, 2, 2);

        // 年月缺省 = 按月计数折 0, 组员数照出 (端点契约; 改前考勤未确认一格拆箱空指针, 整个统计头报错)
        Map<String, Object> noPeriod = view(get("/api/payroll/monthly-statistics?groupId=" + groupId));
        assertThat(num(noPeriod, "empCount")).isEqualTo(4);
        assertThat(num(noPeriod, "newNum")).isZero();
        assertThat(hint(noPeriod)).isZero();
    }

    /** 同账号同刻: 统计头在职数/考勤未确认数 = 月表列表 total / 打标注行数 (卡与列表同范围);
     *  夹具组员都在本月入职 (新入职 = 在职数), 正式数 = probation=0 的那几人; 离职数 = 同账号花名册已离职 total */
    private void assertHeaderMatchesList(String query, long expectedEmp, long expectedFormal,
            long expectedHint) {
        Map<String, Object> header = view(get("/api/payroll/monthly-statistics?" + query));
        String list = get("/api/payroll/monthlies?" + query + "&page=1&size=200");
        assertThat(num(header, "empCount")).isEqualTo(total(list)).isEqualTo(expectedEmp);
        assertThat(hint(header)).isEqualTo(attFlagged(list)).isEqualTo(expectedHint);
        assertThat(num(header, "newNum")).isEqualTo(expectedEmp);
        assertThat(num(header, "formalNum")).isEqualTo(expectedFormal);
        assertThat(num(header, "leavedNum")).isEqualTo(
                total(get("/api/personnel/employees?workStatus=4&page=1&size=1")));
    }

    @Test
    void emptyManualScopeZeroesHeaderAndList() {
        YearMonth ym = YearMonth.from(OaTime.today());
        long member = onboardIn("FLOW-PMS-E1", "薪空甲", deptTech, 0, ym.atDay(1));
        long groupId = payrollGroupWith(List.of(member));
        String query = "groupId=" + groupId + "&year=" + ym.getYear() + "&month=" + ym.getMonthValue();
        seedMonthlies(groupId, List.of(member), ym);
        long userId = ensureUser(DEPT_USER, "薪酬域测空", DS_PASSWORD);
        jdbc.update("update sys_user set data_scope = ? where id = ?", OrgScopeConstants.SCOPE_MANUAL, userId);

        authSession(DEPT_USER, DS_PASSWORD);
        Map<String, Object> narrowed = view(get("/api/payroll/monthly-statistics?" + query));
        assertThat(total(get("/api/payroll/monthlies?" + query + "&page=1&size=200"))).isZero();
        for (String key : List.of("empCount", "newNum", "formalNum", "leavedNum", "salaryChangeNum")) {
            assertThat(num(narrowed, key)).as(key).isZero();
        }
        assertThat(hint(narrowed)).isZero();
        // 模板名不是计数, 照出 (统计头标题位)
        assertThat(String.valueOf(narrowed.get("templateName"))).isEqualTo("标准月度工资表");
    }

    // ---- 夹具 ----

    /** 档位 3 本部门账号 + 本人员工档挂市场部 (不进薪资组; emp_no FLOW-DS- 段随父夹具 purge) */
    private void deptScopedUser() {
        long userId = ensureUser(DEPT_USER, "薪酬卡域测", DS_PASSWORD);
        jdbc.update("update sys_user set data_scope = ? where id = ?",
                OrgScopeConstants.SCOPE_DEPT, userId);
        jdbc.update("""
                insert into hros_employee (emp_no, emp_name, sex, department_id, sys_user_id,
                    work_status, created_at, updated_at, deleted)
                OVERRIDING SYSTEM VALUE values ('FLOW-DS-PMS', '薪域档员', 1, ?, ?, 1,
                    now(), now(), false)
                """, deptMkt, userId);
    }

    /** 建档 + 确认入职 (部门自选; probation=0 → 正式且 formal_dt = 入职日, >0 → 试用) */
    private long onboardIn(String empNo, String name, long departmentId, int probationMonths,
            LocalDate hireDate) {
        String hire = OaTime.DATE.format(hireDate);
        String saved = post("/api/personnel/employee/save", Map.of(
                "empNo", empNo, "empName", name, "sex", 1,
                "departmentId", String.valueOf(departmentId),
                "positionId", String.valueOf(posDev),
                "hireDate", hire, "probationMonths", probationMonths));
        assertThat(code(saved)).isEqualTo("OK");
        long id = Long.parseLong(dataValue(saved, "id"));
        assertThat(code(post("/api/personnel/employee/confirm-entry", Map.of(
                "id", String.valueOf(id), "hireDate", hire,
                "probationMonths", probationMonths)))).isEqualTo("OK");
        return id;
    }

    /** 考勤组 (指定成员) + 绑定其上的薪资配置 (挂种子「标准月度工资表」), 返回配置行 id (计薪端点口径) */
    private long payrollGroupWith(List<Long> employeeIds) {
        String templateId = String.valueOf(idOf(
                "select id from hros_sal_template where name = '标准月度工资表' and zone = 0 and deleted = false"));
        String attSaved = post("/api/attendance/group/save", Map.of(
                "name", "PMS-" + Long.toString(System.nanoTime() % 1_000_000_000L, 36),
                "shiftId", String.valueOf(demoShiftId()), "attendanceType", 1,
                "workdays", List.of(1, 2, 3, 4, 5), "enabled", true,
                "employeeIds", employeeIds.stream().map(String::valueOf).toList()));
        assertThat(code(attSaved)).as(attSaved).isEqualTo("OK");
        long attGroupId = Long.parseLong(dataValue(attSaved, "group.id"));
        String saved = post("/api/payroll/group/save", Map.of(
                "attendanceGroupId", String.valueOf(attGroupId), "payDay", 15, "templateId", templateId));
        assertThat(code(saved)).isEqualTo("OK");
        return Long.parseLong(dataValue(saved, "group.id"));
    }

    /** 当月计薪单直落 (V292「生成」端线下线; 本类只验统计头数据域, 不跑计算引擎) */
    private void seedMonthlies(long configGroupId, List<Long> employeeIds, YearMonth ym) {
        Long templateId = jdbc.queryForObject("select template_id from hros_sal_group where id = ?",
                Long.class, configGroupId);
        for (long employeeId : employeeIds) {
            jdbc.update("""
                    insert into hros_sal_monthly (employee_id, stat_year, stat_month, group_id, template_id,
                        status, item_values)
                    values (?, ?, ?, ?, ?, 1, '[]'::jsonb)
                    """, employeeId, ym.getYear(), ym.getMonthValue(), configGroupId, templateId);
        }
    }

    /** 任一未删班次 id (V144 种子; 前序考勤用例清组后仍可用) */
    private long demoShiftId() {
        return idOf("select id from hros_att_shift where deleted = false order by id limit 1");
    }

    /** 当月考勤月报行 (confirm_status 缺省 0 = 未确认; 计薪单「考勤未确认」标注的判据, 登记待清) */
    private void unconfirmedAttendance(long employeeId, YearMonth ym) {
        attMonthlyIds.add(jdbc.queryForObject("""
                insert into hros_att_monthly (employee_id, stat_year, stat_month)
                values (?, ?, ?) returning id
                """, Long.class, employeeId, ym.getYear(), ym.getMonthValue()));
    }

    /** 统计头视图 ($.data.rows 单对象) */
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

    /** 「考勤未确认」警示位计数 (缺位记 0) */
    @SuppressWarnings("unchecked")
    private static long hint(Map<String, Object> view) {
        return ((List<Map<String, Object>>) view.get("hints")).stream()
                .filter(h -> ATT_UNCONFIRMED.equals(h.get("label")))
                .mapToLong(h -> Long.parseLong(String.valueOf(h.get("count"))))
                .sum();
    }

    /** 月表列表里打「考勤未确认」标注的行数 */
    private static long attFlagged(String json) {
        return rows(json).stream().filter(r -> Boolean.TRUE.equals(r.get("attUnconfirmed"))).count();
    }

    /** 分页读端点总数 ($.data.rows.total) */
    private static long total(String json) {
        Object value = JsonPath.parse(json).read("$.data.rows.total", Object.class);
        assertThat(value).isNotNull();
        return Long.parseLong(String.valueOf(value));
    }
}
