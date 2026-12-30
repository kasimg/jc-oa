package com.jc.oa;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 客户回款确认集成测试公共夹具 (reconcile ticket 05):
 * 真 HTTP + 独立会话并发提交 + 回款/留痕计数断言。
 */
public abstract class ArReceiptTestSupport extends ArTestSupport {

    protected String postAs(String session, String path, Object body) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).as(path).isEqualTo(200);
        return resp.getBody();
    }

    @FunctionalInterface
    protected interface IndexedTask {
        String run(int index) throws Exception;
    }

    protected List<String> runTogether(int threads, IndexedTask task) throws Exception {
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

    protected static Map<String, Object> confirmBody(String id, String receivedOn) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", id);
        if (receivedOn != null) {
            body.put("receivedOn", receivedOn);
        }
        return body;
    }

    protected static Map<String, Object> batchBody(List<String> ids, String receivedOn, Object transferAmount) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ids", ids);
        if (receivedOn != null) {
            body.put("receivedOn", receivedOn);
        }
        if (transferAmount != null) {
            body.put("transferAmount", transferAmount);
        }
        return body;
    }

    protected int receiptCount() {
        return count("select count(*) from fin_receivable_receipt");
    }

    protected int receiptCountOf(String receivableCode) {
        return count("select count(*) from fin_receivable_receipt where receivable_code = ?", receivableCode);
    }

    protected int batchCount() {
        return count("select count(*) from fin_receivable_receipt_batch");
    }

    protected int arState(String code) {
        return count("select status from fin_receivable where code = ?", code);
    }

    protected int receiveLogCount(String code) {
        Integer id = jdbc.queryForObject("select id from fin_receivable where code = ?", Integer.class, code);
        return id == null ? 0 : count("select count(*) from fin_ar_log where receivable_id = ? and action = 'RECEIVE'", id);
    }

    protected int receiptTrailCount(String code) {
        return count("select count(*) from biz_trail_record where doc_type = 'receipt' and doc_code = ?", code);
    }

    protected int count(String sql, Object... args) {
        Integer n = jdbc.queryForObject(sql, Integer.class, args);
        return n == null ? 0 : n;
    }
}
