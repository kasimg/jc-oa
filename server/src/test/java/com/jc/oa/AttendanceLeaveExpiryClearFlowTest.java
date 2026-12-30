package com.jc.oa;

import com.jc.oa.common.job.JobHandler;
import com.jc.oa.hros.attendance.mapper.AttendanceLeaveBalanceLogMapper;
import com.jc.oa.hros.attendance.service.AttendanceLeaveExpiryClearRunner;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 额度种假期到期自动清零 (V349) 集成验收:
 * ① 年假不论有效期模式统一按自然年清零: 次年 1/1 清上年剩余, 当年桶不动, 不清历史已用, 幂等;
 * ② 非年假方案按 endDate: 结束日当天有效, 次日清零; 停用方案照常清零; 备注含假种/年度/到期日;
 * ③ 调休方案走分钟账 change_type=9; 无方案的手动调休账不自动清零。
 */
class AttendanceLeaveExpiryClearFlowTest extends AttendanceTestSupport {

    private static final String PREFIX = "ATT-EXPIRY-";

    @Autowired
    private AttendanceLeaveExpiryClearRunner runner;
    @Autowired
    private AttendanceLeaveBalanceLogMapper balanceLogMapper;

    private final List<Long> employees = new ArrayList<>();
    private boolean ownBalanceOriginal;

    @BeforeEach
    void enableMarriageBalance() {
        ownBalanceOriginal = Boolean.TRUE.equals(jdbc.queryForObject(
                "select has_balance from hros_leave_type where code = 3 and deleted = false", Boolean.class));
        jdbc.update("update hros_leave_type set has_balance = true where code = 3 and deleted = false");
    }

    @AfterEach
    void cleanupExpiryFixtures() {
        for (Long id : employees) {
            jdbc.update("delete from hros_leave_balance where employee_id = ?", id);
            for (Long logId : jdbc.queryForList(
                    "select id from hros_leave_balance_log where employee_id = ? and deleted = false",
                    Long.class, id)) {
                balanceLogMapper.deleteById(logId);
            }
        }
        employees.clear();
        jdbc.update("delete from hros_leave_schema where name like ?", PREFIX + "%");
        jdbc.update("update hros_leave_type set has_balance = ? where code = 3 and deleted = false",
                ownBalanceOriginal);
    }

    @Test
    @DisplayName("年假自然年清零: 入职日顺延也同样次年 1/1 清上年桶; 当年不动; 已用保留; 幂等")
    void annualClearsPreviousYearRegardlessOfMode() {
        long e = emp("年假到期");
        assertOk(adjust(e, 5, 2025, 1, "5"));
        assertOk(adjust(e, 5, 2025, 2, "2"));
        assertOk(adjust(e, 5, 2026, 1, "5"));
        jdbc.update("update hros_leave_schema set expiry_mode = 2 where leave_type = 5 and deleted = false");
        try {
            pin("2026-01-01 00:10:00");
            runner.execute(new JobHandler.NoParams());
        } finally {
            jdbc.update("update hros_leave_schema set expiry_mode = 1 where leave_type = 5 and deleted = false");
        }
        assertThat(logDays(e, 5, 2025)).isEqualByComparingTo("0");
        assertThat(logDays(e, 5, 2026)).isEqualByComparingTo("5");
        Map<String, Object> clearLog = clearLogOf(e, 5, 2025);
        assertThat(dec(clearLog, "days")).isEqualByComparingTo("-3");
        assertThat(strOf(clearLog, "remark")).isEqualTo("到期自动清零：年假 2025 年度（到期日 2025-12-31）");
        assertThat(usedDays(e, 5, 2025)).isEqualByComparingTo("2");
        int countBefore = clearLogCount(e, 5, 2025);
        pin("2026-01-01 00:20:00");
        runner.execute(new JobHandler.NoParams());
        assertThat(clearLogCount(e, 5, 2025)).isEqualTo(countBefore);
    }

    @Test
    @DisplayName("非年假方案到期: 结束日当天有效次日清; 停用方案照常清; 备注含假种/年度/到期日")
    void nonAnnualSchemeExpiresAfterEndDateEvenIfDisabled() {
        long e = emp("婚假到期");
        pin("2026-06-30 10:00:00");
        assertOk(saveScheme(null, 3, PREFIX + "婚假到期", "2026-06-01", "2026-06-30",
                "[{\"year\":2026,\"days\":5}]", List.of(e), true));
        String id = cell(schemeByName(PREFIX + "婚假到期"), "id");
        assertOk(saveScheme(id, 3, PREFIX + "婚假到期", "2026-06-01", "2026-06-30",
                "[{\"year\":2026,\"days\":5}]", List.of(e), false));
        assertThat(logDays(e, 3, 2026)).isEqualByComparingTo("5");
        pin("2026-06-30 23:59:00");
        runner.execute(new JobHandler.NoParams());
        assertThat(logDays(e, 3, 2026)).isEqualByComparingTo("5");
        pin("2026-07-01 00:10:00");
        runner.execute(new JobHandler.NoParams());
        assertThat(logDays(e, 3, 2026)).isEqualByComparingTo("0");
        Map<String, Object> clearLog = clearLogOf(e, 3, 2026);
        assertThat(dec(clearLog, "days")).isEqualByComparingTo("-5");
        assertThat(strOf(clearLog, "remark")).isEqualTo("到期自动清零：婚假 2026 年度（到期日 2026-06-30）");
        int countBefore = clearLogCount(e, 3, 2026);
        runner.execute(new JobHandler.NoParams());
        assertThat(clearLogCount(e, 3, 2026)).isEqualTo(countBefore);
    }

