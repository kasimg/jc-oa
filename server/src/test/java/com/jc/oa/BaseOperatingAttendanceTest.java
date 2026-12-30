package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * 基地纯净考勤组、组织节点改绑拦截与整组封账快照集成测试 (ticket 02).
 */
@Tag("data-safety")
class BaseOperatingAttendanceTest extends BaseOperatingAttendanceFixture {

    @Test
    @DisplayName("T02-01 单基地多考勤组与纯净归属: 拒绝未启用基地/混入总部/保密区/他基地, 拒绝总部组混入启用基地人员")
    void pureBaseGroup_supportsMultipleGroups_andRejectsMixingHqConfidentialOrOtherBase() {
        long shiftId = stdShift();
        assertThat(code(post("/api/attendance/group/save", Map.of(
                "name", uniq("G-DISABLED"), "shiftId", String.valueOf(shiftId), "attendanceType", 1,
                "workdays", MON_TO_FRI, "baseId", String.valueOf(baseDisabled))))).isEqualTo("ATT-1121");

        long g1 = saveBaseGroup("G-A1", shiftId, 1, baseA, empA1);
        long g2 = saveBaseGroup("G-A2", shiftId, 2, baseA, empA2);
        assertThat(jdbc.queryForObject("select base_id from hros_att_group where id = ?", Long.class, g1)).isEqualTo(baseA);
        assertThat(jdbc.queryForObject("select base_id from hros_att_group where id = ?", Long.class, g2)).isEqualTo(baseA);

        assertPureMixingBlocked(shiftId, g1);
    }

    private void assertPureMixingBlocked(long shiftId, long g1) {
        assertThat(code(bind(g1, empHq))).isEqualTo("ATT-1123");
        assertThat(code(bind(g1, empConf))).isEqualTo("ATT-1123");
        assertThat(code(bind(g1, empB1))).isEqualTo("ATT-1123");
        assertThat(code(post("/api/attendance/member/bind", Map.of(
                "groupId", String.valueOf(g1), "employeeIds", List.of(String.valueOf(empB1)), "skipBound", true))))
                .isEqualTo("ATT-1123");
        assertThat(code(post("/api/attendance/group/save", Map.of(
                "name", uniq("G-MIX"), "shiftId", String.valueOf(shiftId), "attendanceType", 1,
                "workdays", MON_TO_FRI, "baseId", String.valueOf(baseA), "departmentIds", List.of(String.valueOf(deptB))))))
                .isEqualTo("ATT-1123");
        long hqGroup = fixedGroup();
        assertThat(code(bind(hqGroup, empA1))).isEqualTo("ATT-1124");
    }

    @Test
    @DisplayName("T02-02 改绑组织节点拦截: 基地名下活跃考勤组存在新子树外成员时拒 BASE-1044, 清出后放行")
    void rebindEnabledBase_blockedWhenActiveAttendanceGroupHasMembersOutsideNewSubtree() {
        long g1 = saveBaseGroup("G-REBIND", stdShift(), 1, baseA, empA1);

        String blocked = post("/api/base/save", Map.of(
                "id", baseA, "name", "常州二期基地", "deptId", deptANew, "status", 1, "confirmRebind", true));
        assertThat(code(blocked)).isEqualTo("BASE-1044");

        assertOk(post("/api/attendance/member/unbind", Map.of(
                "groupId", String.valueOf(g1), "employeeIds", List.of(String.valueOf(empA1)), "confirmUnsettled", true)));
        assertOk(post("/api/base/save", Map.of(
                "id", baseA, "name", "常州二期基地", "deptId", deptANew, "status", 1, "confirmRebind", true)));
    }

    @Test
    @DisplayName("T02-03 整组封账固化 base_id 与名单快照 + 纯净基地跳过调休清零 + 调组/停号/离职不改快照 + 总部封账回归")
    void pureBaseGroupSeal_persistsBaseId_freezesSnapshot_skipsCompensatory_andPreservesHqSealBehavior() {
        long shiftId = stdShift();
        long g1 = saveBaseGroup("G-SEAL-A1", shiftId, 1, baseA, empA1, empA2);
        long g2 = saveBaseGroup("G-SEAL-A2", shiftId, 1, baseA);
        long hqGroup = fixedGroup();
        assertOk(bind(hqGroup, empHq));

        String empA1Cookie = account(empA1);
        assertThat(account(empA2)).isNotEmpty();
        grantOvertimeForBaseAndHq(empA1Cookie, account(empHq));
        confirmAndVerifyOperator(g1, hqGroup, empA1Cookie);
        sealAndAssertCompOffBehavior(g1, hqGroup);
        assertPostSealChangesKeepSnapshot(g1, g2);
    }

