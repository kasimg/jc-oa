package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 10 客户结算调价提示: 按客户计价行过滤调价历史 (只回该行, 区分首次报价与连续调价),
 * 补录/更正保留各行实际单价, 项目经理/无权角色不可读客户侧价格历史.
 */
@SuppressWarnings("unchecked")
@Tag("data-safety")
class PricingHistoryCustomerHintTest extends PricingChangeHistoryTestSupport {

    @Test
    void customerPricingItemFilterShowsOnlyItsRepeatedPriceChanges() {
        Quote a = createQuote("H1", 10, 2.5, "旧队列", "备注");
        Quote b = createQuote("H2", 20, 3, "旧队列", "备注");
        String biz = businessCookie();
        String base = "?project=" + a.projCode() + "&customerPricingId=" + a.cpId() + "&side=customer";
        assertThat(historyRows(biz, base + "&entryKind=price_change")).isEmpty();
        List<Map<String, Object>> snapshots = historyRows(biz, base + "&entryKind=customer_pricing");
        assertThat(snapshots).isNotEmpty().allSatisfy(r -> assertThat(r)
                .containsEntry("side", "customer")
                .containsEntry("customerPricingId", a.cpId())
                .containsEntry("arPrice", "10"));

        assertThat(code(updateQuote(a, 12, 2.5, "旧队列", "备注", "首次上调"))).isEqualTo("OK");
        assertThat(code(updateQuote(a, 15, 2.5, "旧队列", "备注", "二次上调"))).isEqualTo("OK");
        assertThat(code(updateQuote(b, 22, 3, "旧队列", "备注", "别项调价"))).isEqualTo("OK");
        List<Map<String, Object>> changes = historyRows(biz, base + "&entryKind=price_change");
        assertThat(changes).hasSize(2);
        assertThat(changes).allSatisfy(r -> {
            assertThat(r).containsEntry("customerPricingId", a.cpId())
                    .containsEntry("priceField", "ar_price")
                    .containsEntry("operatorName", SMOKE_NAME);
            assertThat(String.valueOf(r.get("effectiveAt"))).isNotBlank();
        });
        assertThat(changes).extracting(r -> r.get("priceBefore")).containsExactlyInAnyOrder("10", "12");
        assertThat(changes).extracting(r -> r.get("priceAfter")).containsExactlyInAnyOrder("12", "15");
        assertThat(changes).extracting(r -> r.get("changeReason"))
                .containsExactlyInAnyOrder("首次上调", "二次上调");

        List<Map<String, Object>> other = historyRows(biz,
                "?customerPricingId=" + b.cpId() + "&side=customer&entryKind=price_change");
        assertThat(other).hasSize(1)
                .allSatisfy(r -> assertThat(r).containsEntry("customerPricingId", b.cpId()));
        assertThat(historyRows(biz,
                "?customerPricingId=999999&side=customer&entryKind=price_change")).isEmpty();
    }

    @Test
    void firstQuoteFromEmptyPriceIsNotRecordedAsPriceChange() {
        Quote q = createQuote("H2", null, null, "队列", "备注");
        assertThat(code(updateQuote(q, 8, 1.5, "队列", "备注", null))).isEqualTo("OK");
        String biz = businessCookie();
        String base = "?project=" + q.projCode() + "&customerPricingId=" + q.cpId() + "&side=customer";
        assertThat(historyRows(biz, base + "&entryKind=price_change")).isEmpty();
        List<Map<String, Object>> snapshots = historyRows(biz, base + "&entryKind=customer_pricing");
        Map<String, Object> missingOld = snapshots.stream()
                .filter(r -> "".equals(r.get("arPrice"))).findFirst().orElseThrow();
        assertThat((List<String>) missingOld.get("missing")).contains("ar_price");
        assertThat(snapshots).extracting(r -> r.get("arPrice")).contains("", "8");
    }

    @Test
    void backfillAndCorrectionKeepChosenPricesWhileHistoryStaysFiltered() {
        Quote q = createQuote("H3", 10, 2.5, "队列", "备注");
        assertThat(code(updateQuote(q, 12, 2.5, "队列", "备注", "上调至12"))).isEqualTo("OK");
        assertThat(code(updateQuote(q, 15, 2.5, "队列", "备注", "上调至15"))).isEqualTo("OK");
        String biz = businessCookie();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("project", q.projCode());
        body.put("month", "2026-11");
        body.put("startOn", "2026-11-01");
        body.put("endOn", "2026-11-30");
        Map<String, Object> oldLine = customerLine(q.cpId(), 100, 10);
        oldLine.put("remark", "补录旧价批次");
        Map<String, Object> newLine = customerLine(q.cpId(), 50, 15);
        newLine.put("remark", "当月新价批次");
        body.put("lines", List.of(oldLine, newLine));
        String saved = saveCustomerPeriod(biz, body);
        assertThat(code(saved)).as(saved).isEqualTo("OK");
        Map<String, Object> savedData = dataOf(saved);
        assertThat(savedData).containsEntry("total", "1750.00");
        Map<String, Object> period = periodsOf(savedData).get(0);
        List<Map<String, Object>> lines = periodLinesOf(period);
        assertThat(lines).hasSize(2).extracting(l -> l.get("ar")).containsExactly("10", "15");
        assertCorrectionKeepsChosenPrices(q, biz, period, lines);
        String base = "?project=" + q.projCode() + "&customerPricingId=" + q.cpId()
                + "&side=customer&entryKind=price_change";
        assertThat(historyRows(biz, base)).hasSize(2);
        assertThat(code(updateQuote(q, 18, 2.5, "队列", "备注", "上调至18"))).isEqualTo("OK");
        Map<String, Object> reread = monthView(biz, q.projCode(), "2026-11");
        assertThat(periodLinesOf(periodsOf(reread).get(0))).extracting(l -> l.get("ar"))
                .containsExactly("10", "15");
        assertThat(historyRows(biz, base)).hasSize(3);
    }

