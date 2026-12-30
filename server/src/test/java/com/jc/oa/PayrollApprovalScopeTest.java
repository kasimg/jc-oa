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
 * 发放批审批通过环节的数据范围闸 (governance §12.2 延伸拍板「写操作的目标员工必须在操作人数据范围内」,
 * PayrollBatchScopeValidator.checkCoversAll 单一出口; 单人写 / 批量录入口另见 PayrollWriteScopeTest):
 * 审批人 = seed_apr01 (桥接张三挂技术部)。审批路由未配 APR-1072 拒发起, 先存 formType=103 默认定义;
 * 审批人压本部门档 (范围只有技术部, 不覆盖整批) 批 → 回写覆盖闸炸 SAL-1097, 审批事务整体回滚
 * 批保持「审批中」; 恢复全部档后重新批 → 终局通过点火回写 → 批置已发放。
 * 账号 dscope- / 角色 pws_ / 员工 FLOW-PWS- 段与 2032 年薪酬数据自建自清。
 */
@Tag("data-safety")
class PayrollApprovalScopeTest extends PersonnelFlowTestSupport {

    private static final String USER = "dscope-paywrite";
    private static final String ROLE = "pws_payroll";
    private static final String PASSWORD = "Dscope123";
    private static final String CARRIER = "{\"base\":\"employee\",\"points\":[\"act:payroll.monthly.edit\","
            + "\"act:payroll.pay.edit\",\"act:payroll.slip.edit\"]}";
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
        restrictedSession = loginSession(USER, PASSWORD);
    }

    @AfterEach
    void purgePayrollFixtures() {
        purgeFixtures();
    }

    /** 发放批审批通过: 范围不覆盖整批的审批人拒 (批保持审批中); 覆盖整批的审批人通过置已发放 */
    @Test
    void payBatchApprovalRequiresApproverToCoverWholeBatch() {
        // 路由未配 APR-1072 拒发起, 先存 formType=103 默认定义 (审批人 = seed_apr01)
        long apr01UserId = idOf("select id from sys_user where username = 'seed_apr01'");
        String tree = "[{\"kind\":\"approver\",\"mode\":\"any\",\"source\":\"members\","
                + "\"userIds\":[\"" + apr01UserId + "\"],\"userIdsText\":\"\"}]";
        okWith("/api/approval/flowdef/save", Map.of("formType", 103, "id", "",
                "defKind", 1, "name", "发放批审批范围钉-默认", "tree", tree, "scopeKind", 1));
        long hidden = onboardIn("FLOW-PWS-H1", "批藏甲", deptTech);
        long visible = onboardIn("FLOW-PWS-V1", "批见甲", deptMkt);
        Map<String, Object> period = Map.of("groupId", String.valueOf(
                payrollGroupWith(List.of(hidden, visible))), "year", YEAR, "month", MONTH);
        sealMonth(Long.parseLong(String.valueOf(period.get("groupId"))));
        okAs(adminSession, "/api/payroll/monthly/calculate", period);
        okAs(adminSession, "/api/payroll/monthly/confirm", period);
        long batch = dataId(postAs(adminSession, "/api/payroll/pay-batch/create",
                Map.of("statYear", YEAR, "statMonth", MONTH)));
        // 提交审批本身是整批口: 受限账号 (范围只有市场部) 拒; 管理员提交成功
        assertDeniedBy(restrictedSession, "/api/payroll/pay-batch/submit", Map.of("id", String.valueOf(batch)));
        okAs(adminSession, "/api/payroll/pay-batch/submit", Map.of("id", String.valueOf(batch)));
        long formId = idOf("select id from hros_approval_form where form_type = 103 "
                + "and ext ->> 'batchId' = '" + batch + "' order by id desc limit 1");
        String approver = loginSession("seed_apr01", "Approve2026");
        assertDeniedWhenApproverScopeNarrowed(approver, batch, formId);
        approveAfterScopeRestored(approver, formId);
        assertThat(statusOf("hros_sal_pay_batch", batch)).isEqualTo(3);
    }

    /** 审批人压本部门档批终节点 → 回写覆盖闸炸 SAL-1097, 审批事务整体回滚批保持「审批中」 */
    private void assertDeniedWhenApproverScopeNarrowed(String approver, long batch, long formId) {
        jdbc.update("update sys_user set data_scope = ? where username = 'seed_apr01'",
                OrgScopeConstants.SCOPE_DEPT);
        try {
            String denied = postAs(approver, "/api/approval/form/approve",
                    Map.of("id", String.valueOf(formId), "comment", "同意"));
            assertThat(code(denied)).as(denied).isEqualTo(DENIED);
            // 整体回滚: 批保持「审批中」原态不动 (回写炸在终节点事务内, 批置态也在同一事务里)
            assertThat(statusOf("hros_sal_pay_batch", batch)).isEqualTo(2);
        } finally {
            jdbc.update("update sys_user set data_scope = 1 where username = 'seed_apr01'");
        }
    }

    /** 恢复全部档后重新批 → 终局通过点火回写 */
    private void approveAfterScopeRestored(String approver, long formId) {
        String allScopeApprover = loginSession("seed_apr01", "Approve2026");
        okAs(allScopeApprover, "/api/approval/form/approve", Map.of("id", String.valueOf(formId), "comment", "同意"));
    }

    // ---- 夹具 ----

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
                "name", "PWA-" + Long.toString(System.nanoTime() % 1_000_000_000L, 36),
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

    /** 任一未删班次 id (V144 种子; 前序考勤用例清组后仍可用) */
    private long demoShiftId() {
        return idOf("select id from hros_att_shift where deleted = false order by id limit 1");
    }

    private String postAs(String session, String path, Map<String, Object> body) {
        cookie = session;
        return post(path, body);
    }

    private void okAs(String session, String path, Map<String, Object> body) {
        String resp = postAs(session, path, body);
        assertThat(code(resp)).as(path + " " + resp).isEqualTo("OK");
    }

    private void okWith(String path, Map<String, Object> body) {
        okAs(adminSession, path, body);
    }

    private void assertDeniedBy(String session, String path, Map<String, Object> body) {
        String resp = postAs(session, path, body);
        assertThat(code(resp)).as(path + " " + resp).isEqualTo(DENIED);
    }

    private static long dataId(String json) {
        assertThat(code(json)).as(json).isEqualTo("OK");
        return Long.parseLong(String.valueOf(JsonPath.parse(json).read("$.data", Object.class)));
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
        jdbc.update("delete from hros_sal_monthly where stat_year = ?", YEAR);
        jdbc.update("delete from hros_sal_group where att_group_id in "
                + "(select id from hros_att_group where name like 'PWA-%')");
        jdbc.update("delete from hros_att_group_member where group_id in "
                + "(select id from hros_att_group where name like 'PWA-%')");
        jdbc.update("delete from hros_att_group where name like 'PWA-%'");
        jdbc.update("delete from sys_user_role where user_id in (select id from sys_user where username = ?)", USER);
        jdbc.update("delete from sys_user_role where role_id in (select id from sys_role where role_key = ?)", ROLE);
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id in "
                + "(select id from sys_role where role_key = ?)", ROLE);
        jdbc.update("delete from sys_role where role_key = ?", ROLE);
        jdbc.update("delete from sys_user where username = ?", USER);
    }
}
