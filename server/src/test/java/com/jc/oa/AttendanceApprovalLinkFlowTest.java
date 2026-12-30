package com.jc.oa;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 审批联动与权限回归 (LV / AP / OT / AU 回归类): 请假冲抵与驳回、跨月请假、补卡恢复、销假回滚余额、
 * 无扣减流水销假拒、调换班改矩阵、加班驳回不入账、封账月加班入当前余额、拨钟 OT09、员工不能调管理
 * 接口、非当前节点处理人拒批。部门负责人 = 测试审批人 (请假走「部门负责人」种子路由), 其余显式指派。
 */
class AttendanceApprovalLinkFlowTest extends AttendanceTestSupport {

    private record Who(long emp, String session) {
    }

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

    private Who applicant(long groupId) {
        long emp = employee(groupId);
        moveTo(emp, deptId);
        return new Who(emp, account(emp));
    }

    private long approved(Who who, Map<String, Object> form) {
        long id = apply(who.session(), form, approverUserId);
        assertOk(approve(approverSession, id));
        approveOfficers(id);
        return id;
    }

    /** 总经办复审 (配给刀 V210 种子: >3 天单 members=seed_apr01~03 依次; ≤3 天单已终审跳过) */
    private void approveOfficers(long formId) {
        if (formStatus(formId) != 1) {
            return;
        }
        for (String name : List.of("seed_apr01", "seed_apr02", "seed_apr03")) {
            var login = rest.postForEntity("/api/auth/login",
                    Map.of("username", name, "password", "Approve2026"), String.class);
            approve(login.getHeaders().getFirst("Set-Cookie"), formId);
        }
    }

    private static Map<String, Object> leave(int type, String from, String to) {
        return Map.of("formType", 9, "leaveType", type, "startDate", from, "endDate", to, "ext", "{\"hours\":2}"); // 小时制 APR-1124: 全 type=1 统一带 2 小时
    }

    private String reject(long formId) {
        return postAs(approverSession, "/api/approval/form/reject", Map.of("id", String.valueOf(formId), "comment", "驳回"));
    }

    private BigDecimal remaining(long emp, int type) {
        return rows(get("/api/attendance/leave-balances?year=2026&employeeId=" + emp)).stream()
                .filter(r -> ((Number) r.get("leaveType")).intValue() == type)
                .map(r -> new BigDecimal(String.valueOf(r.get("remainingDays")))).findFirst().orElseThrow();
    }

    private List<Map<String, Object>> credits(long emp) {
        return rows(get("/api/attendance/leave-balance-logs?year=2026&leaveType=6&employeeId=" + emp)).stream()
                .filter(r -> ((Number) r.get("changeType")).intValue() == 5).toList();
    }

    @Test
    @DisplayName("LV03/LV09 请假通过经重算当日冲抵为请假 (V222 摘回写自动重算); 驳回不冲抵 (旷工)")
    void leaveOffsetsAndRejectDoesNot() {
        Who a = applicant(fixedGroup());
        approved(a, leave(1, "2026-08-05", "2026-08-05"));
        assertOk(recalc(a.emp(), "2026-08-05", "2026-08-05"));
        assertThat(statusOn(a.emp(), "2026-08-05")).isEqualTo(6);
        Who b = applicant(fixedGroup());
        assertOk(reject(apply(b.session(), leave(1, "2026-08-05", "2026-08-05"), approverUserId)));
        assertOk(recalc(b.emp(), "2026-08-05", "2026-08-05"));
        assertThat(statusOn(b.emp(), "2026-08-05")).isEqualTo(5);
    }

