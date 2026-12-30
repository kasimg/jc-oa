package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.ArrayList;
import java.util.LinkedHashMap;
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
 * 销项发票单项目归属与客户结算期关联验收 (reconcile ticket 04 / T06/T07):
 * 一票合并同项目多期结算并自动记录全额关联金额、先开票待关联后补关联不改月份不重复计入、
 * 跨客户/跨项目/重复/并发抢占全部拒绝且失败不产生额外开票或应收单。
 */
@SuppressWarnings("unchecked")
class ArInvoiceSettlementLinkTest extends ArTestSupport {

    private static final String LAUNCH = "/api/ar/invoice-launch";
    private static final String LINK = "/api/ar/invoice-link";
    private static final long CUST_A = 9101L;
    private static final long CUST_B = 9102L;

    @BeforeEach
    void cleanPeriods() {
        jdbc.update("delete from settle_customer where id between 9200 and 9399");
        insertCust(CUST_A, "关联客户甲");
        insertCust(CUST_B, "关联客户乙");
        insertProject(9101, "PRJ-LINK-A1", "甲项目一", 1, CUST_A);
        insertProject(9102, "PRJ-LINK-A2", "甲项目二", 1, CUST_A);
        insertProject(9103, "PRJ-LINK-B1", "乙项目一", 1, CUST_B);
    }

    @Test
    void mergeMultiplePeriodsAndBackfillWithoutChangingMonthsOrDoubleCounting() {
        insertPeriod(9231, 9101, CUST_A, "2026-10", "2026-10-01", "2026-10-31", "30.00");
        insertPeriod(9232, 9101, CUST_A, "2026-11", "2026-11-01", "2026-11-30", "50.00");
        insertPeriod(9233, 9101, CUST_A, "2026-12", "2026-12-01", "2026-12-31", "10.00");
        insertPeriod(9234, 9102, CUST_A, "2026-11", "2026-11-01", "2026-11-30", "10.00");
        Map<String, Object> invA = launch("PRJ-LINK-A1", "INV-LINK-A", "2026-12-15", "80.00");
        String invAId = (String) invA.get("id");
        assertThat(invA).containsEntry("linkStatus", "待关联结算").containsEntry("linkedAmount", "0.00")
                .containsEntry("date", "2026-12-15");
        assertThat((List<Object>) invA.get("links")).isEmpty();
        String arAId = jdbc.queryForObject("select code from fin_receivable where invoice_id = ?::bigint",
                String.class, invAId);
        assertThat(code(post(LAUNCH, linkBody("PRJ-LINK-A2", "INV-LINK-C", "2026-12-20", "10.00",
                List.of("9234"))))).isEqualTo("OK");
        assertMergedLinks(invAId, arAId);
        assertSecondInvoiceAndBackfill();
    }

    private void assertMergedLinks(String invAId, String arAId) {
        String linked = post(LINK, Map.of("id", invAId, "settleIds", List.of("9231", "9232")));
        assertThat(code(linked)).isEqualTo("OK");
        Map<String, Object> after = JsonPath.parse(linked).read("$.data");
        assertThat(after).containsEntry("id", invAId).containsEntry("linkStatus", "已关联")
                .containsEntry("linkedAmount", "80.00").containsEntry("date", "2026-12-15")
                .containsEntry("amount", "80.00");
        List<Map<String, Object>> links = (List<Map<String, Object>>) after.get("links");
        assertThat(links).hasSize(2);
        assertThat(links.get(0)).containsEntry("settleId", "9231").containsEntry("attributionMonth", "2026-10")
                .containsEntry("linkAmount", "30.00").containsEntry("settleAmount", "30.00");
        assertThat(links.get(1)).containsEntry("settleId", "9232").containsEntry("attributionMonth", "2026-11")
                .containsEntry("linkAmount", "50.00").containsEntry("settleAmount", "50.00");
        assertThat(periodAmount(9231)).isEqualTo("30.00");
        assertThat(periodAmount(9232)).isEqualTo("50.00");
        assertThat(arRow(arAId)).containsEntry("state", "已录入").containsEntry("gotAt", "")
                .containsEntry("amount", "80.00");
    }

