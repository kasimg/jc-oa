package com.jc.oa;

import com.jc.oa.hros.attendance.mapper.AttendanceLeaveBalanceLogMapper;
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
 * 非年假假期方案员工分配 (V348) 集成验收:
 * ① 新增: 同假种可多条, 多员工 × 跨年年度天数 → 写入各员工各年度余额发放流水;
 * ② 编辑: 差额补发/冲回、换员工同步; 删除: 冲回未使用余额且不产生负余额;
 * ③ 校验: 模式/日期/年度天数/员工/计余额闸, 已选离职员工保留可保存;
 * ④ 调休假分钟账发放/冲回.
 */
class AttendanceLeaveSchemaEmployeeFlowTest extends AttendanceTestSupport {

    private static final String PREFIX = "ATT-SCHEMA-EMP-";
    private static final String YEAR_JSON = "[{\"year\":2026,\"days\":5},{\"year\":2027,\"days\":2.5}]";

    @Autowired
    private AttendanceLeaveBalanceLogMapper balanceLogMapper;

    private final List<Long> employees = new ArrayList<>();
    private boolean ownBalanceOriginal;

    @BeforeEach
    void enableMarriageBalance() {
        ownBalanceOriginal = Boolean.TRUE.equals(jdbc.queryForObject(
                "select has_balance from hros_leave_type where code = 3 and deleted = false", Boolean.class));
        jdbc.update("update hros_leave_type set has_balance = true where code = 3 and deleted = false");
        pin("2026-06-30 10:00:00");
    }