    @Test
    @DisplayName("调休方案到期走分钟账清零; 无方案的手动调休账不自动清零")
    void compensatorySchemeExpiresByMinutesAndManualBalanceUntouched() {
        long comp = emp("调休到期");
        bind(fixedGroup(), comp);
        pin("2026-06-30 10:00:00");
        assertOk(saveScheme(null, 6, PREFIX + "调休到期", "2026-06-01", "2026-06-30",
                "[{\"year\":2026,\"days\":1}]", List.of(comp), true));
        assertThat(logMinutes(comp)).isEqualTo(450);
        pin("2026-07-01 00:10:00");
        runner.execute(new JobHandler.NoParams());
        assertThat(logMinutes(comp)).isZero();
        Map<String, Object> clearLog = clearLogOf(comp, 6, 2026);
        assertThat(num(clearLog, "minutes")).isEqualTo(-450);
        assertThat(strOf(clearLog, "remark")).contains("调休").contains("2026")
                .contains("2026-06-30");

        long manual = emp("手动调休");
        assertOk(adjust(manual, 6, 2025, 1, "1"));
        assertThat(logMinutesOf(manual, 2025)).isGreaterThan(0);
        pin("2027-01-01 00:10:00");
        runner.execute(new JobHandler.NoParams());
        assertThat(logMinutesOf(manual, 2025)).isGreaterThan(0);
    }

    // ---------- 夹具与读辅助 ----------

    private long emp(String name) {
        long id = employeeNamed(fixedGroup(), name);
        employees.add(id);
        return id;
    }

    private String adjust(long empId, int leaveType, int statYear, int action, String days) {
        return post("/api/attendance/leave-balance/adjust", Map.of("employeeId", String.valueOf(empId),
                "leaveType", leaveType, "statYear", statYear, "action", action, "days", days,
                "remark", "到期清零测试调整"));
    }

    private String saveScheme(String id, int leaveType, String name, String startDate, String endDate,
            String yearDays, List<Long> employeeIds, boolean enabled) {
        Map<String, Object> body = new LinkedHashMap<>();
        if (id != null) {
            body.put("id", id);
        }
        body.put("leaveType", leaveType);
        body.put("name", name);
        body.put("expiryMode", 3);
        body.put("autoGrant", false);
        body.put("seniorityTiers", "[]");
        body.put("employeeIds", employeeIds.stream().map(String::valueOf).toList());
        body.put("startDate", startDate);
        body.put("endDate", endDate);
        body.put("yearDays", yearDays);
        body.put("priority", 100);
        body.put("enabled", enabled);
        return post("/api/attendance/leave-schema/save", body);
    }

    private Map<String, Object> schemeByName(String name) {
        return rows(get("/api/attendance/leave-schemas")).stream()
                .filter(row -> name.equals(row.get("name"))).findFirst().orElse(null);
    }

    private BigDecimal logDays(long empId, int leaveType, int statYear) {
        return jdbc.queryForObject("select coalesce(sum(days), 0) from hros_leave_balance_log "
                + "where deleted = false and employee_id = ? and leave_type = ? and stat_year = ?",
                BigDecimal.class, empId, leaveType, statYear);
    }

    private BigDecimal usedDays(long empId, int leaveType, int statYear) {
        return jdbc.queryForObject("select coalesce(sum(abs(days)), 0) from hros_leave_balance_log "
                + "where deleted = false and employee_id = ? and leave_type = ? and stat_year = ? "
                + "and change_type = 2", BigDecimal.class, empId, leaveType, statYear);
    }

    private Map<String, Object> clearLogOf(long empId, int leaveType, int statYear) {
        return jdbc.queryForMap("select days, minutes, remark from hros_leave_balance_log "
                + "where deleted = false and employee_id = ? and leave_type = ? and stat_year = ? "
                + "and change_type = 9 order by id desc limit 1", empId, leaveType, statYear);
    }

    private int clearLogCount(long empId, int leaveType, int statYear) {
        return jdbc.queryForObject("select count(*) from hros_leave_balance_log "
                + "where deleted = false and employee_id = ? and leave_type = ? and stat_year = ? "
                + "and change_type = 9", Integer.class, empId, leaveType, statYear);
    }

    private int logMinutes(long empId) {
        return logMinutesOf(empId, 2026);
    }

    private int logMinutesOf(long empId, int statYear) {
        return jdbc.queryForObject("select coalesce(sum(minutes), 0) from hros_leave_balance_log "
                + "where deleted = false and employee_id = ? and leave_type = 6 and stat_year = ?",
                Integer.class, empId, statYear);
    }

    private static String strOf(Map<String, Object> row, String key) {
        Object v = row.get(key);
        return v == null ? "" : String.valueOf(v);
    }

    private static BigDecimal dec(Map<String, Object> row, String key) {
        Object v = row.get(key);
        return v == null ? BigDecimal.ZERO : new BigDecimal(String.valueOf(v));
    }

    private static String cell(Map<String, Object> row, String key) {
        Object v = row.get(key);
        return v == null ? "" : String.valueOf(v);
    }
}