    @Test
    @DisplayName("LV10 跨月请假: 7/30、7/31、8/3 均冲抵")
    void crossMonthLeave() {
        Who a = applicant(fixedGroup());
        approved(a, leave(1, "2026-07-30", "2026-08-03"));
        assertOk(recalc(a.emp(), "2026-07-30", "2026-08-03"));
        for (String d : List.of("2026-07-30", "2026-07-31", "2026-08-03")) {
            assertThat(statusOn(a.emp(), d)).as(d).isEqualTo(6);
        }
    }
    @Test
    @DisplayName("AP01 补卡通过: 补流水 (来源 5) 并经重算恢复, 缺卡日恢复正常 (V222 摘回写自动重算)")
    void patchCardRestoresDay() {
        pin("2026-08-04 12:00:00");
        Who a = applicant(fixedGroup());
        day(a.emp(), "2026-08-04", "09:00", null);
        assertOk(recalc(a.emp(), "2026-08-04", "2026-08-04"));
        assertThat(statusOn(a.emp(), "2026-08-04")).isEqualTo(4);
        // V241 起 13 型补卡有种入定义 (seed_apr01~03 或签), 定义优先于自选链 ——
        // 部门负责人不再是节点指派人 (APR-1030), 审批走种子组 (或签首审即终局)
        long id = apply(a.session(), Map.of("formType", 13, "startDate", "2026-08-04",
                "ext", "{\"workDate\":\"2026-08-04\",\"stageNo\":1,\"punchedAt\":\"2026-08-04 18:00:00\"}"),
                approverUserId);
        approveOfficers(id);
        assertOk(recalc(a.emp(), "2026-08-04", "2026-08-04"));
        assertThat(statusOn(a.emp(), "2026-08-04")).isEqualTo(1);
        assertThat(rows(get("/api/attendance/punches?employeeId=" + a.emp() + "&from=2026-08-04&to=2026-08-04")))
                .extracting(r -> ((Number) r.get("source")).intValue()).contains(5);
    }

    @Test
    @DisplayName("AP06/AP07/F1 销假: 年假余额回滚; 事假可销 (无扣减流水只恢复考勤); 销后经重算恢复出勤 (V222 摘回写自动重算)")
    void cancelLeave() {
        Who a = applicant(fixedGroup());
        assertOk(post("/api/attendance/leave-balance/save", Map.of("employeeId", String.valueOf(a.emp()), "leaveType", 5, "year", "2026", "grantedDays", 5)));
        long annual = approved(a, leave(5, "2026-08-05", "2026-08-05"));
        assertOk(recalc(a.emp(), "2026-08-05", "2026-08-05"));
        assertThat(statusOn(a.emp(), "2026-08-05")).isEqualTo(6);
        approved(a, Map.of("formType", 32, "startDate", "2026-08-05", "endDate", "2026-08-05",
                "ext", "{\"originFormId\":\"" + annual + "\"}"));
        assertThat(remaining(a.emp(), 5)).isEqualByComparingTo("5");
        assertOk(recalc(a.emp(), "2026-08-05", "2026-08-05"));
        assertThat(statusOn(a.emp(), "2026-08-05")).isEqualTo(5);
        Who b = applicant(fixedGroup());
        long personal = approved(b, leave(1, "2026-08-05", "2026-08-05"));
        assertOk(recalc(b.emp(), "2026-08-05", "2026-08-05"));
        assertThat(statusOn(b.emp(), "2026-08-05")).isEqualTo(6);
        approved(b, Map.of("formType", 32, "startDate", "2026-08-05", "endDate", "2026-08-05",
                "ext", "{\"originFormId\":\"" + personal + "\"}"));
        assertOk(recalc(b.emp(), "2026-08-05", "2026-08-05"));
        assertThat(statusOn(b.emp(), "2026-08-05")).isEqualTo(5);
    }

    @Test
    @DisplayName("AP08/F1 销假原单闸: 引用他人请假单 / 非请假单 / 已被另一销假单撤销的原单, 审批拒 ATT-1072")
    void cancelOriginGate() {
        Who a = applicant(fixedGroup());
        long mine = approved(a, leave(1, "2026-08-05", "2026-08-05"));
        Who b = applicant(fixedGroup());
        long foreign = apply(b.session(), Map.of("formType", 32, "startDate", "2026-08-05",
                "endDate", "2026-08-05", "ext", "{\"originFormId\":\"" + mine + "\"}"), approverUserId);
        assertThat(code(approve(approverSession, foreign))).isEqualTo("ATT-1072");
        long cancel = apply(a.session(), Map.of("formType", 32, "startDate", "2026-08-05",
                "endDate", "2026-08-05", "ext", "{\"originFormId\":\"" + mine + "\"}"), approverUserId);
        assertOk(approve(approverSession, cancel));
        long again = apply(a.session(), Map.of("formType", 32, "startDate", "2026-08-05",
                "endDate", "2026-08-05", "ext", "{\"originFormId\":\"" + mine + "\"}"), approverUserId);
        assertThat(code(approve(approverSession, again))).isEqualTo("ATT-1072");
    }

