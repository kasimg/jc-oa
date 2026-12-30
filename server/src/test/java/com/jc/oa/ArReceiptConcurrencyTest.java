package com.jc.oa;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 单笔与批量回款确认并发/重复幂等验收 (reconcile ticket 05 / T09):
 * 两会话分别走单笔与批量确认同一应收单, 以及并发单笔/并发批量/重复重试,
 * 每张应收单只产生一次有效回款与一次成功留痕, 失败请求不重复增加项目/月份合计。
 */
class ArReceiptConcurrencyTest extends ArReceiptTestSupport {

    private static final String SINGLE = "/api/ar/confirm-pay";
    private static final String BATCH = "/api/ar/confirm-pay-batch";

    @Test
    void concurrentSingleAndBatchOnSameReceivableProduceOneEffectiveReceipt() throws Exception {
        seedFixtures();
        String s1 = loginSession(SMOKE_USER, SMOKE_PASSWORD);
        String s2 = loginSession(SMOKE_USER, SMOKE_PASSWORD);
        List<String> bodies = runTogether(2, i -> i == 0
                ? postAs(s1, SINGLE, confirmBody("AR-2612-21", "2027-01-15"))
                : postAs(s2, BATCH, batchBody(List.of("AR-2612-21", "AR-2612-22"), "2027-01-16", "100.00")));
        long okCount = bodies.stream().filter(b -> "OK".equals(code(b))).count();
        long dupCount = bodies.stream().filter(b -> "AR-0002".equals(code(b))).count();
        assertThat(okCount).as(bodies.toString()).isEqualTo(1);
        assertThat(dupCount).as(bodies.toString()).isEqualTo(1);
        assertThat(receiptCountOf("AR-2612-21")).isEqualTo(1);
        assertThat(receiveLogCount("AR-2612-21")).isEqualTo(1);
        assertThat(receiptTrailCount("AR-2612-21")).isEqualTo(1);
        assertSingleOrBatchWon(bodies);
        // 重试失败入口仍被拒, 不追加任何回款/留痕/批次
        String retry = post(SINGLE, confirmBody("AR-2612-21", "2027-01-17"));
        assertThat(code(retry)).isEqualTo("AR-0002");
        assertThat(receiptCountOf("AR-2612-21")).isEqualTo(1);
        assertThat(receiveLogCount("AR-2612-21")).isEqualTo(1);
        assertThat(receiptTrailCount("AR-2612-21")).isEqualTo(1);
        assertReceiptTotalMatchesPaid();
    }

    private void assertSingleOrBatchWon(List<String> bodies) {
        if ("OK".equals(code(bodies.get(0)))) {
            assertThat(arState("AR-2612-22")).isEqualTo(1);
            assertThat(batchCount()).isZero();
            assertThat(receiptCount()).isEqualTo(1);
            assertThat(receiptCountOf("AR-2612-22")).isZero();
        } else {
            assertThat(arState("AR-2612-22")).isEqualTo(2);
            assertThat(batchCount()).isEqualTo(1);
            assertThat(receiptCount()).isEqualTo(2);
            assertThat(receiptCountOf("AR-2612-22")).isEqualTo(1);
            assertThat(receiveLogCount("AR-2612-22")).isEqualTo(1);
            assertThat(receiptTrailCount("AR-2612-22")).isEqualTo(1);
        }
    }

    private void seedFixtures() {
        insertCust(9101, "并发回款客户");
        insertProject(9101, "PRJ-RCPT-C1", "并发项目一", 1, 9101L);
        insertProject(9102, "PRJ-RCPT-C2", "并发项目二", 1, 9101L);
        insertReceivable(9301, "AR-2612-21", 9101, "并发回款客户", 9101L, "90.00", 1, null, null, null);
        insertReceivable(9302, "AR-2612-22", 9101, "并发回款客户", 9102L, "10.00", 1, null, null, null);
    }

    @Test
    void concurrentDuplicateSinglesProduceSingleReceiptAndLog() throws Exception {
        seedFixtures();
        String a = loginSession(SMOKE_USER, SMOKE_PASSWORD);
        String b = loginSession(SMOKE_USER, SMOKE_PASSWORD);
        List<String> singles = runTogether(2, i -> postAs(i == 0 ? a : b, SINGLE,
                confirmBody("AR-2612-21", "2027-01-15")));
        assertThat(singles.stream().filter(x -> "OK".equals(code(x))).count()).isEqualTo(1);
        assertThat(singles.stream().filter(x -> "AR-0002".equals(code(x))).count()).isEqualTo(1);
        assertThat(receiptCountOf("AR-2612-21")).isEqualTo(1);
        assertThat(receiveLogCount("AR-2612-21")).isEqualTo(1);
        assertThat(receiptTrailCount("AR-2612-21")).isEqualTo(1);
        assertThat(arState("AR-2612-21")).isEqualTo(2);
    }

    @Test
    void concurrentDuplicateBatchesProduceSingleReceiptEach() throws Exception {
        seedFixtures();
        String c = loginSession(SMOKE_USER, SMOKE_PASSWORD);
        String d = loginSession(SMOKE_USER, SMOKE_PASSWORD);
        List<String> batches = runTogether(2, i -> postAs(i == 0 ? c : d, BATCH,
                batchBody(List.of("AR-2612-21", "AR-2612-22"), "2027-01-16", "100.00")));
        assertThat(batches.stream().filter(x -> "OK".equals(code(x))).count()).isEqualTo(1);
        assertThat(batches.stream().filter(x -> "AR-0002".equals(code(x))).count()).isEqualTo(1);
        assertThat(receiptCount()).isEqualTo(2);
        assertThat(batchCount()).isEqualTo(1);
        assertThat(receiveLogCount("AR-2612-21")).isEqualTo(1);
        assertThat(receiveLogCount("AR-2612-22")).isEqualTo(1);
        assertThat(receiptTrailCount("AR-2612-21")).isEqualTo(1);
        assertThat(receiptTrailCount("AR-2612-22")).isEqualTo(1);
        assertReceiptTotalMatchesPaid();
    }

    private void assertReceiptTotalMatchesPaid() {
        BigDecimal receiptSum = jdbc.queryForObject(
                "select coalesce(sum(amount), 0) from fin_receivable_receipt", BigDecimal.class);
        BigDecimal paidSum = jdbc.queryForObject(
                "select coalesce(sum(r.amount), 0) from fin_receivable r where r.status = 2", BigDecimal.class);
        assertThat(receiptSum).isEqualByComparingTo(paidSum);
    }
}
