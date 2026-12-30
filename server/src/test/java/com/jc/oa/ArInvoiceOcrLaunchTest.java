package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 销项发票 OCR 校正登记验收 (reconcile ticket 04 / T05): 真实票号/票面日期/开票主体入账、
 * 同额应收单、原件+OCR原值+确认值+差异留库与重读、OCR 失败手填、防重复票号、跨客户项目拒绝、
 * 票面金额核对与单独录入应收不重复计开票。
 */
@SuppressWarnings("unchecked")
class ArInvoiceOcrLaunchTest extends ArTestSupport {

    private static final String LAUNCH = "/api/ar/invoice-launch";
    private static final String INVOICE_NO = "22312000000012345678";
    private static final String ISSUED_ON = "2026-11-15";

    @Test
    void ocrCorrectionPersistsSourceRawConfirmedDiffAndReadsBack() {
        insertCust(9101, "OCR开票客户");
        insertProject(9101, "PRJ-OCR1", "OCR开票项目", 3, 9101L);
        Map<String, Object> body = baseBody();
        body.put("ocrRaw", new LinkedHashMap<>(Map.of("invoiceNo", "22312000000099999999",
                "issuedOn", "2026-11-01", "amount", "105.00", "buyerName", "购方公司名称",
                "type", "专票", "tax", "6%")));
        body.put("attachment", Map.of("name", "发票原件.jpg", "size", 2048,
                "type", "image/jpeg", "path", "ar/202612/inv.jpg"));
        String resp = post(LAUNCH, body);
        assertThat(code(resp)).isEqualTo("OK");
        Map<String, Object> data = JsonPath.parse(resp).read("$.data", Map.class);
        assertSourceAndDiff((Map<String, Object>) data.get("inv"));
        assertReceivable((Map<String, Object>) data.get("ar"));
        assertReadbackAndTimeline();
    }

    private void assertSourceAndDiff(Map<String, Object> inv) {
        assertThat(inv).containsEntry("no", INVOICE_NO).containsEntry("date", ISSUED_ON)
                .containsEntry("type", "专票").containsEntry("tax", "6%")
                .containsEntry("amount", "106.00").containsEntry("amountExcl", "100.00")
                .containsEntry("taxAmount", "6.00")
                .containsEntry("buyerName", "购方公司名称").containsEntry("buyerTaxId", "91110000MA0000001A")
                .containsEntry("sellerName", "开票主体有限公司").containsEntry("sellerTaxId", "91110000MA0000002B")
                .containsEntry("linkStatus", "待关联结算").containsEntry("version", 1)
                .containsEntry("customer", "9101").containsEntry("proj", "PRJ-OCR1");
        assertThat(inv.get("id")).isNotNull();
        Map<String, Object> source = (Map<String, Object>) inv.get("source");
        List<Map<String, Object>> files = (List<Map<String, Object>>) source.get("attachments");
        assertThat(files).hasSize(1);
        assertThat(files.get(0)).containsEntry("name", "发票原件.jpg").containsEntry("path", "ar/202612/inv.jpg");
        assertThat((Map<String, Object>) source.get("ocrRaw"))
                .containsEntry("issuedOn", "2026-11-01").containsEntry("amount", "105.00");
        assertThat((Map<String, Object>) source.get("confirmed"))
                .containsEntry("invoiceNo", INVOICE_NO).containsEntry("issuedOn", ISSUED_ON)
                .containsEntry("amount", "106.00");
        Map<String, Object> diff = (Map<String, Object>) source.get("diff");
        assertThat((Map<String, Object>) diff.get("issuedOn"))
                .containsEntry("before", "2026-11-01").containsEntry("after", ISSUED_ON);
        assertThat((Map<String, Object>) diff.get("amount"))
                .containsEntry("before", "105.00").containsEntry("after", "106.00");
        assertThat((Map<String, Object>) diff.get("invoiceNo"))
                .containsEntry("before", "22312000000099999999").containsEntry("after", INVOICE_NO);
    }

    private static void assertReceivable(Map<String, Object> ar) {
        assertThat(ar).containsEntry("state", "已录入").containsEntry("invoice", INVOICE_NO)
                .containsEntry("proj", "PRJ-OCR1").containsEntry("amount", "106.00");
        assertThat(ar.get("id")).isNotNull();
    }

    private void assertReadbackAndTimeline() {
        Map<String, Object> row = invRow(INVOICE_NO);
        assertThat(row).containsEntry("sellerName", "开票主体有限公司")
                .containsEntry("linkStatus", "待关联结算");
        Map<String, Object> rereadSource = (Map<String, Object>) row.get("source");
        assertThat((Map<String, Object>) rereadSource.get("diff")).containsKey("issuedOn");
        List<Map<String, Object>> timeline = timeline("doc=" + INVOICE_NO);
        Map<String, Object> sourceRow = timeline.stream()
                .filter(r -> "SOURCE_DOC".equals(r.get("kind"))).findFirst().orElseThrow();
        assertThat(sourceRow).containsEntry("docType", "sales_invoice").containsEntry("occurredOn", ISSUED_ON);
        Map<String, Object> timelineSource = (Map<String, Object>) sourceRow.get("sourceDoc");
        assertThat((List<Map<String, Object>>) timelineSource.get("attachments"))
                .extracting(a -> a.get("path")).containsExactly("ar/202612/inv.jpg");
        assertThat((Map<String, Object>) timelineSource.get("confirmed")).containsEntry("amount", "106.00");
        assertThat((Map<String, Object>) timelineSource.get("diff")).containsKey("issuedOn");
    }

