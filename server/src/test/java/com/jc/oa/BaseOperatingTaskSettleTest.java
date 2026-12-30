package com.jc.oa;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Ticket 04: 考勤无门禁并排核对、零产量免量结、独立按月解锁重结、版本快照留痕与行锁并发串行化。
 */
@SuppressWarnings("unchecked")
@Tag("data-safety")
class BaseOperatingTaskSettleTest extends BaseOperatingTaskTestSupport {

    @Test
    void nonWorkingDayDaily_reconciliationSideBySide_noGateSettle_andZeroQtyExempt() {
        long taskId = createOperatingTask(leadACookie, opBaseA, detail1Id, true, empLeadA);
        addOperatingMember(taskId, empBaseA, "2026-12-01");
        jdbc.update("insert into hros_att_daily (employee_id, group_id, work_date, status) "
                + "values (?, 1, date '2026-12-07', 5), (?, 1, date '2026-12-08', 1)", empBaseA, empBaseA);
        assertThat(code(daily(empACookie, taskId, "2026-12-06", empBaseA, 200))).isEqualTo("OK");
        assertThat(code(daily(empACookie, taskId, "2026-12-07", empBaseA, 150))).isEqualTo("OK");

        Map<String, Map<String, Object>> byDate = reconCellsByDate(taskId, "2026-12");
        assertThat(byDate.get("2026-12-06").get("attStatusText")).isEqualTo("未日结");
        assertThat(byDate.get("2026-12-06").get("discrepancyType")).isEqualTo("QTY_ON_NON_ATTEND");
        assertThat(byDate.get("2026-12-07").get("attStatusText")).isEqualTo("旷工");
        assertThat(byDate.get("2026-12-08").get("discrepancyType")).isEqualTo("ATTEND_NO_QTY");
        assertThat(code(postAs(leadACookie, OP_TASK_SETTLE, Map.of("taskId", taskId, "ym", "2026-12"))))
                .isEqualTo("OK");

        long zeroTaskId = createOperatingTask(leadACookie, opBaseA, detail1Id, true, empLeadA);
        addOperatingMember(zeroTaskId, empBaseA, "2026-12-01");
        Map<String, Object> zeroRecon = (Map<String, Object>) rows(
                fetchAs(OP_TASK_RECON + "?taskId=" + zeroTaskId + "&ym=2026-12", leadACookie)).get(0);
        assertThat(zeroRecon.get("zeroQtyExempt")).isEqualTo(true);
        assertThat(new BigDecimal(String.valueOf(zeroRecon.get("totalQty")))).isEqualByComparingTo("0");
    }

    @Test
    void independentMonthlySettleAndUnlock_laterMonthDoesNotBlockEarlier_versionsPreserved() {
        long taskId = createOperatingTask(leadACookie, opBaseA, detail1Id, true, empLeadA);
        addOperatingMember(taskId, empBaseA, "2026-11-01");
        assertThat(code(daily(empACookie, taskId, "2026-11-10", empBaseA, 100))).isEqualTo("OK");
        assertThat(code(daily(empACookie, taskId, "2026-12-10", empBaseA, 300))).isEqualTo("OK");
        assertThat(code(postAs(leadACookie, OP_TASK_SETTLE, Map.of("taskId", taskId, "ym", "2026-11")))).isEqualTo("OK");
        assertThat(code(postAs(leadACookie, OP_TASK_SETTLE, Map.of("taskId", taskId, "ym", "2026-12")))).isEqualTo("OK");
        assertThat(code(daily(empACookie, taskId, "2026-11-10", empBaseA, 120))).isEqualTo("BASE-1024");

        assertThat(code(postAs(leadACookie, OP_TASK_UNLOCK, Map.of(
                "taskId", taskId, "ym", "2026-11", "reason", "漏报补录")))).isEqualTo("OK");
        assertThat(code(daily(empACookie, taskId, "2026-11-10", empBaseA, 180))).isEqualTo("OK");
        assertThat(code(postAs(leadACookie, OP_TASK_SETTLE, Map.of("taskId", taskId, "ym", "2026-11")))).isEqualTo("OK");
        assertVersionSnapshots(taskId);

        long legacyId = createLegacyTaskWithDaily("2026-12-03", 40, true);
        assertThat(code(postAs(leaderCookie, SETTLE, Map.of("taskId", legacyId, "ym", "2026-11"))))
                .isEqualTo("BASE-1029");
    }

