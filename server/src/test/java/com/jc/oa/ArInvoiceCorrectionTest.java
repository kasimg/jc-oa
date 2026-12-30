package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 保存后改票验收 (reconcile ticket 04 / T08/T16): 未回款更正金额同步应收单; 已回款更正保留真实到账日
 * 与到账金额且差异可查; 关键字段更正无原因拒绝且不改数据不留成功痕迹; 有原因完整前后值入时间线;
 * 有结算关联禁止改项目/客户; 改票号沿用防重复校验。
 */
@SuppressWarnings("unchecked")
class ArInvoiceCorrectionTest extends ArTestSupport {

    private static final String LAUNCH = "/api/ar/invoice-launch";
    private static final String UPDATE = "/api/ar/invoice-update";
    private static final String LINK = "/api/ar/invoice-link";

    @BeforeEach
    void cleanPeriods() {
        jdbc.update("delete from settle_customer where id = 9231");
    }

    @Test
    void unpaidCorrectionSyncsReceivableAndPaidCorrectionKeepsReceiptFacts() {
        insertCust(9101, "改票客户");
        insertProject(9101, "PRJ-CORR1", "改票项目一", 1, 9101L);
        String launched = post(LAUNCH, body("PRJ-CORR1", "INV-CORR-1", "2026-11-10", "100.00"));
        assertThat(code(launched)).isEqualTo("OK");
        Map<String, Object> launchData = JsonPath.parse(launched).read("$.data");
        String invId = (String) ((Map<String, Object>) launchData.get("inv")).get("id");
        String arId = (String) ((Map<String, Object>) launchData.get("ar")).get("id");
        assertUnpaidCorrectionSyncsReceivable(invId, arId);
        assertPaidCorrectionKeepsReceiptFacts(invId, arId);
    }

    private void assertUnpaidCorrectionSyncsReceivable(String invId, String arId) {
        String noReason = post(UPDATE, Map.of("id", invId, "amount", "120.00"));
        assertThat(code(noReason)).isEqualTo("AR-0013");
        assertThat(invoiceAmount(invId)).isEqualTo("100.00");
        assertThat(receivableAmount(arId)).isEqualTo("100.00");
        assertThat(invoiceVersion(invId)).isEqualTo(1);
        assertThat(changeRows("INV-CORR-1")).isEmpty();

        String upd = post(UPDATE, Map.of("id", invId, "amount", "120.00", "reason", "金额录错更正"));
        assertThat(code(upd)).as(upd).isEqualTo("OK");
        Map<String, Object> inv = JsonPath.parse(upd).read("$.data");
        assertThat(inv).containsEntry("amount", "120.00").containsEntry("amountExcl", "113.21")
                .containsEntry("taxAmount", "6.79").containsEntry("version", 2).containsEntry("pay", "未收款");
        assertThat(receivableAmount(arId)).isEqualTo("120.00");
        List<Map<String, Object>> changes = changeRows("INV-CORR-1");
        assertThat(changes).hasSize(1);
        assertThat(changes.get(0)).containsEntry("kind", "FIELD_CHANGE").containsEntry("docType", "sales_invoice")
                .containsEntry("docCode", "INV-CORR-1").containsEntry("docVersion", 2)
                .containsEntry("occurredOn", "2026-11-10").containsEntry("action", "CORRECT")
                .containsEntry("reason", "金额录错更正").containsEntry("actorName", SMOKE_NAME);
        Map<String, Map<String, Object>> diff = changesOf(changes.get(0));
        assertThat(diff.get("amount")).containsEntry("before", "100.00").containsEntry("after", "120.00");
        assertThat(diff.get("amountExcl")).containsEntry("before", "94.34").containsEntry("after", "113.21");
        assertThat(diff.get("taxAmount")).containsEntry("before", "5.66").containsEntry("after", "6.79");
    }

