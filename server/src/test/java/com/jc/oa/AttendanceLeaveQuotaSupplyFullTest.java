package com.jc.oa;

import com.jc.oa.common.web.BizException;
import com.jc.oa.hros.attendance.service.AttendanceLeaveAutoGrantRunner;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 配给全覆盖增补 (表单回写策略化刀·用户测试要求①): 自动配给员工情况 —— 10/15 天司龄档、
 * 离职/待入职不配、方案闸 ATT-1088、任何来源流水即跳 (人工优先); 手动配给 —— 年假发放/扣减/
 * 超余拒 ATT-1071/清零全谱、调休分钟账折算 (1 天 = 班次全天 450min)、非余额假种 12 码位
 * 全拒 ATT-1064、附件落流水留痕 (V209)。基础档位/首配特例/病假超档/设值见
 * AttendanceLeaveQuotaSupplyFlowTest, 不重复。
 */
class AttendanceLeaveQuotaSupplyFullTest extends AttendanceTestSupport {

    /** 非余额假种全码位 (14 减余额种 5/6): 手动配给一律 ATT-1064 */
    private static final List<Integer> NON_BALANCE_TYPES =
            List.of(1, 2, 3, 4, 7, 8, 9, 10, 11, 12, 13, 14);

    @Autowired
    private AttendanceLeaveAutoGrantRunner runner;

    private long deptId;

    @BeforeEach
    void leaderAndDept() {
        deptId = deptLedBy(employee(null));
    }

    private record Who(long emp, String session) {
    }

    private Who applicant(LocalDate hireDate) {
        long emp = employeeHired(fixedGroup(), hireDate);
        moveTo(emp, deptId);
        return new Who(emp, account(emp));
    }

    /** 流水天数合计 (发放-扣减, 按假种×年度桶) */
    private BigDecimal logDays(long empId, int leaveType, int statYear) {
        return jdbc.queryForObject(
                "select coalesce(sum(days), 0) from hros_leave_balance_log "
                        + "where deleted = false and employee_id = ? and leave_type = ? and stat_year = ?",
                BigDecimal.class, empId, leaveType, statYear);
    }

    private int logCount(long empId, int leaveType, int statYear) {
        return jdbc.queryForObject("select count(*) from hros_leave_balance_log "
                + "where deleted = false and employee_id = ? and leave_type = ? and stat_year = ?",
                Integer.class, empId, leaveType, statYear);
    }

    /** 调休分钟流水合计 (days 恒 0, minutes 带符号) */
    private BigDecimal logMinutes(long empId) {
        return jdbc.queryForObject(
                "select coalesce(sum(minutes), 0) from hros_leave_balance_log "
                        + "where deleted = false and employee_id = ? and leave_type = 6",
                BigDecimal.class, empId);
    }

    private String adjust(long empId, int leaveType, int action, String days) {
        return post("/api/attendance/leave-balance/adjust", Map.of("employeeId", String.valueOf(empId),
                "leaveType", leaveType, "statYear", 2026, "action", action, "days", days,
                "remark", "配给全覆盖调整"));
    }

    @Test
    @DisplayName("自动配给: 司龄 10 档 10 天 / 20 档 15 天 (hire 至上年年末整年贴线)")
    void autoGrantHigherTiers() {
        Who mid = applicant(LocalDate.of(2015, 12, 31));
        Who senior = applicant(LocalDate.of(2005, 12, 31));
        runner.grantYear(2026);
        assertThat(logDays(mid.emp(), 5, 2026)).isEqualByComparingTo("10");
        assertThat(logDays(senior.emp(), 5, 2026)).isEqualByComparingTo("15");
    }

    @Test
    @DisplayName("自动配给在职闸: 离职 (status 4) 与待入职 (status -1) 不配, 在册正常配")
    void autoGrantSkipsOffDuty() {
        Who onDuty = applicant(LocalDate.of(2023, 6, 15));
        Who resigned = applicant(LocalDate.of(2023, 6, 15));
        Who pending = applicant(LocalDate.of(2023, 6, 15));
        jdbc.update("update hros_employee set work_status = 4 where id = ?", resigned.emp());
        jdbc.update("update hros_employee set work_status = -1 where id = ?", pending.emp());
        runner.grantYear(2026);
        assertThat(logDays(onDuty.emp(), 5, 2026)).isEqualByComparingTo("5");
        assertThat(logDays(resigned.emp(), 5, 2026)).isEqualByComparingTo("0");
        assertThat(logDays(pending.emp(), 5, 2026)).isEqualByComparingTo("0");
    }