    @Test
    @DisplayName("AP09 排班员工调换班通过: 矩阵改为目标班, 来源调换班 (3)")
    void shiftExchangeRewritesSchedule() {
        long std = stdShift();
        long late = shift(Map.of("workStart", "14:00", "workEnd", "22:00", "restStart", "17:00", "restEnd", "17:30", "graceMinutes", 0));
        Who a = applicant(group(std, 2, MON_TO_FRI));
        assertOk(post("/api/attendance/schedule/set", Map.of("employeeId", String.valueOf(a.emp()),
                "startDate", "2026-08-05", "shiftId", String.valueOf(std))));
        approved(a, Map.of("formType", 30, "startDate", "2026-08-05",
                "ext", "{\"workDate\":\"2026-08-05\",\"targetShiftId\":\"" + late + "\"}"));
        Map<String, Object> cell = rows(get("/api/attendance/schedules?employeeId=" + a.emp() + "&from=2026-08-05&to=2026-08-05")).get(0);
        assertThat(String.valueOf(cell.get("shiftId"))).isEqualTo(String.valueOf(late));
        assertThat(((Number) cell.get("source")).intValue()).isEqualTo(3);
    }

    @Test
    @DisplayName("调班目标班次不存在: 批准拒 ATT-1044 整单回滚, 排班矩阵不动 (存在闸照 setSchedule)")
    void shiftExchangeDanglingShiftRejected() {
        long std = stdShift();
        Who a = applicant(group(std, 2, MON_TO_FRI));
        assertOk(post("/api/attendance/schedule/set", Map.of("employeeId", String.valueOf(a.emp()),
                "startDate", "2026-08-05", "shiftId", String.valueOf(std))));
        long formId = apply(a.session(), Map.of("formType", 30, "startDate", "2026-08-05",
                "ext", "{\"workDate\":\"2026-08-05\",\"targetShiftId\":\"99999999\"}"), approverUserId);
        assertThat(code(approve(approverSession, formId))).isEqualTo("ATT-1044");
        Map<String, Object> cell = rows(get("/api/attendance/schedules?employeeId=" + a.emp() + "&from=2026-08-05&to=2026-08-05")).get(0);
        assertThat(String.valueOf(cell.get("shiftId"))).as("拒后矩阵不动").isEqualTo(String.valueOf(std));
        assertThat(formStatus(formId)).as("整单回滚仍在审批中").isEqualTo(1);
    }

    @Test
    @DisplayName("OT12/OT10 加班: 驳回不入账; 封账月加班审批照过, 调休入余额且该月月报不变 (C1 须提前申请: 拨钟到加班前提交)")
    void overtimeRejectAndSealedMonth() {
        pin("2026-08-03 08:00:00");
        Who a = applicant(fixedGroup());
        assertOk(reject(apply(a.session(), overtimeAt("2026-08-04", "18:00", "20:00"), approverUserId)));
        assertThat(credits(a.emp())).isEmpty();
        Who b = applicant(fixedGroup());
        day(b.emp(), "2026-08-03", "09:00", "18:00");
        day(b.emp(), "2026-08-07", "09:00", "20:00");
        assertOk(recalc(b.emp(), "2026-08-03", "2026-08-03"));
        assertOk(recalcMonth(b.emp(), 2026, 8));
        assertOk(post("/api/attendance/monthly/confirm", Map.of("employeeId", String.valueOf(b.emp()),
                "year", "2026", "month", "8")));
        Map<String, Object> before = monthly(b.emp(), 2026, 8);
        long form = apply(b.session(), overtimeAt("2026-08-07", "18:00", "20:00"), approverUserId);
        pin("2026-08-08 08:00:00");
        assertOk(approve(approverSession, form));
        assertThat(monthly(b.emp(), 2026, 8)).isEqualTo(before);
        assertThat(credits(b.emp())).isNotEmpty();
    }

    @Test
    @DisplayName("OT09 拨钟: 加班前一天提交、加班次日才审批 —— 照常通过并按打卡计时入调休 (18:00 起、20:00 下班卡 = 120 分钟)")
    void lateApprovalStillCounts() {
        Who a = applicant(fixedGroup());
        pin("2026-08-03 17:00:00");
        long id = apply(a.session(), overtimeAt("2026-08-04", "18:00", "20:00"), approverUserId);
        pin("2026-08-05 10:00:00");
        day(a.emp(), "2026-08-04", "09:00", "20:00");
        assertOk(approve(approverSession, id));
        assertThat(formStatus(id)).isEqualTo(2);
        assertThat(creditedMinutes(a.emp())).containsExactly(120);
    }

