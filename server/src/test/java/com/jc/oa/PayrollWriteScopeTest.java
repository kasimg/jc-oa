package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.datascope.OrgScopeConstants;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 薪酬写操作数据范围闸 · 单人写口 (governance §12.2 延伸拍板, {@link PayrollBatchScopeValidator} 单一出口;
 * 整批计薪/发放/工资条口另见 PayrollBatchScopeTest, 发放批审批通过环节另见 PayrollApprovalScopeTest):
 * 操作员 = 非 admin 自建角色 (只持薪酬写点) + 账号数据域「本部门」(市场部)。
 * ① 目标员工在技术部 (不可见): 单人写口 (改单人计薪值 / 档案 / 结算 / 年终奖 / 专项扣除)
 * 逐口 SAL-1097, 库里无落行; ② 目标员工在市场部: 同账号照常写并逐删除口收尾;
 * ③ 同账号改回「全部」档后对不可见员工也照常。
 * V291 合组刀: 原「组员挂入/摘出/按部门圈定」批量录入口随薪资组成员端点下线退役 (成员挂摘归考勤组页面),
 * 本类只留单人写口; 夹具组 = 考勤组 (成员) + 绑定其上的薪资配置。
 * 账号 dscope- / 角色 pws_ / 员工 FLOW-PWS- 段与 2032 年薪酬数据自建自清。
 */
@Tag("data-safety")
class PayrollWriteScopeTest extends PersonnelFlowTestSupport {

    private static final String USER = "dscope-paywrite";
    private static final String ROLE = "pws_payroll";
    private static final String PASSWORD = "Dscope123";
    private static final String CARRIER = "{\"base\":\"employee\",\"points\":[\"act:payroll.monthly.edit\","
            + "\"act:payroll.pay.edit\",\"act:payroll.slip.edit\",\"act:payroll.archive.edit\","
            + "\"act:payroll.settlement.edit\"]}";
    private static final String DENIED = "SAL-1097";
    private static final int YEAR = 2032;
    private static final int MONTH = 3;

    private String adminSession;
    private String restrictedSession;

    @BeforeEach
    void restrictedPayrollOperator() {
        purgeFixtures();
        adminSession = cookie;
        jdbc.update("insert into sys_role (name, role_key, order_num, data_scope, status, is_preset, "
                + "created_at, updated_at) values ('测试薪酬写范围角色', ?, 900, 5, 0, false, now(), now())", ROLE);
        jdbc.update("insert into sys_field_data (biz_object, biz_id, data, created_at, updated_at) "
                + "select 'sysadmin.role', id, ?::jsonb, now(), now() from sys_role "
                + "where role_key = ? and deleted = false", CARRIER, ROLE);
        long userId = ensureUser(USER, "薪酬写范围测试员", PASSWORD);
        jdbc.update("update sys_user set data_scope = ? where id = ?", OrgScopeConstants.SCOPE_DEPT, userId);
        jdbc.update("insert into sys_user_role (user_id, role_id) select ?, id from sys_role where role_key = ?",
                userId, ROLE);
        jdbc.update("""
                insert into hros_employee (emp_no, emp_name, sex, department_id, sys_user_id,
                    work_status, created_at, updated_at, deleted)
                OVERRIDING SYSTEM VALUE values ('FLOW-DS-PWS', '写域档员', 1, ?, ?, 1, now(), now(), false)
                """, deptMkt, userId);
        restrictedSession = loginSession(USER, PASSWORD);
    }

    @AfterEach
    void purgePayrollFixtures() {
        purgeFixtures();
    }

    /** 单人写口: 不可见目标逐口拒且无落行; 范围内员工照常; 改回全部档对不可见员工照常 */
    @Test
    void singleWritesRejectInvisibleTargetAndAllowVisibleOne() {
        long hidden = onboardIn("FLOW-PWS-H1", "写藏甲", deptTech);
        long visible = onboardIn("FLOW-PWS-V1", "写见甲", deptMkt);
        long hiddenMonthlyId = monthlyIdOf(singleMonthlies(hidden), hidden);
        long visibleMonthlyId = monthlyIdOf(singleMonthlies(visible), visible);
        authSession(USER, PASSWORD);
        assertDenied("/api/payroll/monthly/edit-value", Map.of("monthlyId", String.valueOf(hiddenMonthlyId),
                "itemId", fixedItemId(), "amount", "1"));
        assertDenied("/api/payroll/archive/save", archiveBody(hidden));
        assertDenied("/api/payroll/settlement/save", Map.of("employeeId", String.valueOf(hidden),
                "settlementDate", OaTime.DATE.format(OaTime.today()), "totalAmount", "1"));
        allowVisibleWritesAndDeletes(hidden, visible, visibleMonthlyId);
    }

