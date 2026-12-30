package com.jc.oa;

import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.datascope.OrgScopeConstants;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 薪资档案基准值表格集成测试共享夹具 (2026-11-27 基准表格刀): 写口类
 * ({@link PayrollArchiveGridWriteTest}) 与读口类 ({@link PayrollArchiveGridReadTest}) 共用 ——
 * 项目 AGR- 前缀 + 模板/组 + 员工 FLOW-AGR- 段 + 受限账号自建自清; 夹具年 2035 与既有薪酬测试年份隔离。
 */
abstract class PayrollArchiveGridTestSupport extends PersonnelFlowTestSupport {

    protected static final int YEAR = 2035;
    protected static final int MONTH = 5;
    protected static final String ITEM_A = "AGR-基准甲";
    protected static final String ITEM_B = "AGR-基准乙";
    protected static final String ITEM_MONTHLY = "AGR-每月手填";
    protected static final String ITEM_NON_FIXED = "AGR-工龄类";
    private static final String USER = "dscope-agrgrid";
    private static final String ROLE = "agr_grid";
    private static final String PASSWORD = "Dscope123";
    private static final String CARRIER = "{\"base\":\"employee\",\"points\":[\"act:payroll.archive.edit\"]}";

    protected String adminSession;
    protected String restrictedSession;
    protected long itemA;
    protected long itemB;
    protected long itemMonthly;
    protected long itemNonFixed;
    protected long templateId;
    protected long groupId;
    protected long empFirst;
    protected long empSecond;
    protected long empLeft;

    @BeforeEach
    void gridFixtures() {
        purgeGridFixtures();
        adminSession = cookie;
        itemA = createItem(ITEM_A, "8000", 1, 1);
        itemB = createItem(ITEM_B, "500", 1, 1);
        itemMonthly = createItem(ITEM_MONTHLY, "2000", 1, 2);
        itemNonFixed = createItem(ITEM_NON_FIXED, "100", 4, null);
        templateId = createTemplate(List.of(itemA, itemB, itemMonthly, itemNonFixed));
        groupId = createGroup(templateId);
        empFirst = onboardIn("FLOW-AGR-1", "网格甲", deptTech);
        empSecond = onboardIn("FLOW-AGR-2", "网格乙", deptMkt);
        empLeft = onboardIn("FLOW-AGR-3", "网格离", deptTech);
        onboardIn("FLOW-AGR-4", "网格外", deptTech); // 在册但不挂组: 表格不出行
        // 先挂组再置离职: 考勤成员挂入闸只收在职 (ATT-1079), 离职历史成员行保留 = 表格照出离职行
        bindMembers(groupId, List.of(empFirst, empSecond, empLeft));
        jdbc.update("update hros_employee set work_status = 4 where id = ?", empLeft);
        restrictedSession = restrictedGridOperator();
    }

    @AfterEach
    void purgeAfter() {
        purgeGridFixtures();
    }