    @Test
    void concurrentDailyAndSettle_serializedByTaskRowLock() throws Exception {
        long taskId = createOperatingTask(leadACookie, opBaseA, detail1Id, true, empLeadA);
        addOperatingMember(taskId, empBaseA, "2026-12-01");
        assertThat(code(daily(empACookie, taskId, "2026-12-01", empBaseA, 10))).isEqualTo("OK");

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<String> settleF = pool.submit(race(ready, go,
                    () -> code(postAs(leadACookie, OP_TASK_SETTLE, Map.of("taskId", taskId, "ym", "2026-12")))));
            Future<String> dailyF = pool.submit(race(ready, go,
                    () -> code(daily(empACookie, taskId, "2026-12-02", empBaseA, 50))));
            ready.await();
            go.countDown();
            assertThat(settleF.get()).isEqualTo("OK");
            assertConcurrentOutcome(taskId, dailyF.get());
        } finally {
            pool.shutdownNow();
        }
    }

    private void assertVersionSnapshots(long taskId) {
        Map<String, Object> detail = (Map<String, Object>) rows(
                fetchAs(OP_TASK_DETAIL + "?taskId=" + taskId, leadACookie)).get(0);
        List<Map<String, Object>> settles = (List<Map<String, Object>>) detail.get("settles");
        List<Map<String, Object>> nov = settles.stream().filter(s -> "2026-11".equals(s.get("ym"))).toList();
        List<Map<String, Object>> dec = settles.stream().filter(s -> "2026-12".equals(s.get("ym"))).toList();
        assertThat(nov).hasSize(2);
        assertThat(nov.get(0).get("versionNo")).isEqualTo(2);
        assertThat(nov.get(0).get("status")).isEqualTo("ACTIVE");
        assertThat(new BigDecimal(String.valueOf(nov.get(0).get("totalQty")))).isEqualByComparingTo("180");
        assertThat(nov.get(1).get("versionNo")).isEqualTo(1);
        assertThat(nov.get(1).get("status")).isEqualTo("UNLOCKED");
        assertThat(nov.get(1).get("unlockReason")).isEqualTo("漏报补录");
        assertThat(new BigDecimal(String.valueOf(nov.get(1).get("totalQty")))).isEqualByComparingTo("100");
        assertThat((List<?>) nov.get(1).get("dailies")).hasSize(1);
        assertThat(dec).hasSize(1);
        assertThat(new BigDecimal(String.valueOf(dec.get(0).get("totalQty")))).isEqualByComparingTo("300");
    }

    private void assertConcurrentOutcome(long taskId, String dailyCode) {
        Map<String, Object> detail = (Map<String, Object>) rows(
                fetchAs(OP_TASK_DETAIL + "?taskId=" + taskId, leadACookie)).get(0);
        List<Map<String, Object>> settles = (List<Map<String, Object>>) detail.get("settles");
        assertThat(settles).hasSize(1);
        BigDecimal snapTotal = new BigDecimal(String.valueOf(settles.get(0).get("totalQty")));
        if ("OK".equals(dailyCode)) {
            assertThat(snapTotal).isEqualByComparingTo("60");
        } else {
            assertThat(dailyCode).isEqualTo("BASE-1024");
            assertThat(snapTotal).isEqualByComparingTo("10");
        }
        assertThat(code(postAs(leadACookie, OP_TASK_SETTLE, Map.of("taskId", taskId, "ym", "2026-12"))))
                .isEqualTo("BASEOP-1035");
    }

    private static Callable<String> race(CountDownLatch ready, CountDownLatch go, Callable<String> work) {
        return () -> {
            ready.countDown();
            go.await();
            return work.call();
        };
    }
}