    private void assertCorrectionKeepsChosenPrices(Quote q, String biz, Map<String, Object> period,
            List<Map<String, Object>> lines) {
        Map<String, Object> correctedFirst = customerLine(q.cpId(), 120, 10);
        correctedFirst.put("id", lines.get(0).get("id"));
        correctedFirst.put("remark", "补录旧价批次更正");
        Map<String, Object> second = customerLine(q.cpId(), 50, 15);
        second.put("id", lines.get(1).get("id"));
        second.put("remark", "当月新价批次");
        Map<String, Object> correctedBody = new LinkedHashMap<>();
        correctedBody.put("project", q.projCode());
        correctedBody.put("month", "2026-11");
        correctedBody.put("startOn", "2026-11-01");
        correctedBody.put("endOn", "2026-11-30");
        correctedBody.put("lines", List.of(correctedFirst, second));
        correctedBody.put("recordId", idOf(period));
        correctedBody.put("reason", "补录旧价批次数量更正");
        String corrected = saveCustomerPeriod(biz, correctedBody);
        assertThat(code(corrected)).as(corrected).isEqualTo("OK");
        Map<String, Object> after = monthView(biz, q.projCode(), "2026-11");
        assertThat(after).containsEntry("total", "1950.00");
        List<Map<String, Object>> afterLines = periodLinesOf(periodsOf(after).get(0));
        assertThat(afterLines).hasSize(2).extracting(l -> l.get("ar")).containsExactly("10", "15");
        assertThat(afterLines).extracting(l -> l.get("qty")).containsExactly("120", "50");
    }

    @Test
    void itemHistoryFilterRespectsRoleAndCustomerSideRules() {
        Quote q = createQuote("H4", 10, 2.5, "队列", "备注");
        assertThat(code(updateQuote(q, 12, 2.5, "队列", "备注", "上调"))).isEqualTo("OK");
        String biz = businessCookie();
        String base = "?project=" + q.projCode() + "&customerPricingId=" + q.cpId()
                + "&entryKind=price_change";
        List<Map<String, Object>> bizRows = historyRows(biz, base + "&side=customer");
        assertThat(bizRows).hasSize(1).allSatisfy(r -> assertThat(r)
                .containsEntry("priceBefore", "10").containsEntry("priceAfter", "12"));
        String pm = pmMineCookie();
        assertThat(historyRows(pm, base + "&side=customer")).isEmpty();
        List<Map<String, Object>> pmRows = historyRows(pm, base);
        assertThat(pmRows).allSatisfy(r -> assertThat(r).containsEntry("side", "execution"));
        assertThat(pmRows).noneMatch(r -> "ar_price".equals(r.get("priceField"))
                || "10".equals(r.get("priceBefore")) || "12".equals(r.get("priceAfter")));
        assertThat(historyData(supplierPricingCookie(), base + "&side=customer").get("rows"))
                .as("供应商整键不发").isNull();
        for (String session : List.of(employeePricingCookie(), hrPricingCookie())) {
            assertThat(historyRows(session, base + "&side=customer")).as("旧 denyBases 基线: base=employee/hr 整键不发").isNull();
        }
    }

    private Map<String, Object> monthView(String session, String code, String month) {
        String body = getAs(session, "/api/settleCustomer?project=" + code + "&month=" + month);
        assertThat(code(body)).as(body).isEqualTo("OK");
        return JsonPath.parse(body).read("$.data.rows", Map.class);
    }

    private static List<Map<String, Object>> periodsOf(Map<String, Object> data) {
        return (List<Map<String, Object>>) data.get("periods");
    }

    private static List<Map<String, Object>> periodLinesOf(Map<String, Object> period) {
        return (List<Map<String, Object>>) period.get("lines");
    }

    private static Long idOf(Map<String, Object> period) {
        return Long.valueOf(String.valueOf(period.get("id")));
    }
}