    private void assertSecondInvoiceAndBackfill() {
        Map<String, Object> invB = launchWith("PRJ-LINK-A1", "INV-LINK-B", "2026-12-18", "10.00",
                List.of("9233"));
        assertThat(invB).containsEntry("linkStatus", "已关联").containsEntry("linkedAmount", "10.00")
                .containsEntry("amount", "10.00");
        assertThat((List<Map<String, Object>>) invB.get("links")).hasSize(1);
        Map<String, Object> invC = invRow("INV-LINK-C");
        assertThat(invC).containsEntry("date", "2026-12-20").containsEntry("linkStatus", "已关联")
                .containsEntry("linkedAmount", "10.00")
                .containsEntry("amountExcl", "9.43").containsEntry("taxAmount", "0.57");
        List<Map<String, Object>> invRows = (List<Map<String, Object>>) rows("invoices");
        assertThat(invRows.stream().filter(r -> List.of("INV-LINK-A", "INV-LINK-B", "INV-LINK-C")
                .contains(r.get("no"))).map(r -> r.get("amount")).toList())
                .containsExactlyInAnyOrder("80.00", "10.00", "10.00");
    }

    @Test
    void crossCustomerCrossProjectDuplicateAndConcurrentClaimsRejected() throws Exception {
        insertPeriod(9231, 9101, CUST_A, "2026-10", "2026-10-01", "2026-10-31", "90.00");
        insertPeriod(9232, 9101, CUST_A, "2026-11", "2026-11-01", "2026-11-30", "50.00");
        insertPeriod(9234, 9102, CUST_A, "2026-11", "2026-11-01", "2026-11-30", "10.00");
        insertPeriod(9235, 9103, CUST_B, "2026-11", "2026-11-01", "2026-11-30", "10.00");
        String invA1 = (String) launch("PRJ-LINK-A1", "INV-REJ-A1", "2026-12-15", "90.00").get("id");
        String invA1b = (String) launch("PRJ-LINK-A1", "INV-REJ-A1B", "2026-12-15", "90.00").get("id");
        String invA2 = (String) launch("PRJ-LINK-A2", "INV-REJ-A2", "2026-12-15", "10.00").get("id");
        String invB1 = (String) launch("PRJ-LINK-B1", "INV-REJ-B1", "2026-12-15", "10.00").get("id");
        int invoicesBefore = count("fin_invoice");
        int arBefore = count("fin_receivable");
        assertCrossLaunchRejected(invoicesBefore, arBefore);
        assertLinkRejections(invA1, invA1b, invoicesBefore, arBefore);
        assertConcurrentClaim(invA1, invA1b, invA2, invoicesBefore, arBefore);
        assertThat(invB1).isNotBlank();
    }

    private void assertCrossLaunchRejected(int invoicesBefore, int arBefore) {
        Map<String, Object> crossLaunch = linkBody("PRJ-LINK-B1", "INV-REJ-X", "2026-12-15", "10.00", null);
        crossLaunch.put("customer", String.valueOf(CUST_A));
        assertThat(code(post(LAUNCH, crossLaunch))).isEqualTo("AR-0008");
        assertThat(count("fin_invoice")).isEqualTo(invoicesBefore);
        assertThat(count("fin_receivable")).isEqualTo(arBefore);
    }

    private void assertLinkRejections(String invA1, String invA1b, int invoicesBefore, int arBefore) {
        assertThat(code(post(LINK, Map.of("id", invA1, "settleIds", List.of("9234"))))).isEqualTo("AR-0009");
        assertThat(code(post(LINK, Map.of("id", invA1, "settleIds", List.of("9235"))))).isEqualTo("AR-0009");
        assertThat(code(post(LINK, Map.of("id", invA1, "settleIds", List.of("9231"))))).isEqualTo("OK");
        assertThat(code(post(LINK, Map.of("id", invA1b, "settleIds", List.of("9231"))))).isEqualTo("AR-0010");
        assertThat(code(post(LINK, Map.of("id", invA1, "settleIds", List.of("9231"))))).isEqualTo("AR-0010");
        assertThat(linkCount(invA1)).isEqualTo(1);
        assertThat(linkCount(invA1b)).isZero();
        Map<String, Object> withLinked = linkBody("PRJ-LINK-A1", "INV-REJ-DUP", "2026-12-16", "90.00",
                List.of("9231"));
        assertThat(code(post(LAUNCH, withLinked))).isEqualTo("AR-0010");
        assertThat(count("fin_invoice")).isEqualTo(invoicesBefore);
        assertThat(count("fin_receivable")).isEqualTo(arBefore);
        assertThat(code(post(LINK, Map.of("id", invA1, "settleIds", List.of("9232", "9232")))))
                .isEqualTo("AR-0010");
        assertThat(linkCount(invA1)).isEqualTo(1);
    }

