package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 跨月对账异常与待办中心集成测试夹具 (reconcile ticket 10):
 * 复用月度台账夹具 (项目/客户/结算期/发票/回款/供应商申请/结算单) 并清理对账差异表;
 * 提供异常列表/详情读口帮助器与带约定回款日的开票帮手。
 */
@SuppressWarnings("unchecked")
abstract class ReconcileExceptionTestSupport extends ReconcileLedgerTestSupport {

    protected static final String EXCEPTIONS = "/api/reconcileExceptions";
    protected static final String EXCEPTION_DETAIL = "/api/reconcileExceptionDetail";

    @BeforeEach
    void cleanReconTables() {
        cleanTables("recon_invoice_diff_event", "recon_invoice_diff");
        resetSequence("recon_invoice_diff");
        resetSequence("recon_invoice_diff_event");
    }

    /** 保存/更正一笔客户结算期 (单行 qty), 返回清算期 id */
    protected Long savePeriodQty(String session, String code, String month, String startOn,
            String endOn, Object qty) {
        return savePeriodQty(session, code, month, startOn, endOn, qty, null, null);
    }

    protected Long savePeriodQty(String session, String code, String month, String startOn,
            String endOn, Object qty, Long recordId, String reason) {
        String body = savePeriod(session, code, month, startOn, endOn, lineOf(qty), recordId,
                null, reason);
        assertThat(code(body)).as(body).isEqualTo("OK");
        Map<String, Object> view = dataOf(body);
        List<Map<String, Object>> periods = periodsOf(view);
        return idOf(periodByStart(periods, startOn));
    }

    /** 开票 (可带约定回款日与关联结算期), 返回 {inv, ar} 数据 */
    protected Map<String, Object> launchInv(String session, String proj, String invoiceNo,
            String issuedOn, String amount, String dueOn, List<String> settleIds) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("customer", CUSTOMER_ID);
        body.put("proj", proj);
        body.put("invoiceNo", invoiceNo);
        body.put("issuedOn", issuedOn);
        body.put("type", "专票");
        body.put("tax", "6%");
        body.put("deduct", "全额抵扣");
        body.put("amount", amount);
        body.put("buyerName", "对账客户");
        body.put("buyerTaxId", "91110000MA0000001A");
        body.put("sellerName", "开票主体有限公司");
        body.put("sellerTaxId", "91110000MA0000002B");
        if (dueOn != null) {
            body.put("dueOn", dueOn);
        }
        if (settleIds != null && !settleIds.isEmpty()) {
            body.put("settleIds", settleIds);
        }
        String out = postAs(session, "/api/ar/invoice-launch", body);
        assertThat(code(out)).as(out).isEqualTo("OK");
        return dataOf(out);
    }

    protected List<Map<String, Object>> exceptionRows(String session, String query) {
        String path = EXCEPTIONS + (query == null || query.isEmpty() ? "" : "?" + query);
        String body = getAs(session, path);
        assertThat(code(body)).as(body).isEqualTo("OK");
        Object rows = JsonPath.parse(body).read("$.data.rows");
        return rows == null ? null : (List<Map<String, Object>>) rows;
    }

    protected Map<String, Object> exceptionRow(String session, String query, String category,
            String docNo) {
        List<Map<String, Object>> rows = exceptionRows(session, query);
        assertThat(rows).as("rows for " + query).isNotNull();
        return rows.stream()
                .filter(r -> category.equals(r.get("category")) && docNo.equals(r.get("docNo")))
                .findFirst()
                .orElseThrow(() -> new AssertionError("缺异常行 " + category + "/" + docNo
                        + " got " + rows));
    }

    protected Map<String, Object> detailOfKey(String session, String key, String query) {
        String path = EXCEPTION_DETAIL + "?key=" + key
                + (query == null || query.isEmpty() ? "" : "&" + query);
        String body = getAs(session, path);
        assertThat(code(body)).as(body).isEqualTo("OK");
        List<Map<String, Object>> rows = JsonPath.parse(body).read("$.data.rows", List.class);
        return rows == null || rows.isEmpty() ? null : rows.get(0);
    }

    protected ResponseEntity<String> rawPost(String session, String path, Object body) {
        return rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), String.class);
    }

    protected static String keyOf(Map<String, Object> row) {
        return String.valueOf(row.get("key"));
    }
}