    @Test
    @DisplayName("自动配给方案闸: 年假方案未开启自动配给 → ATT-1088 (恢复现场)")
    void autoGrantSchemaOffRejected() {
        jdbc.update("update hros_leave_schema set auto_grant = false where leave_type = 5");
        try {
            assertThatThrownBy(() -> runner.grantYear(2026))
                    .isInstanceOf(BizException.class)
                    .extracting(e -> ((BizException) e).getErrorCode().code())
                    .isEqualTo("ATT-1088");
        } finally {
            jdbc.update("update hros_leave_schema set auto_grant = true where leave_type = 5");
        }
    }

    @Test
    @DisplayName("自动配给幂等位: 已有手动发放流水 → 自动任务整员跳过 (人工优先)")
    void autoGrantSkipsWhenAnyLogExists() {
        Who who = applicant(LocalDate.of(2023, 6, 15));
        assertOk(adjust(who.emp(), 5, 1, "1"));
        runner.grantYear(2026);
        assertThat(logCount(who.emp(), 5, 2026)).isEqualTo(1);
        assertThat(logDays(who.emp(), 5, 2026)).isEqualByComparingTo("1");
    }

    @Test
    @DisplayName("手动配给年假全谱: 发放/扣减/超余拒 ATT-1071/清零/重复清零拒 ATT-1070")
    void manualAnnualAllActions() {
        Who who = applicant(LocalDate.of(2024, 5, 1));
        assertOk(adjust(who.emp(), 5, 1, "3"));
        assertThat(logDays(who.emp(), 5, 2026)).isEqualByComparingTo("3");
        assertOk(adjust(who.emp(), 5, 2, "1"));
        assertThat(logDays(who.emp(), 5, 2026)).isEqualByComparingTo("2");
        assertThat(code(adjust(who.emp(), 5, 2, "5"))).isEqualTo("ATT-1071");
        assertThat(logDays(who.emp(), 5, 2026)).isEqualByComparingTo("2");
        assertOk(adjust(who.emp(), 5, 4, "0"));
        assertThat(logDays(who.emp(), 5, 2026)).isEqualByComparingTo("0");
        assertThat(code(adjust(who.emp(), 5, 4, "0"))).isEqualTo("ATT-1070");
    }

    @Test
    @DisplayName("手动配给调休分钟账: 发放 1 天折 450min / 设值 0.5 天折差 / 清零归零")
    void manualCompMinutes() {
        Who who = applicant(LocalDate.of(2024, 5, 1));
        assertOk(adjust(who.emp(), 6, 1, "1"));
        assertThat(logMinutes(who.emp())).isEqualByComparingTo("450");
        assertOk(adjust(who.emp(), 6, 3, "0.5"));
        assertThat(logMinutes(who.emp())).isEqualByComparingTo("225");
        assertOk(adjust(who.emp(), 6, 4, "0"));
        assertThat(logMinutes(who.emp())).isEqualByComparingTo("0");
    }

    @Test
    @DisplayName("手动配给假种闸: 非余额假种 12 码位一律拒 ATT-1064 (不发不扣不设不清)")
    void manualRejectsNonBalanceTypes() {
        Who who = applicant(LocalDate.of(2024, 5, 1));
        for (int leaveType : NON_BALANCE_TYPES) {
            assertThat(code(adjust(who.emp(), leaveType, 1, "1")))
                    .as("假种 %s 应拒非余额配给", leaveType).isEqualTo("ATT-1064");
        }
        assertThat(logCount(who.emp(), 1, 2026)).isEqualTo(0);
    }

    @Test
    @DisplayName("手动配给附件留痕: attachments 随流水落 hros_leave_balance_log (V209)")
    void manualAdjustAttachmentsLogged() {
        Who who = applicant(LocalDate.of(2024, 5, 1));
        assertOk(post("/api/attendance/leave-balance/adjust", Map.of(
                "employeeId", String.valueOf(who.emp()), "leaveType", 5, "statYear", 2026,
                "action", 1, "days", 2, "remark", "带佐证的配给",
                "attachments", List.of(Map.of("id", "f1", "name", "社保权益单.pdf", "path", "/up/f1.pdf")))));
        String logged = jdbc.queryForObject("select attachments::text from hros_leave_balance_log "
                + "where deleted = false and employee_id = ? and leave_type = 5 and change_type = 1",
                String.class, who.emp());
        assertThat(logged).contains("社保权益单.pdf");
    }
}
