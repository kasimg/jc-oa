package com.jc.oa;

import java.util.ArrayList;
import java.util.LinkedHashMap;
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
 * 每月一张客户结算并发验收 (ticket 05):
 * 同项目同空月两会话同时保存仅一张成功, 另一方得明确冲突码, 应收只计一次;
 * 同项目不同月并发互不影响; 迁月与目标月新增并发仅一方成功, 不覆盖对方记录。
 */
@SuppressWarnings("unchecked")
@Tag("data-safety")
class SettleCustomerMonthlyConcurrencyTest extends SettleCustomerFinanceTestSupport {

    private static final String CODE = "PRJ-MUNIQ-CONC";
    private static final String NAME = "按月唯一并发项目";

    @Test
    void concurrentCreateSameEmptyMonthOnlyOneWinsAndReceivableCountedOnce() throws Exception {
        oneLineProject(9102, CODE, NAME);
        String biz = bizCookie();
        String biz2 = loginSession(BIZ_USER, PW);
        List<String> bodies = runTogether(List.of(
                () -> postAs(biz, SAVE_URL, createBody("2026-11-01", "2026-11-07", 100)),
                () -> postAs(biz2, SAVE_URL, createBody("2026-11-08", "2026-11-14", 200))));
        List<String> codes = bodies.stream().map(SettleCustomerTestSupport::code).toList();
        assertThat(codes).containsExactlyInAnyOrder("OK", "STL-0063");
        assertThat(jdbc.queryForObject("select count(*) from settle_customer where project_id = 9102 "
                + "and period = '2026-11' and deleted = false", Integer.class)).isEqualTo(1);
        String total = jdbc.queryForObject("select amount_total::text from settle_customer "
                + "where project_id = 9102 and deleted = false", String.class);
        assertThat(total).isIn("100.00", "200.00");
        Map<String, Object> view = monthView(biz, CODE, "2026-11");
        assertThat(view).containsEntry("total", total);
        assertThat(periodsOf(view)).hasSize(1);
        assertThat(monthRow(biz, CODE, "2026-11")).containsEntry("total", total)
                .containsEntry("periodCount", 1);
        assertThat(ledgerRow(cookie, CODE, "2026-11")).containsEntry("projectReceivable", total);
        assertThat(bizSummary(biz, CODE, "2026-11")).containsEntry("receivable", total)
                .containsEntry("customerTotal", total);
    }

    @Test
    void concurrentCreateDifferentMonthsBothSucceed() throws Exception {
        oneLineProject(9102, CODE, NAME);
        String biz = bizCookie();
        String biz2 = loginSession(BIZ_USER, PW);
        List<String> bodies = runTogether(List.of(
                () -> postAs(biz, SAVE_URL, createBody("2026-10-01", "2026-10-07", 30)),
                () -> postAs(biz2, SAVE_URL, createBody("2026-11-01", "2026-11-07", 40))));
        assertThat(bodies.stream().map(SettleCustomerTestSupport::code).toList())
                .containsExactly("OK", "OK");
        assertThat(jdbc.queryForObject("select count(*) from settle_customer where project_id = 9102 "
                + "and deleted = false", Integer.class)).isEqualTo(2);
        assertThat(monthView(biz, CODE, "2026-10")).containsEntry("total", "30.00");
        assertThat(monthView(biz, CODE, "2026-11")).containsEntry("total", "40.00");
    }

    @Test
    void concurrentMonthMoveAndCreateToSameEmptyMonthOnlyOneWins() throws Exception {
        oneLineProject(9102, CODE, NAME);
        String biz = bizCookie();
        String saved = savePeriod(biz, CODE, "2026-11", "2026-11-01", "2026-11-07", lineOf(100));
        assertThat(code(saved)).isEqualTo("OK");
        Long id = idOf(periodsOf(dataOf(saved)).get(0));
        String biz2 = loginSession(BIZ_USER, PW);
        List<String> bodies = runTogether(List.of(
                () -> postAs(biz, SAVE_URL, moveBody(id, "2026-11-01", "2026-11-07")),
                () -> postAs(biz2, SAVE_URL, createBody("2026-12-08", "2026-12-14", 100))));
        List<String> codes = bodies.stream().map(SettleCustomerTestSupport::code).toList();
        assertThat(codes).containsExactlyInAnyOrder("OK", "STL-0063");
        assertThat(jdbc.queryForObject("select count(*) from (select period from settle_customer "
                + "where project_id = 9102 and deleted = false group by period having count(*) > 1) dup",
                Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select amount_total::text from settle_customer where id = ?",
                String.class, id)).isEqualTo("100.00");
        Map<String, Object> nov = monthView(biz, CODE, "2026-11");
        Map<String, Object> dec = monthView(biz, CODE, "2026-12");
        assertThat((List<Object>) nov.get("periods")).hasSizeLessThanOrEqualTo(1);
        assertThat((List<Object>) dec.get("periods")).hasSizeLessThanOrEqualTo(1);
        int periodCount = ((List<Object>) nov.get("periods")).size()
                + ((List<Object>) dec.get("periods")).size();
        boolean moved = ((List<Map<String, Object>>) dec.get("periods")).stream()
                .anyMatch(p -> String.valueOf(id).equals(p.get("id")));
        assertThat(periodCount).isEqualTo(moved ? 1 : 2);
        assertThat(nov.get("exists")).isEqualTo(!moved);
        assertThat(dec.get("exists")).isEqualTo(true);
        assertThat(ledgerRow(cookie, CODE, "2026-12")).containsEntry("projectReceivable", "100.00");
    }

    private Map<String, Object> createBody(String startOn, String endOn, int qty) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("project", CODE);
        body.put("month", startOn.substring(0, 7));
        body.put("startOn", startOn);
        body.put("endOn", endOn);
        body.put("lines", lineOf(qty));
        return body;
    }

    private Map<String, Object> moveBody(Long recordId, String startOn, String endOn) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("project", CODE);
        body.put("month", "2026-12");
        body.put("startOn", startOn);
        body.put("endOn", endOn);
        body.put("recordId", recordId);
        body.put("version", 1);
        body.put("reason", "调整归属月");
        body.put("lines", lineOf(100));
        return body;
    }

    private List<String> runTogether(List<Callable<String>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<String>> futures = new ArrayList<>();
            for (Callable<String> task : tasks) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return task.call();
                }));
            }
            start.countDown();
            List<String> out = new ArrayList<>();
            for (Future<String> future : futures) {
                out.add(future.get());
            }
            return out;
        } finally {
            pool.shutdownNow();
        }
    }
}