    @AfterEach
    void cleanupAssignFixtures() {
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
    @DisplayName("新增非年假方案: 多员工跨年按年度发放, 列表回显员工/起止日期/分年天数/合计")
    void createMultiEmployeeCrossYear() {
        long e1 = emp("方案甲");
        long e2 = emp("方案乙");
        String name = PREFIX + "跨年";
        assertOk(save(null, 3, name, 3, List.of(e1, e2), "2026-12-20", "2027-01-09", YEAR_JSON));
        Map<String, Object> row = schemeByName(name);
        assertThat(row).as("方案列表可见").isNotNull();
        assertThat(cell(row, "expiryMode")).isEqualTo("3");
        assertThat(cell(row, "expiryModeText")).isEqualTo("起止日期");
        assertThat(cell(row, "autoGrant")).isEqualTo("false");
        assertThat(list(row, "employeeIds")).hasSize(2);
        assertThat(list(row, "employeeNames")).containsExactly("方案甲", "方案乙");
        assertThat(cell(row, "startDate")).isEqualTo("2026-12-20");
        assertThat(cell(row, "endDate")).isEqualTo("2027-01-09");
        assertThat(dec(row, "daysTotal")).isEqualByComparingTo("7.5");
        assertThat(list(row, "yearDays")).hasSize(2);
        assertThat(logDays(e1, 3, 2026)).isEqualByComparingTo("5");
        assertThat(logDays(e1, 3, 2027)).isEqualByComparingTo("2.5");
        assertThat(logDays(e2, 3, 2026)).isEqualByComparingTo("5");
        assertThat(logDays(e2, 3, 2027)).isEqualByComparingTo("2.5");
        assertThat(grantLogCount(e1, 3)).isEqualTo(2);
    }

    @Test
    @DisplayName("编辑同步: 差额补发/冲回、换员工; 删除冲回未使用余额且不产生负余额")
    void editAndDeleteSync() {
        long e1 = emp("编辑甲");
        long e2 = emp("编辑乙");
        long e3 = emp("编辑丙");
        String name = PREFIX + "编辑";
        assertOk(save(null, 3, name, 3, List.of(e1, e2), "2026-12-20", "2027-01-09", YEAR_JSON));
        String id = cell(schemeByName(name), "id");
        String editCert = "[{\"year\":2026,\"days\":3},{\"year\":2027,\"days\":4}]";
        assertOk(save(id, 3, name, 3, List.of(e1, e3), "2026-12-20", "2027-01-09", editCert));
        assertThat(logDays(e1, 3, 2026)).isEqualByComparingTo("3");
        assertThat(logDays(e1, 3, 2027)).isEqualByComparingTo("4");
        assertThat(logDays(e2, 3, 2026)).isEqualByComparingTo("0");
        assertThat(logDays(e2, 3, 2027)).isEqualByComparingTo("0");
        assertThat(logDays(e3, 3, 2026)).isEqualByComparingTo("3");
        assertThat(logDays(e3, 3, 2027)).isEqualByComparingTo("4");
        assertThat(adjustTypeSum(e1, 3, 2026)).isEqualByComparingTo("-2");
        assertThat(adjustTypeSum(e2, 3, 2026)).isEqualByComparingTo("-5");
        assertOk(adjustDeduct(e1, 3, 2026, 2));
        assertThat(logDays(e1, 3, 2026)).isEqualByComparingTo("1");
        int e2LogsBefore = logCount(e2, 3);
        assertOk(post("/api/attendance/leave-schema/delete", Map.of("id", id)));
        assertThat(schemeByName(name)).isNull();
        assertThat(logDays(e1, 3, 2026)).isEqualByComparingTo("0");
        assertThat(logDays(e1, 3, 2027)).isEqualByComparingTo("0");
        assertThat(logDays(e3, 3, 2026)).isEqualByComparingTo("0");
        assertThat(logCount(e2, 3)).isEqualTo(e2LogsBefore);
    }

    @Test
    @DisplayName("校验: 计余额/模式/日期/年度天数/员工闸; 编辑保留已选离职员工")
    void validationsAndResignedRetained() {
        long e1 = emp("校验甲");
        long e2 = emp("校验乙");
        assertThat(code(post("/api/attendance/leave-schema/save", saveBody(null, 4,
                PREFIX + "未计余额", 3, List.of(e1), "2026-01-01", "2026-06-30", YEAR_JSON))))
                .isEqualTo("ATT-1125");
        assertThat(code(save(null, 3, PREFIX + "错模式", 1, List.of(e1), "2026-01-01",
                "2026-06-30", "[{\"year\":2026,\"days\":5}]"))).isEqualTo("ATT-1122");
        assertThat(code(save(null, 3, PREFIX + "缺日期", 3, List.of(e1), null, null, YEAR_JSON)))
                .isEqualTo("ATT-1121");
        assertThat(code(save(null, 3, PREFIX + "倒日期", 3, List.of(e1), "2026-06-30",
                "2026-01-01", YEAR_JSON))).isEqualTo("ATT-1031");
        assertThat(code(save(null, 3, PREFIX + "零天数", 3, List.of(e1), "2026-01-01",
                "2026-12-31", "[{\"year\":2026,\"days\":0}]"))).isEqualTo("ATT-1123");
        assertThat(code(save(null, 3, PREFIX + "半步进", 3, List.of(e1), "2026-01-01",
                "2026-12-31", "[{\"year\":2026,\"days\":1.25}]"))).isEqualTo("ATT-1123");
        assertThat(code(save(null, 3, PREFIX + "无员工", 3, List.of(), "2026-01-01",
                "2026-12-31", "[{\"year\":2026,\"days\":1}]"))).isEqualTo("ATT-1124");

        String name = PREFIX + "离职保留";
        assertOk(save(null, 3, name, 3, List.of(e1), "2026-01-01", "2026-12-31",
                "[{\"year\":2026,\"days\":1}]"));
        String id = cell(schemeByName(name), "id");
        jdbc.update("update hros_employee set work_status = 4 where id = ?", e1);
        assertThat(code(save(null, 3, PREFIX + "新增离职", 3, List.of(e1), "2026-01-01",
                "2026-12-31", "[{\"year\":2026,\"days\":1}]"))).isEqualTo("ATT-1124");
        assertOk(save(id, 3, name, 3, List.of(e1, e2), "2026-01-01", "2026-12-31",
                "[{\"year\":2026,\"days\":2}]"));
        assertThat(logDays(e1, 3, 2026)).isEqualByComparingTo("2");
        assertThat(logDays(e2, 3, 2026)).isEqualByComparingTo("2");
    }

    @Test
    @DisplayName("同假种多条叠加 + 调休假分钟账发放/冲回")
    void stackedAndCompensatory() {
        long e1 = emp("叠加甲");
        assertOk(save(null, 3, PREFIX + "叠加一", 3, List.of(e1), "2026-01-01", "2026-12-31",
                "[{\"year\":2026,\"days\":1}]"));
        assertOk(save(null, 3, PREFIX + "叠加二", 3, List.of(e1), "2026-01-01", "2026-12-31",
                "[{\"year\":2026,\"days\":2}]"));
        assertThat(logDays(e1, 3, 2026)).isEqualByComparingTo("3");

        long comp = emp("调休甲");
        bind(fixedGroup(), comp);
        String name = PREFIX + "调休";
        assertOk(save(null, 6, name, 3, List.of(comp), "2026-06-01", "2026-06-30",
                "[{\"year\":2026,\"days\":1}]"));
        assertThat(logMinutes(comp)).isEqualTo(450);
        assertOk(post("/api/attendance/leave-schema/delete",
                Map.of("id", cell(schemeByName(name), "id"))));
        assertThat(logMinutes(comp)).isZero();
    }

    // ---------- 夹具 ----------

    private long emp(String name) {
        long id = employeeNamed(null, name);
        employees.add(id);
        return id;
    }

    private String save(String id, int leaveType, String name, int expiryMode, List<Long> employeeIds,
            String startDate, String endDate, String yearDays) {
        return post("/api/attendance/leave-schema/save",
                saveBody(id, leaveType, name, expiryMode, employeeIds, startDate, endDate, yearDays));
    }

    private Map<String, Object> saveBody(String id, int leaveType, String name, int expiryMode,
            List<Long> employeeIds, String startDate, String endDate, String yearDays) {
        Map<String, Object> body = new LinkedHashMap<>();
        if (id != null) {
            body.put("id", id);
        }
        body.put("leaveType", leaveType);
        body.put("name", name);
        body.put("expiryMode", expiryMode);
        body.put("autoGrant", false);
        body.put("seniorityTiers", "[]");
        body.put("employeeIds", employeeIds.stream().map(String::valueOf).toList());
        body.put("startDate", startDate);
        body.put("endDate", endDate);
        body.put("yearDays", yearDays);
        body.put("priority", 100);
        body.put("enabled", true);
        return body;
    }

    private Map<String, Object> schemeByName(String name) {
        return rows(get("/api/attendance/leave-schemas")).stream()
                .filter(row -> name.equals(row.get("name"))).findFirst().orElse(null);
    }

    private String adjustDeduct(long empId, int leaveType, int statYear, int days) {
        return post("/api/attendance/leave-balance/adjust", Map.of("employeeId", String.valueOf(empId),
                "leaveType", leaveType, "statYear", statYear, "action", 2, "days", days,
                "remark", "方案测试扣减"));
    }

    private BigDecimal logDays(long empId, int leaveType, int statYear) {
        return jdbc.queryForObject("select coalesce(sum(days), 0) from hros_leave_balance_log "
                + "where deleted = false and employee_id = ? and leave_type = ? and stat_year = ?",
                BigDecimal.class, empId, leaveType, statYear);
    }

    private BigDecimal adjustTypeSum(long empId, int leaveType, int statYear) {
        return jdbc.queryForObject("select coalesce(sum(days), 0) from hros_leave_balance_log "
                + "where deleted = false and employee_id = ? and leave_type = ? and stat_year = ? "
                + "and change_type = 3", BigDecimal.class, empId, leaveType, statYear);
    }

    private int grantLogCount(long empId, int leaveType) {
        return jdbc.queryForObject("select count(*) from hros_leave_balance_log "
                + "where deleted = false and employee_id = ? and leave_type = ? and change_type = 1",
                Integer.class, empId, leaveType);
    }

    private int logCount(long empId, int leaveType) {
        return jdbc.queryForObject("select count(*) from hros_leave_balance_log "
                + "where deleted = false and employee_id = ? and leave_type = ?",
                Integer.class, empId, leaveType);
    }

    private int logMinutes(long empId) {
        return jdbc.queryForObject("select coalesce(sum(minutes), 0) from hros_leave_balance_log "
                + "where deleted = false and employee_id = ? and leave_type = 6",
                Integer.class, empId);
    }

    private static String cell(Map<String, Object> row, String key) {
        Object v = row.get(key);
        return v == null ? "" : String.valueOf(v);
    }

    private static BigDecimal dec(Map<String, Object> row, String key) {
        Object v = row.get(key);
        return v == null ? BigDecimal.ZERO : new BigDecimal(String.valueOf(v));
    }

    @SuppressWarnings("unchecked")
    private static List<Object> list(Map<String, Object> row, String key) {
        return (List<Object>) row.get(key);
    }
}