    @Test
    void ocrFailureStillAllowsManualEntryWithoutRawFields() {
        insertCust(9101, "OCR失败客户");
        insertProject(9101, "PRJ-OCR2", "OCR失败项目", 1, 9101L);
        // 识别失败 (路径/图片闸拒绝, 不触发外呼): 明确报错, 不阻断手工录入
        String ocr = post("/api/ar/invoice-ocr",
                Map.of("type", "sales-invoice", "path", "ar/202612/inv.pdf"));
        assertThat(code(ocr)).isEqualTo("OCR-0004");

        Map<String, Object> body = baseBody();
        body.put("proj", "PRJ-OCR2");
        body.put("invoiceNo", "22312000000012340002");
        body.put("attachment", Map.of("name", "手填原件.jpg", "size", 512,
                "type", "image/jpeg", "path", "ar/202612/manual.jpg"));
        String resp = post(LAUNCH, body);
        assertThat(code(resp)).isEqualTo("OK");
        Map<String, Object> inv = JsonPath.parse(resp).read("$.data.inv");
        assertThat(inv).containsEntry("no", "22312000000012340002").containsEntry("date", ISSUED_ON)
                .containsEntry("amount", "106.00");
        Map<String, Object> source = (Map<String, Object>) inv.get("source");
        assertThat((Map<String, Object>) source.get("ocrRaw")).isEmpty();
        assertThat((Map<String, Object>) source.get("confirmed")).containsEntry("invoiceNo", "22312000000012340002");
        assertThat((List<Map<String, Object>>) source.get("attachments")).hasSize(1);
    }

    @Test
    void duplicateInvoiceNoCrossCustomerAndAmountMismatchRejectedWithoutWrites() {
        insertCust(9101, "重复票客户");
        insertProject(9101, "PRJ-OCR3", "重复票项目", 1, 9101L);
        insertCust(9102, "另一客户");
        insertProject(9102, "PRJ-OCR3B", "另一客户项目", 1, 9102L);
        int arBefore = count("fin_receivable");

        Map<String, Object> ok = baseBody();
        ok.put("proj", "PRJ-OCR3");
        assertThat(code(post(LAUNCH, ok))).isEqualTo("OK");
        int invCount = count("fin_invoice");
        int arCount = count("fin_receivable");
        assertThat(arCount).isEqualTo(arBefore + 1);

        // 重复票号
        Map<String, Object> dupBody = baseBody();
        dupBody.put("proj", "PRJ-OCR3");
        String dup = post(LAUNCH, dupBody);
        assertThat(code(dup)).isEqualTo("AR-0007");
        assertThat(count("fin_invoice")).isEqualTo(invCount);
        assertThat(count("fin_receivable")).isEqualTo(arCount);

        // 跨客户选项目 (所选客户 9101, 项目属 9102)
        Map<String, Object> cross = baseBody();
        cross.put("proj", "PRJ-OCR3B");
        cross.put("invoiceNo", "22312000000012340003");
        assertThat(code(post(LAUNCH, cross))).isEqualTo("AR-0008");

        // 票面金额彼此不一致
        Map<String, Object> bad = baseBody();
        bad.put("proj", "PRJ-OCR3");
        bad.put("invoiceNo", "22312000000012340004");
        bad.put("amountExcl", "100.00");
        bad.put("taxAmount", "5.00");
        assertThat(code(post(LAUNCH, bad))).isEqualTo("AR-0014");

        assertThat(count("fin_invoice")).isEqualTo(invCount);
        assertThat(count("fin_receivable")).isEqualTo(arCount);
    }

    @Test
    void standaloneManualReceivableWithTypedInvoiceNoDoesNotCountAsInvoice() {
        insertCust(9101, "手工应收客户");
        insertProject(9101, "PRJ-OCR4", "手工应收项目", 1, 9101L);
        Map<String, Object> launch = baseBody();
        launch.put("proj", "PRJ-OCR4");
        assertThat(code(post(LAUNCH, launch))).isEqualTo("OK");
        int invCount = count("fin_invoice");

        String manual = post("/api/ar/manual-entry", Map.of("customer", "9101", "proj", "PRJ-OCR4",
                "amount", 106, "invoice", INVOICE_NO, "due", "2026-12-20"));
        assertThat(code(manual)).isEqualTo("OK");
        assertThat(count("fin_invoice")).isEqualTo(invCount);
        List<Map<String, Object>> rows = (List<Map<String, Object>>) rows("invoices");
        assertThat(rows.stream().filter(r -> INVOICE_NO.equals(r.get("no")))).hasSize(1);
    }

    private Map<String, Object> baseBody() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("customer", "9101");
        body.put("proj", "PRJ-OCR1");
        body.put("invoiceNo", INVOICE_NO);
        body.put("issuedOn", ISSUED_ON);
        body.put("type", "专票");
        body.put("tax", "6%");
        body.put("deduct", "全额抵扣");
        body.put("amount", "106.00");
        body.put("amountExcl", "100.00");
        body.put("taxAmount", "6.00");
        body.put("buyerName", "购方公司名称");
        body.put("buyerTaxId", "91110000MA0000001A");
        body.put("sellerName", "开票主体有限公司");
        body.put("sellerTaxId", "91110000MA0000002B");
        return body;
    }

    private List<Map<String, Object>> timeline(String query) {
        ResponseEntity<String> resp = rest.exchange("/api/bizTimeline?" + query, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(cookie)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        List<Map<String, Object>> rows = JsonPath.parse(resp.getBody()).read("$.data.rows", List.class);
        return rows == null ? List.of() : rows;
    }

    private int count(String table) {
        Integer n = jdbc.queryForObject("select count(*) from " + table, Integer.class);
        return n == null ? 0 : n;
    }
}
