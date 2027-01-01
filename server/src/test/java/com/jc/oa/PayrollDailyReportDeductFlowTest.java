package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 日报扣款算薪闸集成测试 (V287 D24/D25/D27): 类型 16 取已确认日报结算;
 * 结算未确认整批拒 SAL-1128; 锁定前核对 SAL-1129/1130; 早于起算月不拦。
 * 夹具 = PayrollEngineTestSupport (真 HTTP + 真 PG; 结算表直插, 与 report 域 API 解耦)。
 */
class PayrollDailyReportDeductFlowTest extends PayrollEngineTestSupport {

    private static final String ITEM = "日报扣款";
    private long item16;
    private long groupId;
    private long employeeId;

    @BeforeEach
    void settleFixtures() {
        cleanTables("report_settle_adjust_log", "report_settle_row", "report_settle_month");
        jdbc.update("update sys_config set config_value = '2026-01' "
                + "where config_key = 'report.settle_start_month'");
        List<Long> existing = jdbc.queryForList(
                "select id from hros_sal_item where name = ? and zone = 0 and deleted = false", Long.class, ITEM);
        if (!existing.isEmpty()) {
            item16 = existing.get(0);
        } else {
            String created = saveItem(null, ITEM, 2, Map.of("valueKind", 16));
            assertThat(code(created)).as(created).isEqualTo("OK");
            item16 = Long.parseLong(dataValue(created, "id"));
        }
        groupId = group(template(List.of(baseId, item16)));
        employeeId = onboard(uniq(), "日报扣款测试员" + SEQ.incrementAndGet(), 0,
                LocalDate.of(2026, 1, 1));
        bind(groupId, employeeId);
    }

    @Test
    @DisplayName("结算未确认: 封账后计算整批拒 SAL-1128 (补建单据保留待计算)")
    void unconfirmedBlocksCalculate() {
        seedSettleMonth(0);
        seedSealedMonth(groupId);
        String resp = post("/api/payroll/monthly/calculate", period(groupId));
        assertThat(code(resp)).as(resp).isEqualTo("SAL-1128");
        assertThat(JsonPathSupport.messageOf(resp)).contains(nameOf(employeeId));
    }

    @Test
    @DisplayName("已确认: 计算取合计, 早于起算月不拦也不扣")
    void confirmedTakesTotal() {
        seedSettleMonth(1);
        seedSettleRow(new BigDecimal("140.00"), 3, 1);
        assertThat(code(generateAndCalculate(groupId))).isEqualTo("OK");
        assertThat(columnsOf(employeeId).get(ITEM)).isEqualByComparingTo(new BigDecimal("140.00"));
        assertThat(basisOf(employeeId, ITEM)).contains("迟交 3 次").contains("漏交 1 次");

        // 起算月改到 2027-01 后该月视为早于起算月: 0 元不警告
        jdbc.update("update sys_config set config_value = '2027-01' "
                + "where config_key = 'report.settle_start_month'");
        assertThat(code(post("/api/payroll/monthly/calculate", period(groupId)))).isEqualTo("OK");
        assertThat(columnsOf(employeeId).get(ITEM)).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    @DisplayName("锁定前核对: 结算改数后确认锁定拒 SAL-1129, 重算一致后放行")
    void lockMismatchRejected() {
        seedSettleMonth(1);
        seedSettleRow(new BigDecimal("140.00"), 3, 1);
        assertThat(code(generateAndCalculate(groupId))).isEqualTo("OK");
        assertThat(statusOf(employeeId)).isEqualTo(2);

        jdbc.update("update report_settle_row set total_amount = 40.00 where employee_id = ?",
                employeeId);
        assertThat(code(post("/api/payroll/monthly/confirm", period(groupId))))
                .isEqualTo("SAL-1129");

        assertThat(code(post("/api/payroll/monthly/calculate", period(groupId)))).isEqualTo("OK");
        assertThat(columnsOf(employeeId).get(ITEM)).isEqualByComparingTo(new BigDecimal("40.00"));
        assertThat(code(post("/api/payroll/monthly/confirm", period(groupId)))).isEqualTo("OK");
        assertThat(statusOf(employeeId)).isEqualTo(3);
    }

    @Test
    @DisplayName("锁定前核对: 结算被取消确认 → SAL-1130")
    void lockUnconfirmedRejected() {
        seedSettleMonth(1);
        seedSettleRow(new BigDecimal("140.00"), 3, 1);
        assertThat(code(generateAndCalculate(groupId))).isEqualTo("OK");
        jdbc.update("update report_settle_month set status = 0 where att_group_id = ? "
                + "and stat_year = 2026 and stat_month = 10", attGroupOf(groupId));
        assertThat(code(post("/api/payroll/monthly/confirm", period(groupId))))
                .isEqualTo("SAL-1130");
    }

    @Test
    @DisplayName("没进结算: 起算月及以后记 0 + 警告, 算薪照常")
    void notInSettlementWarns() {
        seedSettleMonth(1);
        assertThat(code(generateAndCalculate(groupId))).isEqualTo("OK");
        assertThat(columnsOf(employeeId).get(ITEM)).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(basisOf(employeeId, ITEM)).doesNotContain("日报结算");
    }

    // ==== 夹具 ====

    /** 结算月头 (status 0 未确认 / 1 已确认; V487 按考勤组独立) */
    private void seedSettleMonth(int status) {
        jdbc.update("""
                insert into report_settle_month (att_group_id, stat_year, stat_month, status)
                values (?, 2026, 10, ?)
                """, attGroupOf(groupId), status);
    }

    /** 结算人月行 (已确认合计 + 系统/调整次数) */
    private void seedSettleRow(BigDecimal total, int lateCount, int missCount) {
        Long settleId = jdbc.queryForObject(
                "select id from report_settle_month where att_group_id = ? "
                        + "and stat_year = 2026 and stat_month = 10",
                Long.class, attGroupOf(groupId));
        jdbc.update("""
                insert into report_settle_row (settle_id, employee_id, employee_name, should_days,
                    on_time_days, late_count, miss_count, adj_late, adj_miss,
                    late_amount, miss_amount, total_amount, late_dates, miss_dates,
                    pending_dates, unscheduled_dates)
                values (?, ?, ?, 22, 18, ?, ?, 0, 0, 140.00, 0.00, ?, '[]'::jsonb, '[]'::jsonb,
                        '[]'::jsonb, '[]'::jsonb)
                """, settleId, employeeId, nameOf(employeeId), lateCount, missCount, total);
    }

    /** JsonPath 取 message (断言名单文案用; 本类只读两处) */
    private static final class JsonPathSupport {

        static String messageOf(String json) {
            return JsonPath.parse(json).read("$.message", String.class);
        }

        private JsonPathSupport() {
        }
    }
}