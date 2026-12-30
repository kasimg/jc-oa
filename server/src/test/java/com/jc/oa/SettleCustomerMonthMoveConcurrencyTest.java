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
 * 调整归属月与目标月新增并发验收 (ticket 07): 独立迁月接口与新建同抢一个空月,
 * 咨询锁串行化仅一方成功, 另一方 STL-0063; 不丢数据、不覆盖、不重复累计应收.
 */
@SuppressWarnings("unchecked")
@Tag("data-safety")
class SettleCustomerMonthMoveConcurrencyTest extends SettleCustomerCorrectionTestSupport {

    private static final String CODE = "PRJ-CORR-MOVE-CONC";
    private static final String NAME = "迁月并发项目";

    @Test
    void moveMonthAndCreateToSameEmptyMonthOnlyOneWinsWithoutLossOrDoubleCount() throws Exception {
        oneLineProject(9102, CODE, NAME);
        String biz = bizCookie();
        String saved = savePeriod(biz, CODE, "2026-11", "2026-11-01", "2026-11-07", lineOf(100));
        assertThat(code(saved)).isEqualTo("OK");
        Long id = idOf(periodsOf(dataOf(saved)).get(0));
        String biz2 = loginSession(BIZ_USER, PW);
        List<String> bodies = runTogether(List.of(
                () -> postAs(biz, MOVE_URL, moveBody(id)),
                () -> postAs(biz2, SAVE_URL, createBody("2026-12-08", "2026-12-14", 200))));
        assertThat(bodies.stream().map(SettleCustomerTestSupport::code).toList())
                .containsExactlyInAnyOrder("OK", "STL-0063");
        assertNoDuplicateMonth();
        boolean moved = "2026-12".equals(jdbc.queryForObject(
                "select period from settle_customer where id = ?", String.class, id));
        int version = jdbc.queryForObject("select version from settle_customer where id = ?",
                Integer.class, id);
        assertThat(jdbc.queryForObject("select amount_total::text from settle_customer where id = ?",
                String.class, id)).isEqualTo("100.00");
        Map<String, Object> nov = monthView(biz, CODE, "2026-11");
        Map<String, Object> dec = monthView(biz, CODE, "2026-12");
        if (moved) {
            assertThat(version).isEqualTo(2);
            assertThat(nov).containsEntry("exists", false).containsEntry("total", "0.00");
            assertThat(dec).containsEntry("exists", true).containsEntry("total", "100.00");
            assertThat(periodsOf(dec)).hasSize(1);
            assertThat(ledgerRow(cookie, CODE, "2026-12")).containsEntry("projectReceivable", "100.00");
        } else {
            assertThat(version).isEqualTo(1);
            assertThat(nov).containsEntry("exists", true).containsEntry("total", "100.00");
            assertThat(dec).containsEntry("exists", true).containsEntry("total", "200.00");
            assertThat(periodsOf(nov)).hasSize(1);
            assertThat(periodsOf(dec)).hasSize(1);
            assertThat(ledgerRow(cookie, CODE, "2026-11")).containsEntry("projectReceivable", "100.00");
            assertThat(ledgerRow(cookie, CODE, "2026-12")).containsEntry("projectReceivable", "200.00");
        }
        int totalRows = jdbc.queryForObject("select count(*) from settle_customer where project_id = 9102 "
                + "and deleted = false", Integer.class);
        assertThat(totalRows).isEqualTo(moved ? 1 : 2);
    }

    private void assertNoDuplicateMonth() {
        Integer dup = jdbc.queryForObject("select count(*) from (select period from settle_customer "
                + "where project_id = 9102 and deleted = false group by period having count(*) > 1) d",
                Integer.class);
        assertThat(dup).isZero();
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

    private Map<String, Object> moveBody(Long recordId) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("project", CODE);
        body.put("recordId", recordId);
        body.put("month", "2026-12");
        body.put("version", 1);
        body.put("reason", "调整归属月");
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
