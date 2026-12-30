package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** 历史结算更正与迁月验收帮助器 (ticket 07). */
@SuppressWarnings("unchecked")
abstract class SettleCustomerCorrectionTestSupport extends SettleCustomerFinanceTestSupport {

    protected static final String MOVE_URL = "/api/settle/customer-move-month";

    protected String saveDetailWithRemark(String session, String project, String month,
            String startOn, String endOn, List<Map<String, Object>> lines, Long recordId,
            String reason, String remark) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("project", project);
        body.put("month", month);
        body.put("startOn", startOn);
        body.put("endOn", endOn);
        body.put("lines", lines);
        if (recordId != null) {
            body.put("recordId", recordId);
            Integer version = customerVersion(recordId);
            if (version != null) {
                body.put("version", version);
            }
        }
        if (reason != null) {
            body.put("reason", reason);
        }
        if (remark != null) {
            body.put("remark", remark);
        }
        return postAs(session, SAVE_URL, body);
    }

    protected String movePeriod(String session, String project, Long recordId, String month,
            String reason) {
        return movePeriod(session, project, recordId, month, reason, customerVersion(recordId));
    }

    protected String movePeriod(String session, String project, Long recordId, String month,
            String reason, Integer version) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("project", project);
        body.put("recordId", recordId);
        body.put("month", month);
        if (reason != null) {
            body.put("reason", reason);
        }
        if (version != null) {
            body.put("version", version);
        }
        return postAs(session, MOVE_URL, body);
    }

    protected Map<String, Object> operatingPeriod(String session, String project, String month) {
        String body = getAs(session, "/api/operatingOverview?month=" + month);
        assertThat(code(body)).as(body).isEqualTo("OK");
        List<Map<String, Object>> rows = JsonPath.parse(body).read("$.data.rows", List.class);
        return rows.stream().filter(r -> project.equals(r.get("proj"))).findFirst()
                .map(r -> (Map<String, Object>) r.get("period")).orElse(null);
    }

    protected static List<Map<String, Object>> historyOf(Map<String, Object> period) {
        return (List<Map<String, Object>>) period.get("history");
    }

    protected static Map<String, Object> historyEntry(List<Map<String, Object>> history,
            String action) {
        return history.stream().filter(h -> action.equals(h.get("action"))).findFirst()
                .orElseThrow(() -> new AssertionError("缺更正历史 " + action));
    }

    protected static Map<String, Object> changeOf(Map<String, Object> historyRow, String field) {
        List<Map<String, Object>> changes = (List<Map<String, Object>>) historyRow.get("changes");
        return changes.stream().filter(c -> field.equals(c.get("field"))).findFirst()
                .orElseThrow(() -> new AssertionError("缺变更字段 " + field));
    }

    protected Map<String, String> invoiceFacts(String invId) {
        Map<String, Object> row = jdbc.queryForMap("select issued_on::text as issued_on, "
                + "amount_incl::text as amount_incl from fin_invoice where id = ?::bigint", invId);
        return Map.of("issued_on", String.valueOf(row.get("issued_on")),
                "amount_incl", String.valueOf(row.get("amount_incl")));
    }

    protected Map<String, String> receiptFacts(String invId) {
        Map<String, Object> row = jdbc.queryForMap("""
                select count(*)::text as cnt, max(r.received_on)::text as received_on,
                       max(r.amount)::text as amount, max(a.status)::text as ar_status
                from fin_receivable_receipt r
                join fin_receivable a on a.code = r.receivable_code
                where a.invoice_id = ?::bigint
                """, invId);
        return Map.of("cnt", String.valueOf(row.get("cnt")),
                "received_on", String.valueOf(row.get("received_on")),
                "amount", String.valueOf(row.get("amount")),
                "ar_status", String.valueOf(row.get("ar_status")));
    }
}
