package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 对账差异乐观锁并发验收 (ticket 02): 并发补充说明 / 确认 / 重新核对时,
 * 后到请求命中 CAS 版本冲突 (RCN-0012) 被拒, 不静默覆盖已提交结果。
 */
@SuppressWarnings("unchecked")
class ReconcileDiffConcurrencyTest extends ReconcileExceptionTestSupport {

    private static final String CODE = "PRJ-DIFF-LOCK";
    private static final String FIN_POINTS = "[\"act:reconcile.explain\",\"act:reconcile.confirm\"]";
    private static final String EXPLAIN_URL = "/api/reconcile/diff-explain";
    private static final String CONFIRM_URL = "/api/reconcile/diff-confirm";
    private static final String RECHECK_URL = "/api/reconcile/diff-recheck";
    private static final String DIFFS_URL = "/api/reconInvoiceDiffs";

    @Test
    void concurrentExplainRejectsStaleWriter() throws Exception {
        Fixture f = fixture("DIFF-LOCK-EX", "INV-LOCK-EX");
        List<String> out = raceWhileRowLocked(f.diffId, i ->
                postAs(f.session, EXPLAIN_URL, Map.of("invoiceId", f.invId, "note", "并发说明" + i)));
        assertOneWins(out);
        Map<String, Object> row = diffRow(f.session, f.invId);
        assertThat(row.get("explanation")).asString().startsWith("并发说明");
        assertThat(row.get("progressStatus")).isEqualTo("处理中");
    }

    @Test
    void concurrentConfirmRejectsStaleWriter() throws Exception {
        Fixture f = fixture("DIFF-LOCK-CF", "INV-LOCK-CF");
        int basis = ((Number) diffRow(f.session, f.invId).get("basisVersion")).intValue();
        List<String> out = raceWhileRowLocked(f.diffId, i -> {
            Map<String, Object> body = new java.util.LinkedHashMap<>();
            body.put("invoiceId", f.invId);
            body.put("basisVersion", basis);
            body.put("reason", "并发确认" + i);
            body.put("conclusion", "接受差异");
            return postAs(f.session, CONFIRM_URL, body);
        });
        assertOneWins(out);
        Map<String, Object> row = diffRow(f.session, f.invId);
        assertThat(row).containsEntry("checkStatus", "已确认").containsEntry("progressStatus", "已确认");
        assertThat(row.get("confirmedReason")).asString().startsWith("并发确认");
        assertThat(jdbc.queryForObject("select count(*) from biz_trail_record where doc_type = "
                + "'reconcile_diff' and kind = 'CONFIRM_SNAPSHOT' and doc_id = ?", Integer.class,
                f.diffId)).isEqualTo(1);
    }

    @Test
    void concurrentRecheckSerializedByInvoiceAdvisoryLock() throws Exception {
        Fixture f = fixture("DIFF-LOCK-RC", "INV-LOCK-RC");
        jdbc.update("update fin_invoice set amount_incl = 100.00, version = version + 1 "
                + "where id = ?::bigint", f.invId);
        List<String> out = raceWhileRowLocked(f.diffId, i ->
                postAs(f.session, RECHECK_URL, Map.of("invoiceId", f.invId)));
        assertThat(out.stream().filter(b -> "OK".equals(code(b))).count()).isEqualTo(2);
        Map<String, Object> row = diffRow(f.session, f.invId);
        assertThat(((Number) row.get("basisVersion")).intValue()).isEqualTo(2);
        assertThat(jdbc.queryForObject("select count(*) from recon_invoice_diff where invoice_id = ?::bigint",
                Integer.class, f.invId)).isEqualTo(1);
    }

