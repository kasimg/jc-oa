package com.jc.oa;

import com.jc.oa.common.base.OaTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 员工生命周期集成测试: 在职可删 → 回收站快照 → 按员工 id 还原 → 再删后 30 天到期物理清
 * (员工行与人事域子表一并清), 对齐原站回收站 + 沙箱日巡保留期口径。
 */
class PersonnelLifecycleFlowTest extends PersonnelFlowTestSupport {

    @Test
    void deleteRestoreThenPurgeAfterRetention() {
        long id = onboard("FLOW-RECYCLE", "流程回收", 1, OaTime.today().minusDays(5));

        assertThat(code(post("/api/personnel/employee/delete",
                Map.of("id", String.valueOf(id))))).isEqualTo("OK");
        assertThat(deletedOf(id)).isTrue();
        assertThat(rows(get("/api/personnel/recycle"))).anySatisfy(row -> {
            assertThat(String.valueOf(row.get("employeeId"))).isEqualTo(String.valueOf(id));
            assertThat(String.valueOf(row.get("empName"))).isEqualTo("流程回收");
        });

        String restored = post("/api/personnel/recycle/restore",
                Map.of("ids", List.of(String.valueOf(id), "99999999")));
        assertThat(code(restored)).isEqualTo("OK");
        assertThat(number(restored, "successCount")).isEqualTo(1);
        assertThat(number(restored, "errorCount")).isEqualTo(1);
        assertThat(deletedOf(id)).isFalse();
        assertThat(rows(get("/api/personnel/recycle"))).noneMatch(row ->
                String.valueOf(row.get("employeeId")).equals(String.valueOf(id)));

        assertThat(code(post("/api/personnel/employee/delete",
                Map.of("id", String.valueOf(id))))).isEqualTo("OK");
        jdbc.update("update hros_emp_recycle set delete_dt = now() - interval '31 days' "
                + "where employee_id = ?", id);
        assertThat(lifecycle.purgeExpired()).isGreaterThanOrEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from hros_employee where id = ?",
                Integer.class, id)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from hros_emp_history where employee_id = ?",
                Integer.class, id)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from hros_emp_career where employee_id = ?",
                Integer.class, id)).isZero();
        assertThat(rows(get("/api/personnel/recycle"))).noneMatch(row ->
                String.valueOf(row.get("employeeId")).equals(String.valueOf(id)));
    }

    @Test
    void deleteUnknownEmployeeReportsNotFound() {
        assertThat(code(post("/api/personnel/employee/delete",
                Map.of("id", "99999999")))).isEqualTo("PER-1001");
        String restore = post("/api/personnel/recycle/restore",
                Map.of("ids", List.of("99999999")));
        assertThat(code(restore)).isEqualTo("OK");
        assertThat(number(restore, "successCount")).isZero();
        assertThat(number(restore, "errorCount")).isEqualTo(1);
    }
}
