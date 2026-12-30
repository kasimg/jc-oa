package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.OaTime;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 薪资组并入考勤组第一刀边界闸 (方案 v2 D5/D7, 计划 §3.1 #9/#10/#11/#7, 2026-12-01):
 * ① 摘人闸 — 员工当月或上月工资单缺失/未封账 → ATT-1106 点名, 带 confirmUnsettled 确认后摘除;
 * ② 摘人闸 — 当月工资单 status&lt;3 (未封账) 同样拒; ③ 当月+上月均已封账 (status=3) 直接放行;
 * ④ 删组闸 — 出过工资单的考勤组拒删 ATT-1107 (只能停用); ⑤ 计薪停用闸 — 计算对停用考勤组拒 SAL-1048;
 * ⑥ 组保存同步摘人 — 目标差集命中未封账同样 ATT-1106, 被拒整次不落库。
 * 夹具: 真 HTTP 建考勤组/薪资配置/员工, 工资单行直插 (照现有人事/薪酬测试先例); 组名 DET- 段自建自清。
 */
class PayrollDetachGateFlowTest extends PersonnelFlowTestSupport {

    private static final int DETACH_BLOCKED = 0;
    private static final int DETACH_CONFIRMED = 1;

    @BeforeEach
    void purgeDetachFixtures() {
        deleteSelfMadeGroups();
    }

    @AfterEach
    void purgeAfter() {
        deleteSelfMadeGroups();
    }

    @Test
    @DisplayName("D7 摘人闸: 无工资单 → ATT-1106 点名拒; 带 confirmUnsettled 重提 → 摘除成功")
    void unbindNeedsConfirmWhenSalaryOrdersMissing() {
        long emp = onboardIn("FLOW-DET-1", "摘人待确认甲");
        long attGroup = attendanceGroupWith(List.of(emp));
        salaryConfig(attGroup);

        String denied = unbind(attGroup, emp, DETACH_BLOCKED);
        assertThat(code(denied)).as(denied).isEqualTo("ATT-1106");
        assertThat(JsonPath.<String>read(denied, "$.message")).contains("摘人待确认甲");
        assertThat(memberCount(attGroup)).as("未确认不摘").isEqualTo(1);

        String confirmed = unbind(attGroup, emp, DETACH_CONFIRMED);
        assertThat(code(confirmed)).as(confirmed).isEqualTo("OK");
        assertThat(memberCount(attGroup)).as("确认后摘除").isZero();
    }

    @Test
    @DisplayName("D7 摘人闸: 当月工资单未封账 (status<3) → ATT-1106 拒")
    void unbindBlockedByUnsealedMonthly() {
        long emp = onboardIn("FLOW-DET-2", "摘人待确认乙");
        long attGroup = attendanceGroupWith(List.of(emp));
        long configId = salaryConfig(attGroup);
        monthlyRow(emp, configId, YearMonth.from(OaTime.today()), 2);

        String denied = unbind(attGroup, emp, DETACH_BLOCKED);
        assertThat(code(denied)).as(denied).isEqualTo("ATT-1106");
        assertThat(JsonPath.<String>read(denied, "$.message")).contains("摘人待确认乙");
        assertThat(memberCount(attGroup)).as("未封账不摘").isEqualTo(1);
    }

    @Test
    @DisplayName("D7 摘人闸: 当月与上月工资单均已封账 (status=3) → 直接摘除放行")
    void unbindAllowedWhenBothMonthsSealed() {
        long emp = onboardIn("FLOW-DET-3", "摘人已封账丙");
        long attGroup = attendanceGroupWith(List.of(emp));
        long configId = salaryConfig(attGroup);
        YearMonth ym = YearMonth.from(OaTime.today());
        monthlyRow(emp, configId, ym, 3);
        monthlyRow(emp, configId, ym.minusMonths(1), 3);

        String allowed = unbind(attGroup, emp, DETACH_BLOCKED);
        assertThat(code(allowed)).as(allowed).isEqualTo("OK");
        assertThat(memberCount(attGroup)).isZero();
    }

    @Test
    @DisplayName("D7 组保存同步摘人: 差集命中未封账 → ATT-1106 且整次不落库; 带 confirmDetach 重提 → 摘除成功")
    void groupSaveSyncDetachNeedsConfirm() {
        long kept = onboardIn("FLOW-DET-6", "同步摘人留存");
        long removed = onboardIn("FLOW-DET-7", "同步摘人待确认");
        long attGroup = attendanceGroupWith(List.of(kept, removed));
        salaryConfig(attGroup);

        String denied = groupSave(attGroup, List.of(kept), DETACH_BLOCKED);
        assertThat(code(denied)).as(denied).isEqualTo("ATT-1106");
        assertThat(JsonPath.<String>read(denied, "$.message")).contains("同步摘人待确认");
        assertThat(memberCount(attGroup)).as("整次不落库").isEqualTo(2);

        String confirmed = groupSave(attGroup, List.of(kept), DETACH_CONFIRMED);
        assertThat(code(confirmed)).as(confirmed).isEqualTo("OK");
        assertThat(memberCount(attGroup)).as("确认后摘除").isEqualTo(1);
    }

    @Test
    @DisplayName("D5 删组闸: 该考勤组出过工资单 → 拒删 ATT-1107 (只能停用)")
    void deleteGroupWithSalaryOrdersRejected() {
        long emp = onboardIn("FLOW-DET-4", "删组闸员工");
        long attGroup = attendanceGroupWith(List.of());
        long configId = salaryConfig(attGroup);
        monthlyRow(emp, configId, YearMonth.from(OaTime.today()), 3);

        String denied = post("/api/attendance/group/delete", Map.of("id", String.valueOf(attGroup)));
        assertThat(code(denied)).as(denied).isEqualTo("ATT-1107");
        assertThat(deletedOfGroup(attGroup)).as("组仍在").isFalse();
    }

    @Test
    @DisplayName("SAL-1048: 计算对停用考勤组拒 (组员照挂也不出单)")
    void payrollRejectsDisabledAttendanceGroup() {
        long emp = onboardIn("FLOW-DET-5", "停用组算薪员");
        long attGroup = attendanceGroupWith(List.of(emp));
        long configId = salaryConfig(attGroup);
        jdbc.update("update hros_att_group set enabled = false where id = ?", attGroup);
        Map<String, Object> period = Map.of("groupId", String.valueOf(configId),
                "year", 2026, "month", 10);

        assertThat(code(post("/api/payroll/monthly/calculate", period))).as("计算拒").isEqualTo("SAL-1048");
        assertThat(jdbc.queryForObject("select count(*) from hros_sal_monthly where group_id = ? and deleted = false",
                Integer.class, configId)).as("停用组不出单").isZero();
    }

    // ---- 夹具 ----

    /** 建档 + 确认入职 (probation=0 → 正式) */
    private long onboardIn(String empNo, String name) {
        String hire = OaTime.DATE.format(OaTime.today().minusDays(30));
        String saved = post("/api/personnel/employee/save", Map.of(
                "empNo", empNo, "empName", name, "sex", 1,
                "departmentId", String.valueOf(deptTech),
                "positionId", String.valueOf(posDev), "hireDate", hire, "probationMonths", 0));
        assertThat(code(saved)).isEqualTo("OK");
        long id = Long.parseLong(dataValue(saved, "id"));
        assertThat(code(post("/api/personnel/employee/confirm-entry", Map.of(
                "id", String.valueOf(id), "hireDate", hire, "probationMonths", 0)))).isEqualTo("OK");
        return id;
    }

    /** 建考勤组 (可选成员), 返回考勤组 id */
    private long attendanceGroupWith(List<Long> employeeIds) {
        String resp = post("/api/attendance/group/save", Map.of(
                "name", "DET-" + Long.toString(System.nanoTime() % 1_000_000_000L, 36),
                "shiftId", String.valueOf(demoShiftId()), "attendanceType", 1,
                "workdays", List.of(1, 2, 3, 4, 5), "enabled", true,
                "employeeIds", employeeIds.stream().map(String::valueOf).toList()));
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        return Long.parseLong(dataValue(resp, "group.id"));
    }

    /** 考勤组配薪资设置 (挂种子「标准月度工资表」), 返回配置行 id */
    private long salaryConfig(long attGroupId) {
        String templateId = String.valueOf(idOf(
                "select id from hros_sal_template where name = '标准月度工资表' and zone = 0 and deleted = false"));
        String resp = post("/api/payroll/group/save", Map.of(
                "attendanceGroupId", String.valueOf(attGroupId), "payDay", 15, "templateId", templateId));
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        return Long.parseLong(dataValue(resp, "group.id"));
    }

    /** 摘人 (confirm 空 = 不带标志) */
    private String unbind(long attGroupId, long employeeId, int confirm) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("groupId", String.valueOf(attGroupId));
        body.put("employeeIds", List.of(String.valueOf(employeeId)));
        body.put("confirmUnsettled", confirm == DETACH_CONFIRMED);
        return post("/api/attendance/member/unbind", body);
    }

    /** 组保存 (编辑现有组, 目标成员 = employeeIds) */
    private String groupSave(long attGroupId, List<Long> employeeIds, int confirm) {
        String name = jdbc.queryForObject("select name from hros_att_group where id = ?", String.class, attGroupId);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", String.valueOf(attGroupId));
        body.put("name", name);
        body.put("shiftId", String.valueOf(demoShiftId()));
        body.put("attendanceType", 1);
        body.put("workdays", List.of(1, 2, 3, 4, 5));
        body.put("enabled", true);
        body.put("employeeIds", employeeIds.stream().map(String::valueOf).toList());
        body.put("confirmDetach", confirm == DETACH_CONFIRMED);
        return post("/api/attendance/group/save", body);
    }

    /** 工资单行直插 (只有摘人/删组闸消费 status 与组对位, 其余列走默认) */
    private void monthlyRow(long employeeId, long configId, YearMonth ym, int status) {
        jdbc.update("""
                insert into hros_sal_monthly (employee_id, stat_year, stat_month, group_id, status)
                values (?, ?, ?, ?, ?)
                """, employeeId, ym.getYear(), ym.getMonthValue(), configId, status);
    }

    private int memberCount(long attGroupId) {
        Integer count = jdbc.queryForObject("select count(*) from hros_att_group_member "
                + "where group_id = ? and deleted = false", Integer.class, attGroupId);
        assertThat(count).isNotNull();
        return count;
    }

    private boolean deletedOfGroup(long attGroupId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "select deleted from hros_att_group where id = ?", Boolean.class, attGroupId));
    }

    /** 任一未删班次 id (V144 种子; 前序考勤用例清组后仍可用) */
    private long demoShiftId() {
        return idOf("select id from hros_att_shift where deleted = false order by id limit 1");
    }

    /** DET- 段自建考勤组/配置/工资单/成员物理清 (先子后主, 重跑幂等) */
    private void deleteSelfMadeGroups() {
        jdbc.update("delete from hros_sal_monthly where group_id in (select id from hros_sal_group "
                + "where att_group_id in (select id from hros_att_group where name like 'DET-%'))");
        jdbc.update("delete from hros_sal_group where att_group_id in "
                + "(select id from hros_att_group where name like 'DET-%')");
        jdbc.update("delete from hros_att_group_member where group_id in "
                + "(select id from hros_att_group where name like 'DET-%')");
        jdbc.update("delete from hros_att_group where name like 'DET-%'");
    }
}