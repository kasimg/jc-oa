package com.jc.oa;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 结算单写动作行锁并发测试: 多线程登记同一单 / 批量 mark-paid 与单笔登记 / 作废与登记 并发,
 * 断言台账合计 = 已付合计 = 应付 (含拒单分支), 不变量在并发下恒成立。
 */
class SettleBillLockConcurrencyTest extends SettleChainSupport {

    @BeforeEach
    void seedFixtures() {
        insertSup(9101, "并发供应商", "张三", "4402****9101");
        insertProject(9101, "PRJ-LK", "并发项目");
    }

    @Test
    void concurrentRegistersSerializeAndKeepInvariant() throws Exception {
        insertBill(9501, "SB-2612-LK1", 9101, "并发供应商", "2026-12", "400", "400", "0", 2, null, null);
        int threads = 6;
        String[] sessions = new String[threads];
        for (int i = 0; i < threads; i++) {
            sessions[i] = loginSession(SMOKE_USER, SMOKE_PASSWORD);
        }
        List<String> bodies = runTogether(threads, i -> postConcurrent(sessions[i],
                "/api/settle/bill-pay-register", Map.of("id", "SB-2612-LK1", "date", "2026-08-15",
                        "amount", 150, "note", "并发-" + i)));
        assertThat(bodies.stream().filter(b -> "OK".equals(code(b))).count()).isEqualTo(2);
        assertThat(bodies.stream().filter(b -> "STL-0040".equals(code(b))).count()).isEqualTo(4);
        assertThat(jdbc.queryForObject("select paid_amount from settle_bill where id = 9501", BigDecimal.class))
                .isEqualByComparingTo("300");
        assertThat(jdbc.queryForObject("select status from settle_bill where id = 9501", Integer.class)).isEqualTo(8);
        assertThat(jdbc.queryForObject("select count(*) from settle_bill_payment where bill_id = 9501",
                Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select sum(amount) from settle_bill_payment where bill_id = 9501",
                BigDecimal.class)).isEqualByComparingTo("300");
    }

    @Test
    @SuppressWarnings("unchecked")
    void batchMarkPaidAndSingleRegisterSerialize() throws Exception {
        insertBill(9502, "SB-2612-LK2", 9101, "并发供应商", "2026-12", "400", "400", "0", 2, null, null);
        String batchSession = loginSession(SMOKE_USER, SMOKE_PASSWORD);
        String regSession = loginSession(SMOKE_USER, SMOKE_PASSWORD);
        List<String> bodies = runTogether(2, i -> i == 0
                ? postConcurrent(batchSession, "/api/settle/mark-paid", Map.of("ids", List.of("SB-2612-LK2")))
                : postConcurrent(regSession, "/api/settle/bill-pay-register",
                        Map.of("id", "SB-2612-LK2", "date", "2026-08-15", "amount", 400, "note", "并发单笔")));
        String batchBody = bodies.get(0);
        String regBody = bodies.get(1);
        assertThat(code(batchBody)).isEqualTo("OK");
        Map<String, Object> batchData = data(batchBody);
        if ("OK".equals(code(regBody))) {
            assertThat(batchData).containsEntry("updated", 0);
        } else {
            assertThat(code(regBody)).isEqualTo("STL-0002");
            assertThat(batchData).containsEntry("updated", 1);
        }
        assertInvariant(9502, "400", 3, 1);
    }

    @Test
    @SuppressWarnings("unchecked")
    void voidAndRegisterSerializeWithoutMixedOutcome() throws Exception {
        insertBill(9503, "SB-2612-LK3", 9101, "并发供应商", "2026-12", "400", "400", "0", 2, null, null);
        String voidSession = loginSession(SMOKE_USER, SMOKE_PASSWORD);
        String regSession = loginSession(SMOKE_USER, SMOKE_PASSWORD);
        List<String> bodies = runTogether(2, i -> i == 0
                ? postConcurrent(voidSession, "/api/settle/bill-void", Map.of("id", "SB-2612-LK3", "note", "并发作废"))
                : postConcurrent(regSession, "/api/settle/bill-pay-register",
                        Map.of("id", "SB-2612-LK3", "date", "2026-08-15", "amount", 100, "note", "并发登记")));
        String voidBody = bodies.get(0);
        String regBody = bodies.get(1);
        if ("OK".equals(code(voidBody))) {
            assertThat(code(regBody)).isEqualTo("STL-0002");
            assertThat(jdbc.queryForObject("select status from settle_bill where id = 9503", Integer.class))
                    .isEqualTo(7);
            assertInvariant(9503, "0", 7, 0);
        } else {
            assertThat(code(voidBody)).isEqualTo("STL-0002");
            assertThat(code(regBody)).isEqualTo("OK");
            assertThat(jdbc.queryForObject("select status from settle_bill where id = 9503", Integer.class))
                    .isEqualTo(8);
            assertInvariant(9503, "100", 8, 1);
        }
    }

    private void assertInvariant(long billId, String paid, int status, int paymentCount) {
        assertThat(jdbc.queryForObject("select paid_amount from settle_bill where id = ?", BigDecimal.class, billId))
                .isEqualByComparingTo(paid);
        assertThat(jdbc.queryForObject("select status from settle_bill where id = ?", Integer.class, billId))
                .isEqualTo(status);
        assertThat(jdbc.queryForObject("select count(*) from settle_bill_payment where bill_id = ?",
                Integer.class, billId)).isEqualTo(paymentCount);
        assertThat(jdbc.queryForObject("select coalesce(sum(amount), 0) from settle_bill_payment where bill_id = ?",
                BigDecimal.class, billId)).isEqualByComparingTo(paid);
    }

    private String postConcurrent(String session, String path, Object body) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).as(path).isEqualTo(200);
        return resp.getBody();
    }

    @FunctionalInterface
    private interface IndexedTask {
        String run(int index) throws Exception;
    }

    private List<String> runTogether(int threads, IndexedTask task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<String>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                int index = i;
                futures.add(pool.submit(() -> {
                    start.await();
                    return task.run(index);
                }));
            }
            start.countDown();
            List<String> out = new ArrayList<>();
            for (Future<String> f : futures) {
                out.add(f.get());
            }
            return out;
        } finally {
            pool.shutdownNow();
        }
    }
}