    @Test
    void concurrentFirstRecheckInsertSerializedNo500() throws Exception {
        Fixture f = fixture("DIFF-LOCK-FIRST", "INV-LOCK-FIRST");
        jdbc.update("delete from recon_invoice_diff_event where invoice_id = ?::bigint", f.invId);
        jdbc.update("delete from recon_invoice_diff where invoice_id = ?::bigint", f.invId);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        List<String> out = new ArrayList<>();
        try {
            for (Future<String> future : submitBoth(pool, i ->
                    postAs(f.session, RECHECK_URL, Map.of("invoiceId", f.invId)))) {
                out.add(future.get());
            }
        } finally {
            pool.shutdownNow();
        }
        assertThat(out).allSatisfy(b -> assertThat(code(b)).as(b).isEqualTo("OK"));
        Map<String, Object> row = diffRow(f.session, f.invId);
        assertThat(((Number) row.get("basisVersion")).intValue()).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from recon_invoice_diff where invoice_id = ?::bigint",
                Integer.class, f.invId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select lock_version from recon_invoice_diff "
                + "where invoice_id = ?::bigint", Integer.class, f.invId)).isZero();
    }

    private Fixture fixture(String code, String invoiceNo) {
        ledgerProjectAs(9121, CODE, "差异并发项目", PM_NICK, "并发商务", "1", null, null);
        Long periodId = savePeriodQty(cookie, CODE, "2026-11", "2026-11-01", "2026-11-07", 100);
        Map<String, Object> launched = launchInv(cookie, CODE, invoiceNo, "2026-12-05", "99.99",
                null, List.of(String.valueOf(periodId)));
        String invId = String.valueOf(((Map<String, Object>) launched.get("inv")).get("id"));
        Long diffId = jdbc.queryForObject("select id from recon_invoice_diff where invoice_id = ?::bigint",
                Long.class, invId);
        String session = baseSession("diff_lock_" + code, "并发财务" + code, "finance", FIN_POINTS, 1);
        return new Fixture(invId, diffId, session);
    }

    private Map<String, Object> diffRow(String session, String invoiceId) {
        String body = getAs(session, DIFFS_URL + "?invoice=" + invoiceId);
        assertThat(code(body)).as(body).isEqualTo("OK");
        List<Map<String, Object>> rows = JsonPath.parse(body).read("$.data.rows");
        assertThat(rows).hasSize(1);
        return rows.get(0);
    }

    private static void assertOneWins(List<String> out) {
        assertThat(out.stream().filter(b -> "OK".equals(code(b))).count()).isEqualTo(1);
        List<String> conflicts = out.stream().filter(b -> "RCN-0012".equals(code(b))).toList();
        assertThat(conflicts).hasSize(1);
        assertThat(message(conflicts.get(0))).contains("刷新");
    }

    private List<String> raceWhileRowLocked(long diffId, IndexedTask task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try (Connection lock = dataSource.getConnection()) {
            lock.setAutoCommit(false);
            lockRow(lock, diffId);
            List<Future<String>> futures = submitBoth(pool, task);
            awaitLockWaiters(2);
            lock.commit();
            List<String> out = new ArrayList<>();
            for (Future<String> f : futures) {
                out.add(f.get());
            }
            return out;
        } finally {
            pool.shutdownNow();
        }
    }

    private static void lockRow(Connection conn, long diffId) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement(
                "select id from recon_invoice_diff where id = ? for update")) {
            ps.setLong(1, diffId);
            ps.executeQuery().close();
        }
    }

    private List<Future<String>> submitBoth(ExecutorService pool, IndexedTask task) {
        CountDownLatch start = new CountDownLatch(1);
        List<Future<String>> futures = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            int index = i;
            futures.add(pool.submit(() -> {
                start.await();
                return task.run(index);
            }));
        }
        start.countDown();
        return futures;
    }

    private void awaitLockWaiters(int expected) throws Exception {
        for (int i = 0; i < 100; i++) {
            Integer waiting = jdbc.queryForObject("select count(*) from pg_stat_activity "
                    + "where state = 'active' and wait_event_type = 'Lock'", Integer.class);
            if (waiting != null && waiting >= expected) {
                return;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("并发请求未进入行锁等待");
    }

    @FunctionalInterface
    private interface IndexedTask {
        String run(int index) throws Exception;
    }

    private record Fixture(String invId, Long diffId, String session) {
    }
}
