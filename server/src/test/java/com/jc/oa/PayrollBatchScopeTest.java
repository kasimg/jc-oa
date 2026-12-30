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
 * 薪酬整批操作数据范围闸 (2026-11-07 拍板「整批操作要求操作人能看到整批」, PayrollBatchScopeValidator):
 * 操作员 = 非 admin 自建角色 (只持计薪单/发放/工资条三写点) + 账号数据域「本部门」(市场部)。
 * ① 批里混有技术部员工: 计薪单计算/锁定/取消锁定/导出、发放批建批/确认发放/提交审批/银行代发/删除、
 *    工资条批建批/发送/删除 13 口逐口 SAL-1097, 批态不动 (拒在落库前); 管理员同口照常推进;
 *    同一账号改回「全部」档 (仍非 admin) 即放行;
 * ② 批里全是市场部员工 (范围恰好覆盖整批): 同一受限账号走完整链放行。
 * 期间钉在 2031 年 (4 月 / 5 月各一用例, 批名按月唯一), 账号 dscope- / 角色 pbs_ / 员工 FLOW-PBS- 段与
 * 2031 年薪酬数据自建自清。
 */
@Tag("data-safety")
class PayrollBatchScopeTest extends PersonnelFlowTestSupport {

    private static final String USER = "dscope-paybatch";
    private static final String ROLE = "pbs_payroll";
    private static final String PASSWORD = "Dscope123";
    private static final String CARRIER = "{\"base\":\"employee\",\"points\":[\"act:payroll.monthly.edit\","
            + "\"act:payroll.pay.edit\",\"act:payroll.slip.edit\"]}";
    private static final String DENIED = "SAL-1097";
    private static final int YEAR = 2031;
    private static final int MIXED_MONTH = 4;
    private static final int COVERED_MONTH = 5;

    private String adminSession;
    private String restrictedSession;

    @BeforeEach
    void restrictedPayrollOperator() {
        purgeFixtures();
        adminSession = cookie;
        jdbc.update("insert into sys_role (name, role_key, order_num, data_scope, status, is_preset, "
                + "created_at, updated_at) values ('测试薪酬整批角色', ?, 900, 5, 0, false, now(), now())", ROLE);
        jdbc.update("insert into sys_field_data (biz_object, biz_id, data, created_at, updated_at) "
                + "select 'sysadmin.role', id, ?::jsonb, now(), now() from sys_role "
                + "where role_key = ? and deleted = false", CARRIER, ROLE);
        long userId = ensureUser(USER, "薪酬整批测试员", PASSWORD);
        jdbc.update("update sys_user set data_scope = ? where id = ?", OrgScopeConstants.SCOPE_DEPT, userId);
        jdbc.update("insert into sys_user_role (user_id, role_id) select ?, id from sys_role where role_key = ?",
                userId, ROLE);
        jdbc.update("""
                insert into hros_employee (emp_no, emp_name, sex, department_id, sys_user_id,
                    work_status, created_at, updated_at, deleted)
                OVERRIDING SYSTEM VALUE values ('FLOW-DS-PBS', '批域档员', 1, ?, ?, 1, now(), now(), false)
                """, deptMkt, userId);
        restrictedSession = loginSession(USER, PASSWORD);
    }

    @AfterEach
    void purgePayrollFixtures() {
        purgeFixtures();
    }

    @Test
    void restrictedScopeRejectsWholeBatchOpsWithHiddenEmployees() {
        long visible = onboardIn("FLOW-PBS-V1", "批见甲", deptMkt);
        long hidden = onboardIn("FLOW-PBS-H1", "批藏甲", deptTech);
        long configId = payrollGroupWith(List.of(visible, hidden));
        sealMonth(configId, MIXED_MONTH);
        Map<String, Object> period = period(configId, MIXED_MONTH);

        rejectedMonthlyOps(period);
        long payBatch = rejectedPayOps(MIXED_MONTH);
        long slipBatch = rejectedSlipOps(MIXED_MONTH);

        // 「全部」档照常: 同一非 admin 账号改回全部范围即放行
        jdbc.update("update sys_user set data_scope = ? where username = ?", OrgScopeConstants.SCOPE_ALL, USER);
        String bank = postAs(restrictedSession, "/api/payroll/pay-batch/export-bank", id(payBatch));
        assertThat(code(bank)).isEqualTo("OK");
        assertThat(dataValue(bank, "rowCount")).isEqualTo("2");
        assertOk(restrictedSession, "/api/payroll/pay-batch/pay", id(payBatch));
        assertOk(restrictedSession, "/api/payroll/slip-batch/send", id(slipBatch));
        assertThat(statusOf("hros_sal_pay_batch", payBatch)).isEqualTo(3);
        assertThat(statusOf("hros_sal_slip_batch", slipBatch)).isEqualTo(2);
    }