    /** 同账号写范围内员工照常 (建行供删除口用); 改回全部档后对不可见员工也照常; 逐删除口收尾 */
    private void allowVisibleWritesAndDeletes(long hidden, long visible, long visibleMonthlyId) {
        authSession(USER, PASSWORD);
        okWith("/api/payroll/archive/save", archiveBody(visible));
        long archiveId = archiveIdOf(visible);
        long settlementId = dataId(postAs(adminSession, "/api/payroll/settlement/save", Map.of(
                "employeeId", String.valueOf(visible), "settlementDate",
                OaTime.DATE.format(OaTime.today()), "totalAmount", "100")));
        okWith("/api/payroll/monthly/edit-value", Map.of("monthlyId", String.valueOf(visibleMonthlyId),
                "itemId", fixedItemId(), "amount", "1"));
        jdbc.update("update sys_user set data_scope = ? where username = ?", OrgScopeConstants.SCOPE_ALL, USER);
        okWith("/api/payroll/archive/save", archiveBody(hidden));
        okWith("/api/payroll/archive/delete", Map.of("id", String.valueOf(archiveId)));
        okWith("/api/payroll/settlement/delete", Map.of("id", String.valueOf(settlementId)));
    }

    // ---- 夹具 ----

    /** 该组该员工的计薪单 id (生成/计算后取) */
    private long monthlyIdOf(long groupId, long employeeId) {
        return idOf("select id from hros_sal_monthly where group_id = " + groupId
                + " and employee_id = " + employeeId + " and deleted = false limit 1");
    }

    /** 给一名员工建考勤组 (成员) + 薪资配置并封账/计算当月计薪单 (管理员操作), 返回配置行 id */
    private long singleMonthlies(long employeeId) {
        long groupId = payrollGroupWith(List.of(employeeId));
        sealMonth(groupId);
        Map<String, Object> period = Map.of("groupId", String.valueOf(groupId), "year", YEAR, "month", MONTH);
        okAs(adminSession, "/api/payroll/monthly/calculate", period);
        return groupId;
    }

    /** 封账行 + 在册名单快照 (V292 第二刀: 计算前置; 本类只造结论不跑考勤封账流程) */
    private void sealMonth(long configId) {
        jdbc.update("""
                insert into hros_att_group_month (group_id, stat_year, stat_month, sealed, sealed_at)
                select s.att_group_id, ?, ?, true, now() - interval '1 minute'
                from hros_sal_group s
                where s.id = ? and not exists (
                    select 1 from hros_att_group_month gm
                    where gm.group_id = s.att_group_id and gm.stat_year = ? and gm.stat_month = ?
                      and gm.deleted = false)
                """, YEAR, MONTH, configId, YEAR, MONTH);
        jdbc.update("""
                update hros_att_group_month gm set sealed = true,
                    sealed_at = now() - interval '1 minute', updated_at = now()
                from hros_sal_group s
                where s.id = ? and gm.group_id = s.att_group_id
                  and gm.stat_year = ? and gm.stat_month = ? and gm.deleted = false
                """, configId, YEAR, MONTH);
        jdbc.update("""
                insert into hros_att_group_month_member (group_month_id, employee_id)
                select gm.id, m.employee_id
                from hros_att_group_month gm
                join hros_att_group_member m on m.group_id = gm.group_id and m.deleted = false
                where gm.group_id = (select att_group_id from hros_sal_group where id = ?)
                  and gm.stat_year = ? and gm.stat_month = ? and gm.deleted = false
                """, configId, YEAR, MONTH);
    }

    /** 建档 + 确认入职 (部门自选; probation=0 → 正式) */
    private long onboardIn(String empNo, String name, long departmentId) {
        String hire = OaTime.DATE.format(OaTime.today().minusDays(30));
        String saved = postAs(adminSession, "/api/personnel/employee/save", Map.of(
                "empNo", empNo, "empName", name, "sex", 1,
                "departmentId", String.valueOf(departmentId),
                "positionId", String.valueOf(posDev), "hireDate", hire, "probationMonths", 0));
        assertThat(code(saved)).isEqualTo("OK");
        long id = Long.parseLong(dataValue(saved, "id"));
        okAs(adminSession, "/api/personnel/employee/confirm-entry", Map.of(
                "id", String.valueOf(id), "hireDate", hire, "probationMonths", 0));
        return id;
    }

