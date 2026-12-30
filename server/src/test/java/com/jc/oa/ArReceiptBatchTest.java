package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 跨项目批量确认收款验收 (reconcile ticket 05 / T06): 同一客户一次转账付清多张跨项目应收单,
 * 一次填写实际到账日, 校验选中合计=转账金额, 每张单沿用自己的项目与金额独立归集,
 * 转账总额不二次计入; 跨客户/合计不符/已收/重复选择全部拒绝且不改数据; 已回款不改关联结算关系。
 */
@SuppressWarnings("unchecked")
class ArReceiptBatchTest extends ArReceiptTestSupport {

    private static final String BATCH = "/api/ar/confirm-pay-batch";
    private static final String LAUNCH = "/api/ar/invoice-launch";
    private static final String LINK = "/api/ar/invoice-link";

    @BeforeEach
    void cleanPeriods() {
        jdbc.update("delete from settle_customer where id between 9200 and 9399");
    }

    @Test
    void batchConfirmCrossProjectAttributesEachProjectAndValidatesTransfer() {
        seedTwoCustomers();
        insertReceivable(9301, "AR-2612-11", 9101, "批量客户甲", 9101L, "90.00", 1, "2026-12-31", null, null);
        insertReceivable(9302, "AR-2612-12", 9101, "批量客户甲", 9102L, "10.00", 1, "2026-12-31", null, null);
        insertReceivable(9304, "AR-2612-14", 9102, "批量客户乙", 9103L, "20.00", 1, "2026-12-31", null, null);
        assertBatchRejections();
        assertBatchSuccess();
    }

    private void seedTwoCustomers() {
        insertCust(9101, "批量客户甲");
        insertCust(9102, "批量客户乙");
        insertProject(9101, "PRJ-BA", "批量项目甲", 1, 9101L);
        insertProject(9102, "PRJ-BB", "批量项目乙", 1, 9101L);
        insertProject(9103, "PRJ-BC", "批量项目丙", 1, 9102L);
    }

    private void assertBatchRejections() {
        assertThat(code(post(BATCH, batchBody(List.of("AR-2612-11", "AR-2612-14"), "2027-01-20", "110.00"))))
                .isEqualTo("AR-0015");
        assertThat(code(post(BATCH, batchBody(List.of("AR-2612-11", "AR-2612-12"), "2027-01-20", "99.99"))))
                .isEqualTo("AR-0016");
        assertThat(code(post(BATCH, batchBody(List.of("AR-2612-11", "AR-2612-11"), "2027-01-20", "180.00"))))
                .isEqualTo("AR-0005");
        assertThat(code(post(BATCH, batchBody(List.of("AR-2612-11"), null, "90.00")))).isEqualTo("AR-0005");
        assertThat(code(post(BATCH, batchBody(List.of("AR-2612-11"), "2027-01-20", "0")))).isEqualTo("AR-0005");
        assertThat(code(post(BATCH, batchBody(List.of(), "2027-01-20", "90.00")))).isEqualTo("AR-0005");
        assertThat(code(post(BATCH, batchBody(List.of("AR-NOPE"), "2027-01-20", "90.00")))).isEqualTo("AR-0001");
        assertThat(receiptCount()).isZero();
        assertThat(batchCount()).isZero();
        assertThat(arState("AR-2612-11")).isEqualTo(1);
        assertThat(arState("AR-2612-12")).isEqualTo(1);
    }

    private void assertBatchSuccess() {
        String body = post(BATCH, batchBody(List.of("AR-2612-11", "AR-2612-12"), "2027-01-20", "100.00"));
        assertThat(code(body)).as(body).isEqualTo("OK");
        Map<String, Object> data = JsonPath.parse(body).read("$.data");
        assertThat(data).containsEntry("updated", 2).containsEntry("receivedOn", "2027-01-20")
                .containsEntry("transferAmount", "100.00").containsEntry("totalAmount", "100.00");
        assertThat(String.valueOf(data.get("batchId"))).isNotBlank();
        List<Map<String, Object>> receipts = (List<Map<String, Object>>) data.get("receipts");
        assertThat(receipts).hasSize(2);
        assertThat(receipts).extracting(r -> r.get("proj")).containsExactly("PRJ-BA", "PRJ-BB");
        assertThat(receipts).extracting(r -> r.get("amount")).containsExactly("90.00", "10.00");
        assertThat(receipts.get(0).get("batchId")).isEqualTo(receipts.get(1).get("batchId"));
        List<Map<String, Object>> ars = (List<Map<String, Object>>) data.get("receivables");
        assertThat(ars).hasSize(2);
        assertThat(ars).allSatisfy(r -> assertThat(r).containsEntry("state", "已回款")
                .containsEntry("gotAt", "2027-01-20"));
        assertBatchStorageAndFilters();
    }

