package com.jc.oa;

import com.jc.oa.hros.attendance.service.AttendanceLeaveAutoGrantRunner;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 年假年资档接入新工龄 (2026-12-23 追加拍板):
 * ① 年资档年数 = 工龄 (手改优先 → 工作经历最早 → first_work_date → 空回退司龄), 基准日 (N-1)-12-31,
 *    累计天数 ÷ 360 取整; 至少验证 4 条来源分叉。
 * ② 手改文本取「年」数 (3年6个月→3, 6个月→0); ③ 基准日后才开始的工作经历不算今年资历。
 * 首配特例/病假超档/幂等沿用旧口径由既有 QuotaSupply 两测兜。
 */
class AttendanceLeaveAgeLinkFlowTest extends AttendanceTestSupport {

    @Autowired
    private AttendanceLeaveAutoGrantRunner runner;

    @BeforeEach
    void pinToday() {
        pin("2026-12-23 12:00:00");
    }

    @Test
    @DisplayName("年资档用新工龄: 回退司龄 / 工作经历 / 手改(含无年归零) / 基准日后忽略")
    void annualTierUsesServiceAgeWithManualOverride() {
        long fallback = employeeHired(null, LocalDate.of(2024, 12, 1));
        long workExp = employeeHired(null, LocalDate.of(2024, 12, 1));
        addWorkExp(workExp, "2015-12-31");
        long manual20 = employeeHired(null, LocalDate.of(2024, 12, 1));
        addWorkExp(manual20, "2015-12-31");
        setManualServiceAge(manual20, "20年");
        long manual3y6m = employeeHired(null, LocalDate.of(2024, 12, 1));
        setManualServiceAge(manual3y6m, "3年6个月");
        long manual6m = employeeHired(null, LocalDate.of(2024, 12, 1));
        setManualServiceAge(manual6m, "6个月");
        long afterRef = employeeHired(null, LocalDate.of(2024, 12, 1));
        addWorkExp(afterRef, "2026-01-01");
        long firstWork = employeeHired(null, LocalDate.of(2024, 12, 1));
        jdbc.update("update hros_employee set first_work_date = date '2005-12-31' where id = ?",
                firstWork);

        runner.grantYear(2026);

        // 无工龄来源 → 回退司龄 (hire 2024-12-01 到 2025-12-31 = 395 天 ÷360 = 1 年 → 5 天)
        assertThat(annualLogDays(fallback)).isEqualByComparingTo("5");
        // 工作经历最早 2015-12-31 → 3653 天 ÷360 = 10 年 → 10 天
        assertThat(annualLogDays(workExp)).isEqualByComparingTo("10");
        // 手改 20年 优先于工作经历 (即使有 2015 经历) → 15 天
        assertThat(annualLogDays(manual20)).isEqualByComparingTo("15");
        // 手改 3年6个月 → 3 年 → 5 天
        assertThat(annualLogDays(manual3y6m)).isEqualByComparingTo("5");
        // 手改 6个月 → 无「年」→ 0 年 → 无档不配
        assertThat(annualLogDays(manual6m)).isEqualByComparingTo("0");
        // 工作经历 2026-01-01 晚于基准日 2025-12-31 → 0 年, 不回退司龄
        assertThat(annualLogDays(afterRef)).isEqualByComparingTo("0");
        // 无工作经历 → first_work_date 2005-12-31 → 7305 天 ÷360 = 20 年 → 15 天
        assertThat(annualLogDays(firstWork)).isEqualByComparingTo("15");
    }

    private void addWorkExp(long employeeId, String startDate) {
        assertOk(post("/api/personnel/employee/work-exp/save", Map.of(
                "employeeId", String.valueOf(employeeId),
                "companyName", "前公司", "startDate", startDate)));
    }

    private void setManualServiceAge(long employeeId, String value) {
        assertOk(post("/api/personnel/employee/save", Map.of(
                "id", String.valueOf(employeeId), "empName", "考勤测试员", "sex", 1,
                "serviceAge", value)));
    }

    private BigDecimal annualLogDays(long employeeId) {
        return jdbc.queryForObject("""
                select coalesce(sum(days), 0) from hros_leave_balance_log
                 where deleted = false and employee_id = ? and leave_type = 5 and stat_year = 2026
                """, BigDecimal.class, employeeId);
    }
}