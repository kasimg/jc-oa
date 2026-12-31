package com.jc.oa;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 基地支出仅备案修改/软作废并发行锁测试 (Ticket 05):
 * 双并发作废同一备案单恰好一次成功、另一次返回 BASEOP-1019 且只落一条作废日志；
 * 修改与作废竞态下终态严格一致，不会互相覆盖。
 */
@Tag("data-safety")
class BaseExpenseFilingConcurrencyTest extends BaseOperatingExpenseTestSupport {

    @Test
    void concurrentVoidFilingProducesOneSuccessAndOneAlreadyVoided() throws Exception {
        long categoryId = expJdbc.queryForObject(
                "select id from base_expense_category where deleted = false and enabled = true order by sort_num, id limit 1",
                Long.class);
        long expId = extractId(postAs(opACookie, FILING_CREATE, Map.of(
                "baseId", enabledBaseA, "categoryId", categoryId, "amount", "500.00",
                "occurredOn", "2026-11-10", "reason", "并发作废测试")));

        List<String> bodies = runTogether(List.of(
                () -> postConcurrent(opACookie, FILING_VOID, Map.of("id", expId, "reason", "作废原因一")),
                () -> postConcurrent(opACookie, FILING_VOID, Map.of("id", expId, "reason", "作废原因二"))
        ));

        long okCount = bodies.stream().filter(b -> "OK".equals(code(b))).count();
        long dupCount = bodies.stream().filter(b -> "BASEOP-1019".equals(code(b))).count();
        assertThat(okCount).as(bodies.toString()).isEqualTo(1);
        assertThat(dupCount).as(bodies.toString()).isEqualTo(1);

        Integer voidLogs = expJdbc.queryForObject(
                "select count(*) from base_expense_log where expense_id = ? and action = 'VOID'",
                Integer.class, expId);
        Boolean voided = expJdbc.queryForObject(
                "select voided from base_operating_expense where id = ?", Boolean.class, expId);
        assertThat(voided).isTrue();
        assertThat(voidLogs).isEqualTo(1);
    }

    @Test
    void concurrentUpdateAndVoidFilingSerializeConsistently() throws Exception {
        long categoryId = expJdbc.queryForObject(
                "select id from base_expense_category where deleted = false and enabled = true order by sort_num, id limit 1",
                Long.class);
        long expId = extractId(postAs(opACookie, FILING_CREATE, Map.of(
                "baseId", enabledBaseA, "categoryId", categoryId, "amount", "500.00",
                "occurredOn", "2026-11-10", "reason", "并发改废测试")));

        List<String> bodies = runTogether(List.of(
                () -> postConcurrent(opACookie, FILING_UPDATE, Map.of(
                        "id", expId, "categoryId", categoryId, "amount", "888.00",
                        "occurredOn", "2026-11-10", "reason", "并发修改金额", "editReason", "调额")),
                () -> postConcurrent(opACookie, FILING_VOID, Map.of("id", expId, "reason", "并发作废"))
        ));

        String updateCode = code(bodies.get(0));
        String voidCode = code(bodies.get(1));
        assertThat(voidCode).as(bodies.toString()).isEqualTo("OK");

        Map<String, Object> row = expJdbc.queryForMap(
                "select voided, amount, void_reason from base_operating_expense where id = ?", expId);
        assertThat(row.get("voided")).isEqualTo(Boolean.TRUE);
        assertThat(row.get("void_reason")).isEqualTo("并发作废");
        BigDecimal amount = (BigDecimal) row.get("amount");
        if ("OK".equals(updateCode)) {
            assertThat(amount).isEqualByComparingTo("888.00");
        } else {
            assertThat(updateCode).as(bodies.toString()).isEqualTo("BASEOP-1019");
            assertThat(amount).isEqualByComparingTo("500.00");
        }
    }

    private String postConcurrent(String session, String path, Object body) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).as(path).isEqualTo(200);
        return resp.getBody();
    }

    private static List<String> runTogether(List<Callable<String>> tasks) throws Exception {
        CountDownLatch ready = new CountDownLatch(tasks.size());
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        try {
            List<Future<String>> futures = new ArrayList<>();
            for (Callable<String> task : tasks) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    return task.call();
                }));
            }
            ready.await();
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