    private void assertConcurrentClaim(String invA1, String invA1b, String invA2,
            int invoicesBefore, int arBefore) throws Exception {
        String session1 = loginSession(SMOKE_USER, SMOKE_PASSWORD);
        String session2 = loginSession(SMOKE_USER, SMOKE_PASSWORD);
        List<String> outcomes = runTogether(2, i -> postAs(i == 0 ? session1 : session2, LINK,
                Map.of("id", i == 0 ? invA1 : invA1b, "settleIds", List.of("9232"))));
        assertThat(outcomes.stream().filter(b -> "OK".equals(code(b))).count()).isEqualTo(1);
        assertThat(outcomes.stream().filter(b -> "AR-0010".equals(code(b))).count()).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from fin_invoice_settle_link "
                + "where settle_customer_id = 9232 and deleted = false", Integer.class)).isEqualTo(1);
        assertThat(count("fin_invoice")).isEqualTo(invoicesBefore);
        assertThat(count("fin_receivable")).isEqualTo(arBefore);
        assertThat(linkCount(invA1) + linkCount(invA1b)).isEqualTo(2);
        assertThat(linkCount(invA2)).isZero();
    }

    private Map<String, Object> launch(String proj, String no, String issuedOn, String amount) {
        return launchWith(proj, no, issuedOn, amount, null);
    }

    private Map<String, Object> launchWith(String proj, String no, String issuedOn, String amount,
            List<String> settleIds) {
        String resp = post(LAUNCH, linkBody(proj, no, issuedOn, amount, settleIds));
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        return JsonPath.parse(resp).read("$.data.inv");
    }

    private Map<String, Object> linkBody(String proj, String no, String issuedOn, String amount,
            List<String> settleIds) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("customer", String.valueOf(proj.contains("LINK-B1") ? CUST_B : CUST_A));
        body.put("proj", proj);
        body.put("invoiceNo", no);
        body.put("issuedOn", issuedOn);
        body.put("type", "专票");
        body.put("tax", "6%");
        body.put("deduct", "全额抵扣");
        body.put("amount", amount);
        body.put("buyerName", "购方公司");
        body.put("buyerTaxId", "91110000MA0000001A");
        body.put("sellerName", "开票主体有限公司");
        body.put("sellerTaxId", "91110000MA0000002B");
        if (settleIds != null) {
            body.put("settleIds", settleIds);
        }
        return body;
    }

    private void insertPeriod(long id, long projectId, long customerId, String month, String start,
            String end, String amount) {
        jdbc.update("""
                insert into settle_customer (id, project_id, period, start_on, end_on, amount_total,
                    snapshot_customer_id, version, source, created_by, created_at, updated_by, updated_at)
                OVERRIDING SYSTEM VALUE
                values (?, ?, ?, ?::date, ?::date, ?::numeric, ?, 1, 'CURRENT', ?, now(), ?, now())
                """, id, projectId, month, start, end, amount, customerId, smokeUserId, smokeUserId);
    }

    private String periodAmount(long id) {
        return jdbc.queryForObject("select amount_total::text from settle_customer where id = ? "
                + "and deleted = false", String.class, id);
    }

    private int linkCount(String invoiceId) {
        Integer n = jdbc.queryForObject("select count(*) from fin_invoice_settle_link "
                + "where invoice_id = ?::bigint and deleted = false", Integer.class, invoiceId);
        return n == null ? 0 : n;
    }

    private int count(String table) {
        Integer n = jdbc.queryForObject("select count(*) from " + table, Integer.class);
        return n == null ? 0 : n;
    }

    private String postAs(String session, String path, Object body) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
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
