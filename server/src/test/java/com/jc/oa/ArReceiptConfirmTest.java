package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.OaTime;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 单笔客户回款确认验收 (reconcile ticket 05): 按真实到账日而非操作当天登记,
 * 回款归入实际到账月并沿用应收单项目, 写入业务时间线 (业务发生日=实际到账日, 操作时间=确认时刻),
 * 重复确认拒绝且不产生第二次回款/留痕; 单独录入应收单可确认且手填票号不重复计入开票金额。
 */
@SuppressWarnings("unchecked")
class ArReceiptConfirmTest extends ArReceiptTestSupport {

    @AfterEach
    void unpinClock() {
        OaTime.pinForTest(null);
    }

    @Test
    void singleConfirmRecordsActualDateMonthProjectAndTimeline() {
        OaTime.pinForTest(LocalDateTime.of(2027, 2, 3, 9, 8, 7));
        insertCust(9101, "回款客户甲");
        insertProject(9101, "PRJ-RCPT-1", "回款项目一", 4, 9101L);
        insertReceivable(9301, "AR-2612-01", 9101, "回款客户甲", 9101L, "90.00", 1, "2026-12-31", null, null);

        assertThat(code(post("/api/ar/confirm-pay", confirmBody("AR-2612-01", null)))).isEqualTo("AR-0005");
        assertThat(receiptCount()).isZero();
        assertThat(arState("AR-2612-01")).isEqualTo(1);

        String body = post("/api/ar/confirm-pay", confirmBody("AR-2612-01", "2027-01-15"));
        assertThat(code(body)).isEqualTo("OK");
        Map<String, Object> ar = JsonPath.parse(body).read("$.data");
        assertThat(ar).containsEntry("state", "已回款").containsEntry("gotAt", "2027-01-15")
                .containsEntry("proj", "PRJ-RCPT-1");
        assertReceiptRowAndView();
        assertTimelineAndProject();
        assertThat(code(post("/api/ar/confirm-pay", confirmBody("AR-2612-01", "2027-01-16"))))
                .isEqualTo("AR-0002");
        assertThat(receiptCount()).isEqualTo(1);
        assertThat(receiveLogCount("AR-2612-01")).isEqualTo(1);
        assertThat(receiptTrailCount("AR-2612-01")).isEqualTo(1);
        assertThat(JsonPath.<List<Object>>read(get("/api/bizTimeline?docType=receipt&doc=AR-2612-01"),
                "$.data.rows")).hasSize(1);
    }

    private void assertReceiptRowAndView() {
        Map<String, Object> receipt = jdbc.queryForMap("select receivable_id, receivable_code, customer_id, "
                + "project_id, amount::text as amount, received_on::text as received_on, batch_id, source "
                + "from fin_receivable_receipt where receivable_code = 'AR-2612-01'");
        assertThat(receipt).containsEntry("receivable_code", "AR-2612-01")
                .containsEntry("customer_id", 9101L).containsEntry("project_id", 9101L)
                .containsEntry("amount", "90.00").containsEntry("received_on", "2027-01-15")
                .containsEntry("batch_id", null).containsEntry("source", "SINGLE");
        List<Map<String, Object>> rows = JsonPath.parse(get("/api/receipts?project=PRJ-RCPT-1"))
                .read("$.data.rows");
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0)).containsEntry("receivableId", "AR-2612-01")
                .containsEntry("customer", "9101").containsEntry("proj", "PRJ-RCPT-1")
                .containsEntry("amount", "90.00").containsEntry("receivedOn", "2027-01-15")
                .containsEntry("receivedMonth", "2027-01").containsEntry("batchId", "");
    }

    private void assertTimelineAndProject() {
        List<Map<String, Object>> tl = JsonPath.parse(
                get("/api/bizTimeline?docType=receipt&doc=AR-2612-01")).read("$.data.rows");
        assertThat(tl).hasSize(1);
        assertThat(tl.get(0)).containsEntry("kind", "STATUS_CHANGE").containsEntry("docType", "receipt")
                .containsEntry("docCode", "AR-2612-01").containsEntry("action", "CONFIRM")
                .containsEntry("occurredOn", "2027-01-15").containsEntry("operatedAt", "2027-02-03 09:08:07")
                .containsEntry("actorName", SMOKE_NAME).containsEntry("projectCode", "PRJ-RCPT-1");
        assertThat((Map<String, Object>) tl.get(0).get("status"))
                .containsEntry("fromStatus", "已录入").containsEntry("toStatus", "已回款");
        assertThat(jdbc.queryForObject("select status from prj_project where id = 9101", Integer.class))
                .isEqualTo(5);
    }

    @Test
    void manualEntryReceivableConfirmWorksAndHandwrittenInvoiceNoDoesNotCountInvoice() {
        insertCust(9101, "手工回款客户");
        insertProject(9101, "PRJ-RCPT-M", "手工回款项目", 1, 9101L);
        String created = post("/api/ar/manual-entry", Map.of("customer", "9101", "proj", "PRJ-RCPT-M",
                "amount", "120.50", "invoice", "HAND-发票-001", "due", "2027-01-10", "remark", "手工应收"));
        assertThat(code(created)).isEqualTo("OK");
        String arCode = JsonPath.parse(created).read("$.data.id");
        assertThat(JsonPath.parse(created).read("$.data.invoice", String.class)).isEqualTo("HAND-发票-001");
        assertThat(count("select count(*) from fin_invoice")).isZero();

        assertThat(code(post("/api/ar/confirm-pay", confirmBody(arCode, "not-a-date")))).isEqualTo("AR-0005");
        String paid = post("/api/ar/confirm-pay", confirmBody(arCode, "2027-02-05"));
        assertThat(code(paid)).isEqualTo("OK");
        assertThat(JsonPath.parse(paid).read("$.data.gotAt", String.class)).isEqualTo("2027-02-05");
        assertThat(receiptCount()).isEqualTo(1);
        assertThat(count("select count(*) from fin_invoice")).isZero();
        assertThat(JsonPath.<List<Object>>read(get("/api/invoices"), "$.data.rows")).isEmpty();

        List<Map<String, Object>> rows = JsonPath.parse(get("/api/receipts?receivable=" + arCode))
                .read("$.data.rows");
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0)).containsEntry("amount", "120.50").containsEntry("proj", "PRJ-RCPT-M")
                .containsEntry("receivedMonth", "2027-02");
        List<Map<String, Object>> tl = JsonPath.parse(
                get("/api/bizTimeline?docType=receipt&doc=" + arCode)).read("$.data.rows");
        assertThat(tl).hasSize(1);
        assertThat(tl.get(0)).containsEntry("occurredOn", "2027-02-05");
    }
}
