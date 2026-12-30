package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * V292 考勤整组封账端到端验收 (方案 v2 第二刀 D10–D15/D25/D26/D29):
 * 封账前置四类点名 (缺月报 / 在职未确认 / 当月离职有款项未确认 / 干跑不一致);
 * 封账执行 (封账行 + 名单快照 + 调休清零折钱 + 每人留痕); 封账期全部写动作拒;
 * 解封 (理由/计薪封账闸/确认态与快照保留); 重算回未确认与在册零月报建行。
 */
class AttendanceGroupMonthFlowTest extends AttendanceTestSupport {

    private long approverUserId;
    private String approverSession;
    private long deptId;

    @BeforeEach
    void approverAndDept() {
        long approverEmp = employee(null);
        approverSession = account(approverEmp);
        approverUserId = userIdOf(approverEmp);
        deptId = deptLedBy(approverEmp);
    }

    private record Fixture(long groupId, long empId) {
    }

    private Fixture groupWith(String employeeName) {
        long groupId = fixedGroup();
        return new Fixture(groupId, employeeNamed(groupId, employeeName));
    }

    private void confirmMonth(long empId, int year, int month) {
        assertOk(post("/api/attendance/monthly/confirm", ymOf(empId, year, month)));
    }

    private Map<String, Object> groupMonthRow(long groupId, int year, int month) {
        return jdbc.queryForMap("select sealed, sealed_at, sealed_by, unsealed_at, unsealed_by, "
                + "unseal_reason from hros_att_group_month where group_id = ? and stat_year = ? "
                + "and stat_month = ? and deleted = false", groupId, year, month);
    }

    private int snapshotCount(long groupId, int year, int month) {
        return jdbc.queryForObject("select count(*) from hros_att_group_month_member gm "
                + "join hros_att_group_month m on m.id = gm.group_month_id "
                + "where m.group_id = ? and m.stat_year = ? and m.stat_month = ? "
                + "and m.deleted = false and gm.deleted = false", Integer.class, groupId, year, month);
    }

    private void makeLeaver(long empId, LocalDate leaveDate) {
        jdbc.update("update hros_employee set work_status = 4 where id = ?", empId);
        jdbc.update("""
                insert into hros_employee_leave (employee_id, leave_type, leave_reason, apply_date,
                    leave_date, confirm_status)
                values (?, 1, 1, ?, ?, 1)
                """, empId, leaveDate, leaveDate);
    }