    private void grantOvertimeForBaseAndHq(String empA1Cookie, String empHqCookie) {
        long approverEmp = onboard(uniq("BOAPR"), "审批主管", 0, LocalDate.of(2026, 1, 5));
        moveTo(approverEmp, deptHq);
        String approverCookie = account(approverEmp);
        long approverUserId = userIdOf(approverEmp);

        pin("2026-08-03 10:00:00");
        long formA1 = apply(empA1Cookie, overtimeAt("2026-08-04", "18:00", "20:00"), approverUserId);
        long formHq = apply(empHqCookie, overtimeAt("2026-08-04", "18:00", "20:00"), approverUserId);
        pin("2026-08-05 09:00:00");
        day(empA1, "2026-08-04", "09:00", "20:00");
        day(empHq, "2026-08-04", "09:00", "20:00");
        assertOk(approve(approverCookie, formA1));
        assertOk(approve(approverCookie, formHq));
        assertThat(compMinutes(empA1)).isEqualTo(120);
        assertThat(compMinutes(empHq)).isEqualTo(120);
    }

    private void confirmAndVerifyOperator(long g1, long hqGroup, String empA1Cookie) {
        assertOk(recalcGroup(g1, 2026, 8));
        assertOk(recalcGroup(hqGroup, 2026, 8));
        assertOk(postAs(empA1Cookie, "/api/attendance/self/monthly/confirm", Map.of("year", "2026", "month", "8")));
        assertOk(post("/api/attendance/monthly/confirm", ymOf(empA2, 2026, 8)));
        assertOk(post("/api/attendance/monthly/confirm", ymOf(empHq, 2026, 8)));

        Map<String, Object> mA1 = monthly(empA1, 2026, 8);
        Map<String, Object> mA2 = monthly(empA2, 2026, 8);
        assertThat(String.valueOf(mA1.get("confirmedBy"))).isEqualTo(String.valueOf(userIdOf(empA1)));
        assertThat(String.valueOf(mA2.get("confirmedBy"))).isEqualTo(String.valueOf(adminId()));
        assertThat(String.valueOf(mA2.get("confirmedAt"))).isNotEmpty();
    }

    private void sealAndAssertCompOffBehavior(long g1, long hqGroup) {
        pin("2026-09-01 09:00:00");
        String sealBaseResp = seal(g1, 2026, 8);
        assertOk(sealBaseResp);
        assertThat(String.valueOf(JsonPath.parse(sealBaseResp).read("$.data.baseId", Object.class)))
                .isEqualTo(String.valueOf(baseA));
        assertThat(sealedBaseId(g1)).isEqualTo(baseA);
        assertThat(compMinutes(empA1)).isEqualTo(120);
        assertThat(num(monthly(empA1, 2026, 8), "overtimePayMinutes")).isZero();
        assertThat(jdbc.queryForObject("select count(*) from hros_leave_balance_log where employee_id = ? and change_type = 7 and deleted = false",
                Integer.class, empA1)).isZero();

        assertOk(seal(hqGroup, 2026, 8));
        assertThat(sealedBaseId(hqGroup)).isNull();
        assertThat(compMinutes(empHq)).isZero();
        assertThat(num(monthly(empHq, 2026, 8), "overtimePayMinutes")).isEqualTo(120);
        assertThat(jdbc.queryForObject("select count(*) from hros_leave_balance_log where employee_id = ? and change_type = 7 and deleted = false",
                Integer.class, empHq)).isEqualTo(1);
    }

    private void assertPostSealChangesKeepSnapshot(long g1, long g2) {
        assertOk(post("/api/attendance/member/unbind", Map.of(
                "groupId", String.valueOf(g1), "employeeIds", List.of(String.valueOf(empA1), String.valueOf(empA2)), "confirmUnsettled", true)));
        assertOk(bind(g2, empA1));
        jdbc.update("update sys_user set status = 1 where id = ?", userIdOf(empA2));
        jdbc.update("update hros_employee set work_status = 4 where id = ?", empA2);

        List<Long> snapshotEmps = jdbc.queryForList("""
                select gm.employee_id from hros_att_group_month_member gm
                  join hros_att_group_month m on m.id = gm.group_month_id
                 where m.group_id = ? and m.stat_year = 2026 and m.stat_month = 8 and m.deleted = false and gm.deleted = false
                 order by gm.employee_id
                """, Long.class, g1);
        assertThat(snapshotEmps).containsExactlyInAnyOrder(empA1, empA2);
        assertThat(sealedBaseId(g1)).isEqualTo(baseA);
    }

    private Long sealedBaseId(long groupId) {
        return jdbc.queryForObject(
                "select base_id from hros_att_group_month where group_id = ? and stat_year = 2026 and stat_month = 8 and deleted = false",
                Long.class, groupId);
    }
}