    /** 改一格 (amount 空 = 清空), 返回 envelope */
    protected String cellAs(String session, long employeeId, int year, int month, long itemId, String amount) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("employeeId", String.valueOf(employeeId));
        body.put("year", year);
        body.put("month", month);
        body.put("itemId", String.valueOf(itemId));
        body.put("amount", amount);
        return postAs(session, "/api/payroll/archive/cell", body);
    }

    /** 指定会话 POST (不动默认 cookie 的多账号形态) */
    protected String postAs(String session, String path, Map<String, Object> body) {
        cookie = session;
        return post(path, body);
    }

    /** 员工档案库辅助: 版本总数 (含已删) */
    protected int totalVersions(long employeeId) {
        Integer count = jdbc.queryForObject("select count(*) from hros_sal_archive where employee_id = ?",
                Integer.class, employeeId);
        assertThat(count).isNotNull();
        return count;
    }

    /** 员工档案库辅助: 有效版本数 */
    protected int validVersions(long employeeId) {
        Integer count = jdbc.queryForObject("select count(*) from hros_sal_archive "
                + "where employee_id = ? and deleted = false", Integer.class, employeeId);
        assertThat(count).isNotNull();
        return count;
    }

    /** 生效日对应有效版本的明细项数 (jsonb 数组长度) */
    protected int itemCountOn(long employeeId, LocalDate enableDate) {
        Integer count = jdbc.queryForObject("select jsonb_array_length(item_values) from hros_sal_archive "
                + "where employee_id = ? and deleted = false and enable_date = ?",
                Integer.class, employeeId, enableDate);
        assertThat(count).isNotNull();
        return count;
    }

    /** 生效日对应有效版本里某项目金额 (无该项 = null) */
    protected BigDecimal amountOn(long employeeId, LocalDate enableDate, long itemId) {
        List<BigDecimal> found = jdbc.queryForList("select (e->>'amount')::numeric from hros_sal_archive a, "
                + "jsonb_array_elements(a.item_values) e where a.employee_id = ? and a.deleted = false "
                + "and a.enable_date = ? and (e->>'itemId')::bigint = ?", BigDecimal.class,
                employeeId, enableDate, itemId);
        assertThat(found).hasSizeLessThanOrEqualTo(1);
        return found.isEmpty() ? null : found.get(0);
    }

    // ---- 夹具 ----

    private long createItem(String name, String defaultAmount, Integer valueKind, Integer fixedValueMode) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", name);
        body.put("category", 1);
        body.put("defaultAmount", defaultAmount);
        body.put("valueKind", valueKind);
        if (fixedValueMode != null) {
            body.put("fixedValueMode", fixedValueMode);
        }
        String resp = postAs(adminSession, "/api/payroll/item/save", body);
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        return Long.parseLong(dataValue(resp, "id"));
    }

    private long createTemplate(List<Long> itemIds) {
        String resp = postAs(adminSession, "/api/payroll/template/save", Map.of(
                "name", "AGR-T" + Long.toString(System.nanoTime() % 1_000_000_000L, 36),
                "itemIds", itemIds.stream().map(String::valueOf).toList()));
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        return Long.parseLong(dataValue(resp, "id"));
    }

    private long createGroup(long template) {
        String attSaved = postAs(adminSession, "/api/attendance/group/save", Map.of(
                "name", "AGR-G" + Long.toString(System.nanoTime() % 1_000_000_000L, 36),
                "shiftId", String.valueOf(demoShiftId()), "attendanceType", 1,
                "workdays", List.of(1, 2, 3, 4, 5), "enabled", true));
        assertThat(code(attSaved)).as(attSaved).isEqualTo("OK");
        long attGroupId = Long.parseLong(dataValue(attSaved, "group.id"));
        String resp = postAs(adminSession, "/api/payroll/group/save", Map.of(
                "attendanceGroupId", String.valueOf(attGroupId),
                "payDay", 15, "templateId", String.valueOf(template)));
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        return Long.parseLong(dataValue(resp, "group.id"));
    }

    /** 任一未删班次 id (V144 种子; 前序考勤用例清组后仍可用) */
    private long demoShiftId() {
        return idOf("select id from hros_att_shift where deleted = false order by id limit 1");
    }

    /** 挂组员: 入参 group = 薪资配置行 id → 绑定配置的考勤组成员表 */
    protected void bindMembers(long group, List<Long> employeeIds) {
        Long attGroupId = jdbc.queryForObject("select att_group_id from hros_sal_group "
                + "where id = ? and deleted = false", Long.class, group);
        String resp = postAs(adminSession, "/api/attendance/member/bind", Map.of(
                "groupId", String.valueOf(attGroupId),
                "employeeIds", employeeIds.stream().map(String::valueOf).toList()));
        assertThat(code(resp)).as(resp).isEqualTo("OK");
    }

    /** 建档 + 确认入职 (probation=0 → 正式), 返回员工 id */
    protected long onboardIn(String empNo, String name, long departmentId) {
        String hire = OaTime.DATE.format(OaTime.today().minusDays(30));
        String saved = postAs(adminSession, "/api/personnel/employee/save", Map.of(
                "empNo", empNo, "empName", name, "sex", 1,
                "departmentId", String.valueOf(departmentId),
                "positionId", String.valueOf(posDev), "hireDate", hire, "probationMonths", 0));
        assertThat(code(saved)).isEqualTo("OK");
        long id = Long.parseLong(dataValue(saved, "id"));
        String confirmed = postAs(adminSession, "/api/personnel/employee/confirm-entry", Map.of(
                "id", String.valueOf(id), "hireDate", hire, "probationMonths", 0));
        assertThat(code(confirmed)).isEqualTo("OK");
        return id;
    }

    /** 非 admin 受限账号: 只持档案写点 + 数据域「本部门」(市场部), 用于 SAL-1097 与数据范围断言 */
    private String restrictedGridOperator() {
        jdbc.update("insert into sys_role (name, role_key, order_num, data_scope, status, is_preset, "
                + "created_at, updated_at) values ('测试基准格范围角色', ?, 901, 5, 0, false, now(), now())", ROLE);
        jdbc.update("insert into sys_field_data (biz_object, biz_id, data, created_at, updated_at) "
                + "select 'sysadmin.role', id, ?::jsonb, now(), now() from sys_role "
                + "where role_key = ? and deleted = false", CARRIER, ROLE);
        long userId = ensureUser(USER, "基准格范围测试员", PASSWORD);
        jdbc.update("update sys_user set data_scope = ? where id = ?", OrgScopeConstants.SCOPE_DEPT, userId);
        jdbc.update("insert into sys_user_role (user_id, role_id) select ?, id from sys_role where role_key = ?",
                userId, ROLE);
        jdbc.update("""
                insert into hros_employee (emp_no, emp_name, sex, department_id, sys_user_id,
                    work_status, created_at, updated_at, deleted)
                OVERRIDING SYSTEM VALUE values ('FLOW-AGR-ME', '基准格员', 1, ?, ?, 1, now(), now(), false)
                """, deptMkt, userId);
        return loginSession(USER, PASSWORD);
    }

    /** 2035 年薪酬数据 + AGR- 前缀自建考勤组/配置/模板/项目 + 自建账号角色物理清 (先子后主, 重跑幂等) */
    private void purgeGridFixtures() {
        jdbc.update("delete from hros_sal_monthly where stat_year = ?", YEAR);
        jdbc.update("delete from hros_sal_archive where enable_date between make_date(?, 1, 1) "
                + "and make_date(?, 12, 31)", YEAR, YEAR);
        // hros_sal_op_log 是 append-only 留痕表, 不做物理清理 (测试库隔离, 行量小)
        jdbc.update("delete from hros_sal_group where att_group_id in "
                + "(select id from hros_att_group where name like 'AGR-G%')");
        jdbc.update("delete from hros_att_group_member where group_id in "
                + "(select id from hros_att_group where name like 'AGR-G%')");
        jdbc.update("delete from hros_att_group where name like 'AGR-G%'");
        jdbc.update("delete from hros_sal_template where name like 'AGR-T%'");
        jdbc.update("delete from hros_sal_item where name like 'AGR-%'");
        jdbc.update("delete from sys_user_role where user_id in (select id from sys_user where username = ?)", USER);
        jdbc.update("delete from sys_user_role where role_id in (select id from sys_role where role_key = ?)", ROLE);
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id in "
                + "(select id from sys_role where role_key = ?)", ROLE);
        jdbc.update("delete from sys_role where role_key = ?", ROLE);
        jdbc.update("delete from sys_user where username = ?", USER);
    }
}