    @Test
    @DisplayName("GB01 封账前置: 在册成员缺当月月报行 → 拒 ATT-1108 并点名, 不落封账行")
    void missingMonthlyRejected() {
        long groupId = fixedGroup();
        long first = employeeNamed(groupId, "封账甲");
        assertOk(recalcGroup(groupId, 2026, 8));
        long second = employeeNamed(groupId, "封账乙");
        String resp = seal(groupId, 2026, 8);
        assertThat(code(resp)).isEqualTo("ATT-1108");
        assertThat(JsonPath.<String>read(resp, "$.message")).contains("封账乙")
                .doesNotContain("封账甲");
        assertThat(snapshotCount(groupId, 2026, 8)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from hros_att_group_month where group_id = ? "
                + "and stat_year = 2026 and stat_month = 8 and deleted = false", Integer.class,
                groupId)).isZero();
        assertThat(first).isPositive();
    }

    @Test
    @DisplayName("GB02 封账前置: 在职成员未确认 → 拒 ATT-1109 并点名")
    void onDutyUnconfirmedRejected() {
        Fixture f = groupWith("未确认甲");
        assertOk(recalcGroup(f.groupId(), 2026, 8));
        String resp = seal(f.groupId(), 2026, 8);
        assertThat(code(resp)).isEqualTo("ATT-1109");
        assertThat(JsonPath.<String>read(resp, "$.message")).contains("未确认甲");
    }

    @Test
    @DisplayName("GB03 封账前置: 当月离职者月报有非零且未确认 → 拒 ATT-1110; 确认后封账通过")
    void resignedWithUnsettledNeedsConfirm() {
        long groupId = fixedGroup();
        long leaver = employeeNamed(groupId, "离职款项甲");
        makeLeaver(leaver, LocalDate.of(2026, 8, 15));
        assertOk(recalcGroup(groupId, 2026, 8));
        String resp = seal(groupId, 2026, 8);
        assertThat(code(resp)).isEqualTo("ATT-1110");
        assertThat(JsonPath.<String>read(resp, "$.message")).contains("离职款项甲");
        confirmMonth(leaver, 2026, 8);
        pin("2026-09-01 09:00:00");
        assertOk(seal(groupId, 2026, 8));
    }

    @Test
    @DisplayName("GB04 封账前置: 当月离职者全零月报且当年调休余额 0 → 豁免确认, 封账通过并进快照")
    void resignedZeroExempt() {
        long groupId = fixedGroup();
        long leaver = employeeNamed(groupId, "离职零甲");
        makeLeaver(leaver, LocalDate.of(2026, 8, 1));
        assertOk(recalcGroup(groupId, 2026, 8));
        Map<String, Object> monthly = monthly(leaver, 2026, 8);
        assertThat(monthly).isNotNull();
        assertThat(num(monthly, "shouldDays")).isZero();
        assertThat(num(monthly, "absentDays")).isZero();
        pin("2026-09-01 09:00:00");
        assertOk(seal(groupId, 2026, 8));
        assertThat((Boolean) groupMonthRow(groupId, 2026, 8).get("sealed")).isTrue();
        assertThat(snapshotCount(groupId, 2026, 8)).isEqualTo(1);
    }

    @Test
    @DisplayName("GB05 封账前置: 日结变了月报没变 → 干跑比对拒 ATT-1111 (先重算并重新发起确认)")
    void dryRunMismatchRejected() {
        Fixture f = groupWith("干跑甲");
        day(f.empId(), "2026-08-03", "09:00", "18:00");
        assertOk(recalcGroup(f.groupId(), 2026, 8));
        confirmMonth(f.empId(), 2026, 8);
        pin("2026-09-01 09:00:00");
        day(f.empId(), "2026-08-04", "09:00", "18:00");
        assertOk(recalc(f.empId(), "2026-08-04", "2026-08-04"));
        String resp = seal(f.groupId(), 2026, 8);
        assertThat(code(resp)).isEqualTo("ATT-1111");
        assertThat(JsonPath.<String>read(resp, "$.message"))
                .contains("干跑甲").contains("请先重算并重新发起确认");
        assertOk(recalcMonth(f.empId(), 2026, 8));
        confirmMonth(f.empId(), 2026, 8);
        pin("2026-09-01 09:00:00");
        assertOk(seal(f.groupId(), 2026, 8));
    }

    @Test
    @DisplayName("GB06 封账执行: 封账行 + 名单快照 + 调休清零折钱 + 每人 action=1 留痕; 重封拒 ATT-1113")
    void sealWritesStateSnapshotSettleAndAudit() {
        Fixture f = groupWith("封账执行甲");
        moveTo(f.empId(), deptId);
        String session = account(f.empId());
        pin("2026-08-03 10:00:00");
        long form = apply(session, overtimeAt("2026-08-04", "18:00", "20:00"), approverUserId);
        pin("2026-08-05 09:00:00");
        day(f.empId(), "2026-08-04", "09:00", "20:00");
        assertOk(approve(approverSession, form));
        assertThat(compMinutes(f.empId())).isEqualTo(120);
        assertOk(recalcGroup(f.groupId(), 2026, 8));
        confirmMonth(f.empId(), 2026, 8);
        pin("2026-09-01 09:00:00");
        String resp = seal(f.groupId(), 2026, 8);
        assertOk(resp);
        assertThat(JsonPath.parse(resp).read("$.data.sealed", Boolean.class)).isTrue();
        assertThat(dataValue(resp, "sealedAt")).isNotEmpty();
        Map<String, Object> row = groupMonthRow(f.groupId(), 2026, 8);
        assertThat((Boolean) row.get("sealed")).isTrue();
        assertThat(row.get("sealed_at")).isNotNull();
        assertThat(row.get("sealed_by")).isNotNull();
        assertThat(snapshotCount(f.groupId(), 2026, 8)).isEqualTo(1);
        assertThat(compMinutes(f.empId())).isZero();
        Map<String, Object> monthly = monthly(f.empId(), 2026, 8);
        assertThat(num(monthly, "overtimePayMinutes")).isEqualTo(120);
        assertThat(jdbc.queryForObject("select pay_settled_at from hros_att_monthly "
                + "where employee_id = ? and stat_year = 2026 and stat_month = 8 and deleted = false",
                Object.class, f.empId())).isNotNull();
        assertThat(jdbc.queryForObject("select count(*) from hros_att_monthly_adjust_log "
                + "where employee_id = ? and stat_year = 2026 and stat_month = 8 and action = 1",
                Integer.class, f.empId())).isEqualTo(1);
        // 封账后挂人: 快照不变 (D29); 重复封账拒 ATT-1113
        long later = employeeNamed(f.groupId(), "封账后挂入");
        assertThat(later).isPositive();
        assertThat(snapshotCount(f.groupId(), 2026, 8)).isEqualTo(1);
        assertThat(code(seal(f.groupId(), 2026, 8))).isEqualTo("ATT-1113");
    }

    @Test
    @DisplayName("GB07 封账期: 重算/补录/日调整/改判/确认/取消确认/下发通知全拒 ATT-1082, 数据不变")
    void sealedMonthRejectsAllWrites() {
        Fixture f = groupWith("封账锁甲");
        day(f.empId(), "2026-08-03", "09:00", "18:00");
        assertOk(recalcGroup(f.groupId(), 2026, 8));
        confirmMonth(f.empId(), 2026, 8);
        pin("2026-09-01 09:00:00");
        assertOk(seal(f.groupId(), 2026, 8));
        int lateBefore = num(monthly(f.empId(), 2026, 8), "lateCount");
        assertThat(code(recalcMonth(f.empId(), 2026, 8))).isEqualTo("ATT-1082");
        assertThat(code(recalcGroup(f.groupId(), 2026, 8))).isEqualTo("ATT-1082");
        assertThat(code(post("/api/attendance/punch/record", Map.of("employeeId",
                String.valueOf(f.empId()), "punchType", 1, "punchedAt", "2026-08-04 09:00:00"))))
                .isEqualTo("ATT-1082");
        assertThat(code(recalc(f.empId(), "2026-08-03", "2026-08-03"))).isEqualTo("ATT-1082");
        assertThat(code(post("/api/attendance/daily-adjust/set", Map.of("employeeId",
                String.valueOf(f.empId()), "date", "2026-08-03", "value", 3, "reason", "封账后改"))))
                .isEqualTo("ATT-1082");
        assertThat(code(adjust(f.empId(), 2026, 8, "lateCount", 9, "封账后改判"))).isEqualTo("ATT-1082");
        assertThat(code(post("/api/attendance/monthly/confirm", ymOf(f.empId(), 2026, 8))))
                .isEqualTo("ATT-1082");
        assertThat(code(post("/api/attendance/monthly/cancel-confirm", ymOf(f.empId(), 2026, 8))))
                .isEqualTo("ATT-1082");
        assertThat(code(post("/api/attendance/monthly/notify", Map.of("year", "2026", "month", "8",
                "action", 1)))).isEqualTo("ATT-1082");
        Map<String, Object> after = monthly(f.empId(), 2026, 8);
        assertThat(num(after, "lateCount")).isEqualTo(lateBefore);
        assertThat(num(after, "confirmStatus")).isEqualTo(1);
        assertThat((Boolean) groupMonthRow(f.groupId(), 2026, 8).get("sealed")).isTrue();
    }

    @Test
    @DisplayName("GB08 解封: 理由必填 ATT-1086 / 计薪封账拒 ATT-1114; 成功后确认态与快照保留, 再解封拒 ATT-1112")
    void unsealGatesAndPreservesState() {
        Fixture f = groupWith("解封甲");
        assertOk(recalcGroup(f.groupId(), 2026, 8));
        confirmMonth(f.empId(), 2026, 8);
        pin("2026-09-01 09:00:00");
        assertOk(seal(f.groupId(), 2026, 8));
        assertThat(code(unseal(f.groupId(), 2026, 8, ""))).isEqualTo("ATT-1086");
        long payrollGroupId = payrollConfigSealed(f.groupId(), f.empId());
        assertThat(payrollGroupId).isPositive();
        assertThat(code(unseal(f.groupId(), 2026, 8, "先解计薪"))).isEqualTo("ATT-1114");
        jdbc.update("update hros_sal_monthly set status = 1 where group_id = ? "
                + "and stat_year = 2026 and stat_month = 8", payrollGroupId);
        assertOk(unseal(f.groupId(), 2026, 8, "人事复核解封"));
        Map<String, Object> row = groupMonthRow(f.groupId(), 2026, 8);
        assertThat((Boolean) row.get("sealed")).isFalse();
        assertThat(row.get("unsealed_at")).isNotNull();
        assertThat(row.get("unsealed_by")).isNotNull();
        assertThat(row.get("unseal_reason")).isEqualTo("人事复核解封");
        assertThat(num(monthly(f.empId(), 2026, 8), "confirmStatus")).isEqualTo(1);
        assertThat(snapshotCount(f.groupId(), 2026, 8)).isEqualTo(1);
        assertThat(code(unseal(f.groupId(), 2026, 8, "再解一次"))).isEqualTo("ATT-1112");
    }

    @Test
    @DisplayName("GB10 月报列表 groupId 筛选: 按员工当前考勤组成员收窄; 非法 groupId 折未筛选")
    void monthlyPageGroupFilter() {
        Fixture inGroup = groupWith("组筛甲");
        Fixture otherGroup = groupWith("组筛乙");
        assertOk(recalcGroup(inGroup.groupId(), 2026, 8));
        assertOk(recalcGroup(otherGroup.groupId(), 2026, 8));
        String filtered = get("/api/attendance/monthlies?year=2026&month=8&groupId="
                + inGroup.groupId() + "&size=100");
        assertThat(rows(filtered)).extracting(r -> String.valueOf(r.get("employeeId")))
                .contains(String.valueOf(inGroup.empId()))
                .doesNotContain(String.valueOf(otherGroup.empId()));
        String invalid = get("/api/attendance/monthlies?year=2026&month=8&groupId=abc&size=100");
        assertThat(rows(invalid)).extracting(r -> String.valueOf(r.get("employeeId")))
                .contains(String.valueOf(inGroup.empId()), String.valueOf(otherGroup.empId()));
    }

    @Test
    @DisplayName("GB09 未封账重算: 已确认者重算回未确认并清确认人/时刻; 在册零月报保留, 不在册无日结清行")
    void recalcResetsConfirmationAndBuildsScopeRows() {
        Fixture f = groupWith("重算确认甲");
        assertOk(recalcGroup(f.groupId(), 2026, 8));
        confirmMonth(f.empId(), 2026, 8);
        assertThat(num(monthly(f.empId(), 2026, 8), "confirmStatus")).isEqualTo(1);
        assertOk(recalcMonth(f.empId(), 2026, 8));
        Map<String, Object> after = monthly(f.empId(), 2026, 8);
        assertThat(num(after, "confirmStatus")).isZero();
        Map<String, Object> audit = jdbc.queryForMap("select confirmed_by, confirmed_at "
                + "from hros_att_monthly where employee_id = ? and stat_year = 2026 and stat_month = 8 "
                + "and deleted = false", f.empId());
        assertThat(audit.get("confirmed_by")).isNull();
        assertThat(audit.get("confirmed_at")).isNull();
        // 不在在册口径 (上月已离职) 且无日结: 旧语义清行
        long leftGroup = fixedGroup();
        long left = employeeNamed(leftGroup, "上月离职甲");
        makeLeaver(left, LocalDate.of(2026, 7, 31));
        jdbc.update("insert into hros_att_monthly (employee_id, stat_year, stat_month, confirm_status) "
                + "values (?, 2026, 8, 1)", left);
        assertOk(recalcMonth(left, 2026, 8));
        assertThat(monthly(left, 2026, 8)).isNull();
    }

    /** 建薪资配置并造该月计薪单全已确认锁定 (解封计薪封账闸夹具) */
    private long payrollConfigSealed(long attGroupId, long empId) {
        String templateName = uniq("SEAL-PAY") + "-TPL";
        jdbc.update("insert into hros_sal_template (name, item_ids) values (?, '[]'::jsonb)",
                templateName);
        long templateId = idOf("select id from hros_sal_template where name = '" + templateName + "'");
        jdbc.update("insert into hros_sal_group (pay_day, template_id, att_group_id) "
                + "values (10, ?, ?)", templateId, attGroupId);
        long groupId = idOf("select id from hros_sal_group where att_group_id = " + attGroupId
                + " and deleted = false");
        jdbc.update("insert into hros_sal_monthly (employee_id, stat_year, stat_month, group_id, status) "
                + "values (?, 2026, 8, ?, 3)", empId, groupId);
        return groupId;
    }
}