    @Test
    void restrictedScopeCoveringWholeBatchIsAllowed() {
        long first = onboardIn("FLOW-PBS-V1", "批见甲", deptMkt);
        long second = onboardIn("FLOW-PBS-V2", "批见乙", deptMkt);
        long configId = payrollGroupWith(List.of(first, second));
        sealMonth(configId, COVERED_MONTH);
        Map<String, Object> period = period(configId, COVERED_MONTH);
        // 导出闸 (SAL-1131) 前置: 两名员工该月已确认月报
        for (long emp : List.of(first, second)) {
            jdbc.update("insert into hros_att_monthly (employee_id, stat_year, stat_month, attend_days, "
                    + "confirm_status) values (?, ?, ?, ?, 1)", emp, YEAR, COVERED_MONTH, 19);
        }
        for (String step : List.of("calculate", "confirm", "export")) {
            assertOk(restrictedSession, "/api/payroll/monthly/" + step, period);
        }
        assertThat(monthlyStatuses(period)).containsExactly(3, 3);
        Map<String, Object> create = Map.of("statYear", YEAR, "statMonth", COVERED_MONTH);
        long payBatch = dataId(postAs(restrictedSession, "/api/payroll/pay-batch/create", create));
        String bank = postAs(restrictedSession, "/api/payroll/pay-batch/export-bank", id(payBatch));
        assertThat(code(bank)).isEqualTo("OK");
        assertThat(dataValue(bank, "rowCount")).isEqualTo("2");
        // 夹具员工都没录工资卡: 照出行 + 缺卡计数 (改前卡号 null 进 List.of 整单 500)
        assertThat(dataValue(bank, "missingCardCount")).isEqualTo("2");
        assertOk(restrictedSession, "/api/payroll/pay-batch/pay", id(payBatch));
        long slipBatch = dataId(postAs(restrictedSession, "/api/payroll/slip-batch/create", create));
        assertOk(restrictedSession, "/api/payroll/slip-batch/send", id(slipBatch));
        assertThat(statusOf("hros_sal_pay_batch", payBatch)).isEqualTo(3);
        assertThat(statusOf("hros_sal_slip_batch", slipBatch)).isEqualTo(2);
    }

    // ---- 逐口拒绝链 (受限账号先试被拒且批态不动, 管理员同口推进到下一态) ----

    /** 计薪单四口: 计算/锁定/取消锁定/导出 (V292: 生成下线, 计算按封账快照补建; 空批不拒) */
    private void rejectedMonthlyOps(Map<String, Object> period) {
        assertDenied("/api/payroll/monthly/calculate", period);
        assertThat(monthlyStatuses(period)).as("补建前拒, 不落单").isEmpty();
        assertOk(adminSession, "/api/payroll/monthly/calculate", period);
        assertThat(monthlyStatuses(period)).as("管理员计算: 补建并已计算").containsOnly(2);
        assertDenied("/api/payroll/monthly/calculate", period);
        assertThat(monthlyStatuses(period)).containsOnly(2);
        assertOk(adminSession, "/api/payroll/monthly/calculate", period);
        assertDenied("/api/payroll/monthly/confirm", period);
        assertThat(monthlyStatuses(period)).containsOnly(2);
        assertOk(adminSession, "/api/payroll/monthly/confirm", period);
        assertDenied("/api/payroll/monthly/cancel-confirm", period);
        assertDenied("/api/payroll/monthly/export", period);
        assertThat(monthlyStatuses(period)).containsOnly(3);
    }

    /** 发放批五口: 建批被拒 → 管理员建批 → 确认发放/提交审批/银行代发/删除逐口被拒, 批仍待发放未删 */
    private long rejectedPayOps(int month) {
        Map<String, Object> create = Map.of("statYear", YEAR, "statMonth", month);
        assertDenied("/api/payroll/pay-batch/create", create);
        long batch = dataId(postAs(adminSession, "/api/payroll/pay-batch/create", create));
        for (String action : List.of("pay", "submit", "export-bank", "delete")) {
            assertDenied("/api/payroll/pay-batch/" + action, id(batch));
        }
        assertThat(statusOf("hros_sal_pay_batch", batch)).isEqualTo(1);
        return batch;
    }

    /** 工资条批三口: 建批被拒 → 管理员建批 → 发送/删除被拒, 批仍未发送未删 */
    private long rejectedSlipOps(int month) {
        Map<String, Object> create = Map.of("statYear", YEAR, "statMonth", month);
        assertDenied("/api/payroll/slip-batch/create", create);
        long batch = dataId(postAs(adminSession, "/api/payroll/slip-batch/create", create));
        assertDenied("/api/payroll/slip-batch/send", id(batch));
        assertDenied("/api/payroll/slip-batch/delete", id(batch));
        assertThat(statusOf("hros_sal_slip_batch", batch)).isEqualTo(1);
        return batch;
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
        assertOk(adminSession, "/api/personnel/employee/confirm-entry", Map.of(
                "id", String.valueOf(id), "hireDate", hire, "probationMonths", 0));
        return id;
    }

