package com.jc.oa;

import com.jc.oa.hros.attendance.mapper.AttendanceLeaveBalanceLogMapper;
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
 * 非年假方案到期日规则 (V349) 集成验收:
 * ① 同员工同假种同年度不同到期日叠加拒 (ATT-1126), 同到期日叠加放行; 不同年度桶互不冲突;
 * ② 新增/编辑结束日期早于今天拒 (ATT-1128); 已到期方案锁定结束日期 (ATT-1127), 其他字段仍可改。
 */
class AttendanceLeaveExpiryRuleFlowTest extends AttendanceTestSupport {

    private static final String PREFIX = "ATT-EXPIRY-RULE-";

    @Autowired
    private AttendanceLeaveBalanceLogMapper balanceLogMapper;

    private final List<Long> employees = new ArrayList<>();
    private boolean ownBalanceOriginal;

    @BeforeEach
    void enableMarriageBalanceAndPinToday() {
        ownBalanceOriginal = Boolean.TRUE.equals(jdbc.queryForObject(
                "select has_balance from hros_leave_type where code = 3 and deleted = false", Boolean.class));
        jdbc.update("update hros_leave_type set has_balance = true where code = 3 and deleted = false");
        pin("2026-06-30 10:00:00");
    }

    @AfterEach
    void cleanupRuleFixtures() {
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
    @DisplayName("同员工同假种同年度: 不同到期日叠加拒 ATT-1126; 同到期日放行; 跨年度不冲突")
    void sameYearRequiresSameEndDate() {
        long e = emp("冲突员工");
        assertOk(save(null, 3, PREFIX + "甲", "2026-06-01", "2026-06-30",
                "[{\"year\":2026,\"days\":1}]", List.of(e)));
        String conflict = save(null, 3, PREFIX + "乙", "2026-06-01", "2026-07-05",
                "[{\"year\":2026,\"days\":1}]", List.of(e));
        assertThat(code(conflict)).isEqualTo("ATT-1126");
        assertThat(conflict).contains("2026-06-30").contains(PREFIX + "甲");
        assertOk(save(null, 3, PREFIX + "同到期日", "2026-06-01", "2026-06-30",
                "[{\"year\":2026,\"days\":1}]", List.of(e)));
        assertOk(save(null, 3, PREFIX + "下年度", "2027-01-01", "2027-01-05",
                "[{\"year\":2027,\"days\":1}]", List.of(e)));
    }

    @Test
    @DisplayName("结束日期不能早于今天 ATT-1128; 已到期方案可改名称但改结束日期拒 ATT-1127")
    void endDatePastAndExpiredLock() {
        long e = emp("到期锁定");
        assertThat(code(save(null, 3, PREFIX + "过去", "2026-06-01", "2026-06-29",
                "[{\"year\":2026,\"days\":1}]", List.of(e)))).isEqualTo("ATT-1128");
        assertOk(save(null, 3, PREFIX + "到期方案", "2026-06-01", "2026-06-30",
                "[{\"year\":2026,\"days\":1}]", List.of(e)));
        String id = cell(schemeByName(PREFIX + "到期方案"), "id");
        pin("2026-07-01 00:10:00");
        assertOk(save(id, 3, PREFIX + "到期方案改名", "2026-06-01", "2026-06-30",
                "[{\"year\":2026,\"days\":1}]", List.of(e)));
        assertThat(code(save(id, 3, PREFIX + "到期方案续期", "2026-06-01", "2026-07-15",
                "[{\"year\":2026,\"days\":1}]", List.of(e)))).isEqualTo("ATT-1127");

        long e2 = emp("续期员工");
        assertOk(save(null, 3, PREFIX + "未到期", "2026-07-01", "2026-07-15",
                "[{\"year\":2026,\"days\":1}]", List.of(e2)));
        String id2 = cell(schemeByName(PREFIX + "未到期"), "id");
        assertThat(code(save(id2, 3, PREFIX + "改到过去", "2026-06-01", "2026-06-30",
                "[{\"year\":2026,\"days\":1}]", List.of(e2)))).isEqualTo("ATT-1128");
    }

    // ---------- 夹具 ----------

    private long emp(String name) {
        long id = employeeNamed(null, name);
        employees.add(id);
        return id;
    }

    private String save(String id, int leaveType, String name, String startDate, String endDate,
            String yearDays, List<Long> employeeIds) {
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
        body.put("enabled", true);
        return post("/api/attendance/leave-schema/save", body);
    }

    private Map<String, Object> schemeByName(String name) {
        return rows(get("/api/attendance/leave-schemas")).stream()
                .filter(row -> name.equals(row.get("name"))).findFirst().orElse(null);
    }

    private static String cell(Map<String, Object> row, String key) {
        Object v = row.get(key);
        return v == null ? "" : String.valueOf(v);
    }
}