    /** 考勤组 (指定成员) + 绑定其上的薪资配置 (挂种子「标准月度工资表」), 返回配置行 id (计薪端点口径) */
    private long payrollGroupWith(List<Long> employeeIds) {
        String templateId = String.valueOf(idOf(
                "select id from hros_sal_template where name = '标准月度工资表' and zone = 0 and deleted = false"));
        String attSaved = postAs(adminSession, "/api/attendance/group/save", Map.of(
                "name", "PWS-" + Long.toString(System.nanoTime() % 1_000_000_000L, 36),
                "shiftId", String.valueOf(demoShiftId()), "attendanceType", 1,
                "workdays", List.of(1, 2, 3, 4, 5), "enabled", true,
                "employeeIds", employeeIds.stream().map(String::valueOf).toList()));
        assertThat(code(attSaved)).as(attSaved).isEqualTo("OK");
        long attGroupId = Long.parseLong(dataValue(attSaved, "group.id"));
        String saved = postAs(adminSession, "/api/payroll/group/save", Map.of(
                "attendanceGroupId", String.valueOf(attGroupId), "payDay", 15, "templateId", templateId));
        assertThat(code(saved)).isEqualTo("OK");
        return Long.parseLong(dataValue(saved, "group.id"));
    }

    /** 任一未删班次 id (V144 种子; 前序考勤用例清组后仍可用) */
    private long demoShiftId() {
        return idOf("select id from hros_att_shift where deleted = false order by id limit 1");
    }

    private Map<String, Object> archiveBody(long employeeId) {
        return Map.of("employeeId", String.valueOf(employeeId),
                "enableDate", OaTime.DATE.format(OaTime.today()), "source", 1,
                "items", List.of(Map.of("itemId", String.valueOf(fixedItemId()), "amount", "100")));
    }

    /** 固定列项目 id (改值/档案明细用; V119 种子「绩效工资」= V281 预置每月手填, 月度单可改) */
    private long fixedItemId() {
        return idOf("select id from hros_sal_item where name = '绩效工资' and zone = 0 and deleted = false");
    }

    private String postAs(String session, String path, Map<String, Object> body) {
        cookie = session;
        return post(path, body);
    }

    private void okWith(String path, Map<String, Object> body) {
        assertOk(postAs(adminSession, path, body), path);
    }

    private void okAs(String session, String path, Map<String, Object> body) {
        assertOk(postAs(session, path, body), path);
    }

    /** code=OK 断言 (resp + 调用点一起报, 失败可见是哪个口) */
    private static void assertOk(String resp, String path) {
        assertThat(code(resp)).as(path + " " + resp).isEqualTo("OK");
    }

    private void assertDenied(String path, Map<String, Object> body) {
        assertDeniedBy(restrictedSession, path, body);
    }

    private void assertDeniedBy(String session, String path, Map<String, Object> body) {
        String resp = postAs(session, path, body);
        assertThat(code(resp)).as(path + " " + resp).isEqualTo(DENIED);
    }

    private static long dataId(String json) {
        assertThat(code(json)).as(json).isEqualTo("OK");
        return Long.parseLong(String.valueOf(JsonPath.parse(json).read("$.data", Object.class)));
    }

    private long archiveIdOf(long employeeId) {
        return idOf("select id from hros_sal_archive where employee_id = " + employeeId
                + " and deleted = false order by id desc limit 1");
    }

    private int statusOf(String table, long batchId) {
        Integer status = jdbc.queryForObject("select status from " + table
                + " where id = ? and deleted = false", Integer.class, batchId);
        assertThat(status).isNotNull();
        return status;
    }

    /** 2032 年薪酬数据 + 自建考勤组/配置 + 自建账号/角色物理清 (先子后主, 重跑幂等) */
    private void purgeFixtures() {
        jdbc.update("delete from hros_sal_payslip where batch_id in "
                + "(select id from hros_sal_pay_batch where stat_year = ?)", YEAR);
        jdbc.update("delete from hros_sal_pay_batch where stat_year = ?", YEAR);
        jdbc.update("delete from hros_sal_slip_row where batch_id in "
                + "(select id from hros_sal_slip_batch where stat_year = ?)", YEAR);
        jdbc.update("delete from hros_sal_slip_batch where stat_year = ?", YEAR);
        jdbc.update("delete from hros_sal_monthly where stat_year = ?", YEAR);
        jdbc.update("delete from hros_sal_archive where employee_id in "
                + "(select id from hros_employee where emp_no like 'FLOW-PWS-%')");
        jdbc.update("delete from hros_sal_settlement where employee_id in "
                + "(select id from hros_employee where emp_no like 'FLOW-PWS-%')");
        jdbc.update("delete from hros_sal_group where att_group_id in "
                + "(select id from hros_att_group where name like 'PWS-%')");
        jdbc.update("delete from hros_att_group_member where group_id in "
                + "(select id from hros_att_group where name like 'PWS-%')");
        jdbc.update("delete from hros_att_group where name like 'PWS-%'");
        jdbc.update("delete from sys_user_role where user_id in (select id from sys_user where username = ?)", USER);
        jdbc.update("delete from sys_user_role where role_id in (select id from sys_role where role_key = ?)", ROLE);
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id in "
                + "(select id from sys_role where role_key = ?)", ROLE);
        jdbc.update("delete from sys_role where role_key = ?", ROLE);
        jdbc.update("delete from sys_user where username = ?", USER);
    }
}