    private void assertBatchStorageAndFilters() {
        assertThat(receiptCount()).isEqualTo(2);
        assertThat(jdbc.queryForObject("select sum(amount) from fin_receivable_receipt", java.math.BigDecimal.class))
                .isEqualByComparingTo("100");
        assertThat(jdbc.queryForMap("select transfer_amount::text as amount, receipt_count, received_on::text as on_ "
                + "from fin_receivable_receipt_batch"))
                .containsEntry("amount", "100.00").containsEntry("receipt_count", 2)
                .containsEntry("on_", "2027-01-20");
        assertThat(count("select count(*) from fin_receivable_receipt where project_id = 9101")).isEqualTo(1);
        assertThat(count("select count(*) from fin_receivable_receipt where project_id = 9102")).isEqualTo(1);
        assertThat(receiveLogCount("AR-2612-11")).isEqualTo(1);
        assertThat(receiveLogCount("AR-2612-12")).isEqualTo(1);
        assertThat(receiptTrailCount("AR-2612-11")).isEqualTo(1);
        assertThat(receiptTrailCount("AR-2612-12")).isEqualTo(1);
        assertThat(JsonPath.<List<Object>>read(get("/api/receipts?project=PRJ-BA"), "$.data.rows")).hasSize(1);
        assertThat(JsonPath.<List<Object>>read(get("/api/receipts?project=PRJ-BB"), "$.data.rows")).hasSize(1);
        assertThat(JsonPath.<List<Object>>read(get("/api/receipts?month=2027-01"), "$.data.rows")).hasSize(2);
        assertThat(code(post(BATCH, batchBody(List.of("AR-2612-11", "AR-2612-12"), "2027-01-21", "100.00"))))
                .isEqualTo("AR-0002");
        assertThat(receiptCount()).isEqualTo(2);
        assertThat(batchCount()).isEqualTo(1);
        assertThat(receiveLogCount("AR-2612-11")).isEqualTo(1);
        String other = post(BATCH, batchBody(List.of("AR-2612-14"), "2027-01-22", "20.00"));
        assertThat(code(other)).isEqualTo("OK");
        assertThat(JsonPath.parse(other).read("$.data.updated", Integer.class)).isEqualTo(1);
    }

    @Test
    void t06CrossProjectBatchReceiptAndBackfillLinkDoNotDoubleCount() {
        insertCust(9101, "T06客户");
        insertProject(9101, "PRJ-T06-A", "T06甲项目", 1, 9101L);
        insertProject(9102, "PRJ-T06-B", "T06乙项目", 1, 9101L);
        insertPeriod(9231, 9101, 9101, "2026-10", "2026-10-01", "2026-10-31", "30.00");
        insertPeriod(9232, 9101, 9101, "2026-11", "2026-11-01", "2026-11-30", "50.00");
        insertPeriod(9233, 9101, 9101, "2026-12", "2026-12-01", "2026-12-31", "10.00");
        insertPeriod(9234, 9102, 9101, "2026-11", "2026-11-01", "2026-11-30", "10.00");
        String invA = launch("PRJ-T06-A", "INV-T06-A", "2026-12-15", "80.00", List.of("9231", "9232"));
        String invB = launch("PRJ-T06-A", "INV-T06-B", "2026-12-18", "10.00", List.of("9233"));
        String invC = launch("PRJ-T06-B", "INV-T06-C", "2026-12-20", "10.00", null);
        List<String> arCodes = jdbc.queryForList("select code from fin_receivable order by id", String.class);
        assertThat(arCodes).hasSize(3);
        String body = post(BATCH, batchBody(arCodes, "2027-01-10", "100.00"));
        assertThat(code(body)).as(body).isEqualTo("OK");
        assertThat(receiptCount()).isEqualTo(3);
        assertThat(jdbc.queryForObject("select sum(amount) from fin_receivable_receipt where project_id = 9101",
                java.math.BigDecimal.class)).isEqualByComparingTo("90");
        assertThat(jdbc.queryForObject("select sum(amount) from fin_receivable_receipt where project_id = 9102",
                java.math.BigDecimal.class)).isEqualByComparingTo("10");
        assertThat(count("select count(*) from fin_invoice where pay_state = 1")).isEqualTo(3);
        assertThat(count("select count(*) from fin_invoice_settle_link where deleted = false")).isEqualTo(3);

        String linked = post(LINK, Map.of("id", invC, "settleIds", List.of("9234")));
        assertThat(code(linked)).as(linked).isEqualTo("OK");
        assertThat(receiptCount()).isEqualTo(3);
        assertThat(jdbc.queryForObject("select sum(amount) from fin_receivable_receipt",
                java.math.BigDecimal.class)).isEqualByComparingTo("100");
        assertThat(receiptTrailCount(arCodes.get(0))).isEqualTo(1);
        assertThat(count("select count(*) from fin_invoice_settle_link where deleted = false")).isEqualTo(4);
        Map<String, Object> invCView = invRow("INV-T06-C");
        assertThat(invCView).containsEntry("amount", "10.00").containsEntry("pay", "已收款")
                .containsEntry("linkStatus", "已关联").containsEntry("linkedAmount", "10.00");
        assertThat(invA).isNotBlank();
        assertThat(invB).isNotBlank();
    }

    private String launch(String proj, String no, String issuedOn, String amount, List<String> settleIds) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("customer", "9101");
        body.put("proj", proj);
        body.put("invoiceNo", no);
        body.put("issuedOn", issuedOn);
        body.put("type", "专票");
        body.put("tax", "6%");
        body.put("deduct", "全额抵扣");
        body.put("amount", amount);
        body.put("buyerName", "T06购方");
        body.put("sellerName", "T06开票主体");
        if (settleIds != null) {
            body.put("settleIds", settleIds);
        }
        String resp = post(LAUNCH, body);
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        return JsonPath.parse(resp).read("$.data.inv.id");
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
}
