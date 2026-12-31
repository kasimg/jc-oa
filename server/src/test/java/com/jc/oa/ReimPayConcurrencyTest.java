package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 报销打款并发行锁测试 (Ticket 05):
 * 双并发对同一待付款报销单打款时，恰好一次成功、另一次返回明确业务状态错 (REIM-0008)，
 * 且仅写入一条 PAY 付款留痕；含不存在的跨域单号时仍静默跳过未知单号。
 */
@Tag("data-safety")
class ReimPayConcurrencyTest extends ReimTestSupport {

    private static final String MARK_PAID_PATH = "/api/reim/mark-paid";
    private final List<Long> createdIds = new ArrayList<>();

    @AfterEach
    void cleanupReimFixtures() {
        // reim_log append-only 闸禁删 (无 FK), 留痕孤儿行照 ReimEngineMigrationFlowTest 口径容忍
        for (Long id : createdIds) {
            jdbc.update("delete from reim_reimbursement where id = ?", id);
        }
        createdIds.clear();
    }

    @Test
    void concurrentMarkPaidOnSameReimProducesOneSuccessAndOneStateError() throws Exception {
        long id = insertAutoReim("BXM-CONC-01", 2);
        String reimCode = "BXM-CONC-01-" + id;
        String s1 = loginSession(SMOKE_USER, SMOKE_PASSWORD);
        String s2 = loginSession(SMOKE_USER, SMOKE_PASSWORD);

        List<String> bodies = runTogether(List.of(
                () -> postConcurrent(s1, MARK_PAID_PATH, Map.of("ids", List.of(reimCode))),
                () -> postConcurrent(s2, MARK_PAID_PATH, Map.of("ids", List.of(reimCode)))
        ));

        long okCount = bodies.stream().filter(b -> "OK".equals(code(b))).count();
        long stateErrCount = bodies.stream().filter(b -> "REIM-0008".equals(code(b))).count();
        assertThat(okCount).as(bodies.toString()).isEqualTo(1);
        assertThat(stateErrCount).as(bodies.toString()).isEqualTo(1);

        String okBody = bodies.stream().filter(b -> "OK".equals(code(b))).findFirst().orElseThrow();
        assertThat((Integer) JsonPath.parse(okBody).read("$.data.updated", Integer.class)).isEqualTo(1);

        Integer state = jdbc.queryForObject(
                "select state from reim_reimbursement where id = ?", Integer.class, id);
        Integer payLogs = jdbc.queryForObject(
                "select count(*) from reim_log where reim_id = ? and action = 'PAY'", Integer.class, id);
        assertThat(state).isEqualTo(3);
        assertThat(payLogs).isEqualTo(1);
    }

    @Test
    void concurrentMarkPaidSkipsUnknownCrossDomainCodeAndSerializesKnownReim() throws Exception {
        long id = insertAutoReim("BXM-CONC-02", 2);
        String reimCode = "BXM-CONC-02-" + id;
        String s1 = loginSession(SMOKE_USER, SMOKE_PASSWORD);
        String s2 = loginSession(SMOKE_USER, SMOKE_PASSWORD);

        List<String> bodies = runTogether(List.of(
                () -> postConcurrent(s1, MARK_PAID_PATH, Map.of("ids", List.of("SB-UNKNOWN-999", reimCode))),
                () -> postConcurrent(s2, MARK_PAID_PATH, Map.of("ids", List.of(reimCode)))
        ));

        long okCount = bodies.stream().filter(b -> "OK".equals(code(b))).count();
        long stateErrCount = bodies.stream().filter(b -> "REIM-0008".equals(code(b))).count();
        assertThat(okCount).as(bodies.toString()).isEqualTo(1);
        assertThat(stateErrCount).as(bodies.toString()).isEqualTo(1);

        Integer payLogs = jdbc.queryForObject(
                "select count(*) from reim_log where reim_id = ? and action = 'PAY'", Integer.class, id);
        assertThat(payLogs).isEqualTo(1);
    }

    private long insertAutoReim(String codePrefix, int state) {
        long nextId = jdbc.queryForObject(
                "select coalesce(max(id), 95500) + 1 from reim_reimbursement", Long.class);
        long id = Math.max(nextId, 95501L);
        String reimCode = codePrefix + "-" + id;
        // 避开 reim_log 既有孤儿行 reim_id: 若已存在则递增
        while (Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists(select 1 from reim_log where reim_id = ?)", Boolean.class, id))) {
            id++;
            reimCode = codePrefix + "-" + id;
        }
        insertReim(id, reimCode, state);
        createdIds.add(id);
        return id;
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