    @Test
    @DisplayName("AU01/AU03 员工调管理接口全拒; 非当前节点处理人审批拒 APR-1030")
    void permissionGates() {
        pin("2026-08-03 10:00:00");
        Who a = applicant(fixedGroup());
        String self = String.valueOf(a.emp());
        assertThat(code(postAs(a.session(), "/api/attendance/schedule/set",
                Map.of("employeeId", self, "startDate", "2026-08-05")))).isNotEqualTo("OK");
        assertThat(code(postAs(a.session(), "/api/attendance/punch/record",
                Map.of("employeeId", self, "punchType", 1, "punchedAt", "2026-08-05 09:00:00")))).isNotEqualTo("OK");
        assertThat(code(postAs(a.session(), "/api/attendance/daily/recalc",
                Map.of("employeeId", self, "startDate", "2026-08-05", "endDate", "2026-08-05")))).isNotEqualTo("OK");
        long id = apply(a.session(), overtimeAt("2026-08-04", "18:00", "20:00"), approverUserId);
        Who other = applicant(fixedGroup());
        assertThat(code(approve(other.session(), id))).isEqualTo("APR-1030");
    }

    @Test
    @DisplayName("F5/LV01 7.5h 标准班请 1 天年假扣 1 天 (不再按 8 小时折 0.9)")
    void leaveDayNotScaledByHours() {
        Who a = applicant(fixedGroup());
        grant(a.emp(), 5, 5);
        approved(a, leave(5, "2026-08-05", "2026-08-05"));
        assertThat(remaining(a.emp(), 5)).isEqualByComparingTo("4");
    }

    @Test
    @DisplayName("F6/MR08 封账月: 补录打卡与日结重算拒 ATT-1082")
    void sealedMonthLocksDailyOps() {
        long groupId = fixedGroup();
        Who a = applicant(groupId);
        day(a.emp(), "2026-08-03", "09:00", "18:00");
        assertOk(recalc(a.emp(), "2026-08-03", "2026-08-03"));
        assertOk(recalcMonth(a.emp(), 2026, 8));
        assertOk(post("/api/attendance/monthly/confirm",
                Map.of("employeeId", String.valueOf(a.emp()), "year", "2026", "month", "8")));
        pin("2026-09-01 09:00:00");
        assertOk(seal(groupId, 2026, 8));
        assertThat(code(post("/api/attendance/punch/record", Map.of("employeeId", String.valueOf(a.emp()),
                "punchType", 1, "punchedAt", "2026-08-04 09:00:00")))).isEqualTo("ATT-1082");
        assertThat(code(recalc(a.emp(), "2026-08-03", "2026-08-03"))).isEqualTo("ATT-1082");
    }

    @Test
    @DisplayName("F13/SC14 已批调换班的格不被重铺冲掉: 换晚班 → 重铺 → 仍晚班 (来源 3)")
    void planRunKeepsExchangedCell() {
        long std = stdShift();
        long late = shift(Map.of("workStart", "14:00", "workEnd", "22:00", "restStart", "17:00", "restEnd", "17:30", "graceMinutes", 0));
        Who a = applicant(group(std, 2, MON_TO_FRI));
        assertOk(post("/api/attendance/schedule/set", Map.of("employeeId", String.valueOf(a.emp()),
                "startDate", "2026-08-05", "shiftId", String.valueOf(std))));
        approved(a, Map.of("formType", 30, "startDate", "2026-08-05",
                "ext", "{\"workDate\":\"2026-08-05\",\"targetShiftId\":\"" + late + "\"}"));
        assertOk(post("/api/attendance/schedule/set", Map.of("employeeId", String.valueOf(a.emp()),
                "startDate", "2026-08-06", "shiftId", String.valueOf(std))));
        Map<String, Object> cell = rows(get("/api/attendance/schedules?employeeId=" + a.emp()
                + "&from=2026-08-05&to=2026-08-05")).get(0);
        assertThat(String.valueOf(cell.get("shiftId"))).isEqualTo(String.valueOf(late));
        assertThat(((Number) cell.get("source")).intValue()).isEqualTo(3);
    }

    private void grant(long emp, int leaveType, int days) {
        assertOk(post("/api/attendance/leave-balance/save", Map.of("employeeId",
                String.valueOf(emp), "leaveType", leaveType, "year", "2026", "grantedDays", days)));
    }
}