    private void assertPaidCorrectionKeepsReceiptFacts(String invId, String arId) {
        String paid = post("/api/ar/confirm-pay",
                Map.of("id", arId, "receivedOn", "2026-11-20"));
        assertThat(code(paid)).isEqualTo("OK");
        Map<String, Object> ar = JsonPath.parse(paid).read("$.data");
        String receivedOn = (String) ar.get("gotAt");
        assertThat(ar).containsEntry("state", "已回款");
        assertThat(receivedOn).isEqualTo("2026-11-20");
        Map<String, Object> paidInv = invRow("INV-CORR-1");
        assertThat(paidInv).containsEntry("pay", "已收款").containsEntry("receivableState", "已回款")
                .containsEntry("receivedOn", receivedOn).containsEntry("receivableAmount", "120.00")
                .containsEntry("receiptDiff", "0.00");

        String upd2 = post(UPDATE, Map.of("id", invId, "amount", "130.00", "reason", "客户复核后调增"));
        assertThat(code(upd2)).as(upd2).isEqualTo("OK");
        Map<String, Object> inv2 = JsonPath.parse(upd2).read("$.data");
        assertThat(inv2).containsEntry("amount", "130.00").containsEntry("version", 3)
                .containsEntry("pay", "已收款").containsEntry("receivableAmount", "120.00")
                .containsEntry("receivedOn", receivedOn).containsEntry("receiptDiff", "-10.00");
        assertThat(receivableAmount(arId)).isEqualTo("120.00");
        assertThat(jdbc.queryForObject("select status from fin_receivable where code = ?",
                Integer.class, arId)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select received_on::text from fin_receivable where code = ?",
                String.class, arId)).isEqualTo(receivedOn);
        List<Map<String, Object>> all = changeRows("INV-CORR-1");
        assertThat(all).hasSize(2);
        assertThat(all.get(0)).containsEntry("docVersion", 3).containsEntry("reason", "客户复核后调增");
        assertThat(changesOf(all.get(0)).get("amount"))
                .containsEntry("before", "120.00").containsEntry("after", "130.00");
        assertThat(all.get(1)).containsEntry("docVersion", 2);
    }

    @Test
    void keyFieldCorrectionsRequireReasonAndRespectLinksAndDuplicateNo() {
        insertCust(9101, "关键字段客户");
        insertProject(9101, "PRJ-CORR2", "关键字段项目一", 1, 9101L);
        insertProject(9102, "PRJ-CORR2B", "关键字段项目二", 1, 9101L);
        String invId = launchId("PRJ-CORR2", "INV-CORR-K1", "2026-11-10");
        String invOther = launchId("PRJ-CORR2", "INV-CORR-K2", "2026-11-11");
        assertDateAndProjectCorrection(invId);
        assertDuplicateAndLinkedProjectBlocked(invId, invOther);
    }

    private void assertDateAndProjectCorrection(String invId) {
        assertThat(code(post(UPDATE, Map.of("id", invId, "issuedOn", "2026-10-01")))).isEqualTo("AR-0013");
        String dateUpd = post(UPDATE, Map.of("id", invId, "issuedOn", "2026-10-01", "reason", "票面日期录错"));
        assertThat(code(dateUpd)).as(dateUpd).isEqualTo("OK");
        assertThat(JsonPath.parse(dateUpd).read("$.data", Map.class)).containsEntry("date", "2026-10-01");
        assertThat(changesOf(changeRows("INV-CORR-K1").get(0)).get("issuedOn"))
                .containsEntry("before", "2026-11-10").containsEntry("after", "2026-10-01");
        assertThat(code(post(UPDATE, Map.of("id", invId, "proj", "PRJ-CORR2B")))).isEqualTo("AR-0013");
        String projUpd = post(UPDATE, Map.of("id", invId, "proj", "PRJ-CORR2B", "reason", "项目归属更正"));
        assertThat(code(projUpd)).as(projUpd).isEqualTo("OK");
        assertThat(JsonPath.parse(projUpd).read("$.data", Map.class)).containsEntry("proj", "PRJ-CORR2B");
        assertThat(changesOf(changeRows("INV-CORR-K1").get(0)).get("project"))
                .containsEntry("before", "PRJ-CORR2").containsEntry("after", "PRJ-CORR2B");
        Map<String, Object> ar = arRow(jdbc.queryForObject(
                "select code from fin_receivable where invoice_id = ?::bigint", String.class, invId));
        assertThat(ar).containsEntry("proj", "PRJ-CORR2B");
    }

    private void assertDuplicateAndLinkedProjectBlocked(String invId, String invOther) {
        assertThat(code(post(UPDATE, Map.of("id", invId, "invoiceNo", "INV-CORR-K2", "reason", "改票号"))))
                .isEqualTo("AR-0007");
        assertThat(invRow("INV-CORR-K1")).isNotNull();
        assertThat(invRow("INV-CORR-K2")).isNotNull();
        assertThat(code(post(UPDATE, Map.of("id", invId, "proj", "PRJ-CORR2", "reason", "恢复项目"))))
                .isEqualTo("OK");
        jdbc.update("""
                insert into settle_customer (id, project_id, period, start_on, end_on, amount_total,
                    snapshot_customer_id, version, source, created_by, created_at, updated_by, updated_at)
                OVERRIDING SYSTEM VALUE values (9231, 9101, '2026-10', DATE '2026-10-01', DATE '2026-10-31',
                    100.00, 9101, 1, 'CURRENT', ?, now(), ?, now())
                """, smokeUserId, smokeUserId);
        assertThat(code(post(LINK, Map.of("id", invId, "settleIds", List.of("9231"))))).isEqualTo("OK");
        assertThat(code(post(UPDATE, Map.of("id", invId, "proj", "PRJ-CORR2B", "reason", "带关联改项目"))))
                .isEqualTo("AR-0012");
        assertThat(invRow("INV-CORR-K1")).containsEntry("proj", "PRJ-CORR2");
        assertThat(invOther).isNotBlank();
    }

    private String launchId(String proj, String no, String issuedOn) {
        String resp = post(LAUNCH, body(proj, no, issuedOn, "100.00"));
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        return JsonPath.parse(resp).read("$.data.inv.id", String.class);
    }

    private Map<String, Object> body(String proj, String no, String issuedOn, String amount) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("customer", "9101");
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
        return body;
    }

    private List<Map<String, Object>> changeRows(String invoiceNo) {
        return ((List<Map<String, Object>>) JsonPath.parse(
                get("/api/bizTimeline?docType=sales_invoice&doc=" + invoiceNo + "&event=FIELD_CHANGE"))
                .read("$.data.rows", List.class));
    }

    private static Map<String, Map<String, Object>> changesOf(Map<String, Object> row) {
        Map<String, Map<String, Object>> out = new LinkedHashMap<>();
        for (Map<String, Object> ch : (List<Map<String, Object>>) row.get("changes")) {
            Map<String, Object> pair = new LinkedHashMap<>();
            pair.put("before", ch.get("before"));
            pair.put("after", ch.get("after"));
            out.put(String.valueOf(ch.get("field")), pair);
        }
        return out;
    }

    private String invoiceAmount(String id) {
        return jdbc.queryForObject("select amount_incl::text from fin_invoice where id = ?::bigint",
                String.class, id);
    }

    private int invoiceVersion(String id) {
        Integer v = jdbc.queryForObject("select version from fin_invoice where id = ?::bigint",
                Integer.class, id);
        return v == null ? 1 : v;
    }

    private String receivableAmount(String code) {
        return jdbc.queryForObject("select amount::text from fin_receivable where code = ?", String.class, code);
    }
}