    /** 考勤组 (指定成员) + 绑定其上的薪资配置 (挂种子「标准月度工资表」), 返回配置行 id (计薪端点口径) */
    private long payrollGroupWith(List<Long> employeeIds) {
        String templateId = String.valueOf(idOf(
                "select id from hros_sal_template where name = '标准月度工资表' and zone = 0 and deleted = false"));
        String attSaved = postAs(adminSession, "/api/attendance/group/save", Map.of(
                "name", "PBS-" + Long.toString(System.nanoTime() % 1_000_000_000L, 36),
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
    private void sealMonth(long configId, int month) {
        jdbc.update("""
                insert into hros_att_group_month (group_id, stat_year, stat_month, sealed, sealed_at)
                select s.att_group_id, ?, ?, true, now() - interval '1 minute'
                from hros_sal_group s
                where s.id = ? and not exists (
                    select 1 from hros_att_group_month gm
                    where gm.group_id = s.att_group_id and gm.stat_year = ? and gm.stat_month = ?
                      and gm.deleted = false)
                """, YEAR, month, configId, YEAR, month);
        jdbc.update("""
                update hros_att_group_month gm set sealed = true,
                    sealed_at = now() - interval '1 minute', updated_at = now()
                from hros_sal_group s
                where s.id = ? and gm.group_id = s.att_group_id
                  and gm.stat_year = ? and gm.stat_month = ? and gm.deleted = false
                """, configId, YEAR, month);
        jdbc.update("""
                insert into hros_att_group_month_member (group_month_id, employee_id)
                select gm.id, m.employee_id
                from hros_att_group_month gm
                join hros_att_group_member m on m.group_id = gm.group_id and m.deleted = false
                where gm.group_id = (select att_group_id from hros_sal_group where id = ?)
                  and gm.stat_year = ? and gm.stat_month = ? and gm.deleted = false
                """, configId, YEAR, month);
    }

    /** 任一未删班次 id (V144 种子; 前序考勤用例清组后仍可用) */
    private long demoShiftId() {
        return idOf("select id from hros_att_shift where deleted = false order by id limit 1");
    }

    private static Map<String, Object> period(long groupId, int month) {
        return Map.of("groupId", String.valueOf(groupId), "year", YEAR, "month", month);
    }

    private static Map<String, Object> id(long id) {
        return Map.of("id", String.valueOf(id));
    }

    private String postAs(String session, String path, Map<String, Object> body) {
        cookie = session;
        return post(path, body);
    }

    private void assertOk(String session, String path, Map<String, Object> body) {
        String resp = postAs(session, path, body);
        assertThat(code(resp)).as(path + " " + resp).isEqualTo("OK");
    }

    private void assertDenied(String path, Map<String, Object> body) {
        String resp = postAs(restrictedSession, path, body);
        assertThat(code(resp)).as(path + " " + resp).isEqualTo(DENIED);
    }

    /** 本组本期未删计薪单状态 (升序; 无单 = 空) */
    private List<Integer> monthlyStatuses(Map<String, Object> period) {
        return jdbc.queryForList("select status from hros_sal_monthly where group_id = ? and stat_year = ? "
                        + "and stat_month = ? and deleted = false order by status",
                Integer.class, Long.parseLong(String.valueOf(period.get("groupId"))), YEAR, period.get("month"));
    }

    /** 批状态 (未删; 已删即查无炸, 顺带钉「删除被拒」) */
    private int statusOf(String table, long batchId) {
        Integer status = jdbc.queryForObject("select status from " + table + " where id = ? and deleted = false",
                Integer.class, batchId);
        assertThat(status).isNotNull();
        return status;
    }

    private static long dataId(String json) {
        assertThat(code(json)).as(json).isEqualTo("OK");
        return Long.parseLong(String.valueOf(JsonPath.parse(json).read("$.data", Object.class)));
    }

    /** 2031 年薪酬数据 + 自建考勤组/配置 + 自建账号/角色物理清 (先子后主, 重跑幂等) */
    private void purgeFixtures() {
        jdbc.update("delete from hros_att_monthly where stat_year = ?", YEAR);
        jdbc.update("delete from hros_sal_payslip where batch_id in "
                + "(select id from hros_sal_pay_batch where stat_year = ?)", YEAR);
        jdbc.update("delete from hros_sal_pay_batch where stat_year = ?", YEAR);
        jdbc.update("delete from hros_sal_slip_row where batch_id in "
                + "(select id from hros_sal_slip_batch where stat_year = ?)", YEAR);
        jdbc.update("delete from hros_sal_slip_batch where stat_year = ?", YEAR);
        jdbc.update("delete from hros_sal_monthly where stat_year = ?", YEAR);
        jdbc.update("delete from hros_sal_group where att_group_id in "
                + "(select id from hros_att_group where name like 'PBS-%')");
        jdbc.update("delete from hros_att_group_member where group_id in "
                + "(select id from hros_att_group where name like 'PBS-%')");
        jdbc.update("delete from hros_att_group where name like 'PBS-%'");
        jdbc.update("delete from sys_user_role where user_id in (select id from sys_user where username = ?)", USER);
        jdbc.update("delete from sys_user_role where role_id in (select id from sys_role where role_key = ?)", ROLE);
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id in "
                + "(select id from sys_role where role_key = ?)", ROLE);
        jdbc.update("delete from sys_role where role_key = ?", ROLE);
        jdbc.update("delete from sys_user where username = ?", USER);
    }
}
