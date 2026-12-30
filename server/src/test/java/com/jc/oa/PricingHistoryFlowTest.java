package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 历史计价台账主链 (ticket 06): 询报价 → 立项 → 承接单价/执行参考价变动 → 历史快照与调价留痕;
 * 缺失归属明确标缺, 调价不改写旧账; 筛选与追溯可用.
 */
@SuppressWarnings("unchecked")
class PricingHistoryFlowTest extends PricingHistoryChainTestSupport {

    @Test
    void inquiryQuoteHarvestPriceChangeMissingAndIdempotency() {
        long custId = insertPricingCustomer("PH-C1", "甲方客户一", "数据标注");
        String biz = businessCookie();
        String inquiry = postAs(biz, "/api/inquiry/save", inquiryBody(custId, null, null));
        assertThat(code(inquiry)).isEqualTo("OK");
        String inquiryId = String.valueOf(dataOf(inquiry).get("id"));
        String inqCode = "INQ-" + inquiryId;
        assertInquirySnapshot(biz, inqCode, inquiryId);
        assertInquiryPriceChange(biz, custId, inquiryId, inqCode);
        assertInquiryRepeatIdempotent(biz, custId, inquiryId);
        assertLostInquiryRetained(biz, custId);
    }

    private void assertInquirySnapshot(String biz, String inqCode, String inquiryId) {
        String query = "?entryKind=inquiry_quote&condition=" + "人员资质";
        Map<String, Object> inqRow = findOne(historyRows(biz, query), "sourceDocCode", inqCode);
        assertThat(inqRow).containsEntry("side", "customer").containsEntry("sideText", "客户侧")
                .containsEntry("entryKindText", "询报价").containsEntry("projectCode", "")
                .containsEntry("dataType", "语音转写").containsEntry("unit", "小时")
                .containsEntry("queue", "Q-01").containsEntry("arPrice", "12.5")
                .containsEntry("customerAmount", "1250.00").containsEntry("sourceDocId", inquiryId)
                .containsEntry("sourceDocKind", "inquiry_quote").containsEntry("sourceVersion", 1);
        assertThat((List<Map<String, Object>>) inqRow.get("conditions"))
                .extracting(c -> c.get("name") + "=" + c.get("value"))
                .containsExactly("人员资质=3年以上经验", "采集环境=安静室内");
        assertThat((List<String>) inqRow.get("missing")).contains("project", "ownership");
    }

    private void assertInquiryPriceChange(String biz, long custId, String inquiryId, String inqCode) {
        String edited = postAs(biz, "/api/inquiry/save", inquiryBody(custId, null,
                Map.of("id", inquiryId, "quotePrice", "13.50", "reason", "客户追加要求")));
        assertThat(code(edited)).isEqualTo("OK");
        List<Map<String, Object>> allInq = historyRows(biz, "?entryKind=inquiry_quote");
        assertThat(allInq.stream().filter(r -> inqCode.equals(r.get("sourceDocCode"))).count()).isEqualTo(2);
        assertThat(allInq.stream().filter(r -> inqCode.equals(r.get("sourceDocCode"))
                && Integer.valueOf(2).equals(r.get("sourceVersion"))).findFirst().orElseThrow())
                .containsEntry("arPrice", "13.5");
        assertThat(allInq.stream().filter(r -> inqCode.equals(r.get("sourceDocCode"))
                && Integer.valueOf(1).equals(r.get("sourceVersion"))).findFirst().orElseThrow())
                .containsEntry("arPrice", "12.5");
        Map<String, Object> change = findOne(historyRows(biz, "?entryKind=price_change"), "sourceDocCode", inqCode);
        assertThat(change).containsEntry("side", "customer").containsEntry("priceField", "ar_price")
                .containsEntry("priceBefore", "12.5").containsEntry("priceAfter", "13.5")
                .containsEntry("operatorName", BIZ_NICK).containsEntry("changeReason", "客户追加要求");
        assertThat(String.valueOf(change.get("effectiveAt"))).isNotBlank();
    }

    private void assertInquiryRepeatIdempotent(String biz, long custId, String inquiryId) {
        int before = historyRows(biz, "?entryKind=inquiry_quote").size()
                + historyRows(biz, "?entryKind=price_change").size();
        String repeat = postAs(biz, "/api/inquiry/save", inquiryBody(custId, null,
                Map.of("id", inquiryId, "quotePrice", "13.50", "reason", "客户追加要求")));
        assertThat(code(repeat)).isEqualTo("OK");
        int after = historyRows(biz, "?entryKind=inquiry_quote").size()
                + historyRows(biz, "?entryKind=price_change").size();
        assertThat(after).isEqualTo(before);
    }

    private void assertLostInquiryRetained(String biz, long custId) {
        String created = postAs(biz, "/api/inquiry/save",
                inquiryBody(custId, null, Map.of("quotePrice", "8.80", "quoteAmount", "880.00")));
        String id = String.valueOf(dataOf(created).get("id"));
        String lost = postAs(biz, "/api/inquiry/lost", Map.of("id", id, "reason", "报价过高暂缓"));
        assertThat(code(lost)).isEqualTo("OK");
        Map<String, Object> row = findOne(historyRows(biz, "?entryKind=inquiry_quote"), "sourceDocCode",
                "INQ-" + id);
        assertThat(row).containsEntry("arPrice", "8.8").containsEntry("customerAmount", "880.00");
        assertThat((Map<String, Object>) row.get("snapshot")).containsEntry("lostReason", "报价过高暂缓");
    }

    @Test
    void projectPricingLinesAndReferencePriceChangesKeepHistory() {
        long custId = insertPricingCustomer("PH-C2", "甲方客户二", "数据标注");
        String stageName = "计价环节" + suffix();
        String stage = createStage(stageName, List.of("标注"));
        String projectName = "台账工程" + suffix();
        String created = createFlatProject(projectName, custId, List.of(stage),
                List.of(row(stage, "语音转写", "条", "加急", 10, 100, 12, "链路备注",
                        List.of(stagePrice("标注", 2.5, 0)))));
        assertThat(code(created)).as(created).isEqualTo("OK");
        String projCode = read(created, "$.data.id", String.class);
        String cpId = read(created, "$.data.pricingRows[0].id", String.class);
        String detailId = read(created, "$.data.pricingRows[0].stages[0].comboId", String.class);
        String biz = businessCookie();
        assertProjectPricingHarvested(biz, projCode, cpId, detailId, stageName);
        updateAndAssertPriceChanges(biz, custId, stage, projectName, projCode, cpId, detailId);
        assertHistoryFilters(biz, projCode, custId);
    }

    private void assertProjectPricingHarvested(String biz, String projCode, String cpId, String detailId,
            String stageName) {
        Map<String, Object> pricingRow = findOne(historyRows(biz, "?entryKind=customer_pricing&project=" + projCode),
                "customerPricingId", cpId);
        assertThat(pricingRow).containsEntry("side", "customer").containsEntry("entryKindText", "承接报价")
                .containsEntry("projectCode", projCode).containsEntry("arPrice", "10")
                .containsEntry("estQty", "100").containsEntry("dataType", "语音转写")
                .containsEntry("unit", "条").containsEntry("queue", "加急").containsEntry("rawNote", "链路备注")
                .containsEntry("customerName", "甲方客户二").containsEntry("industry", "数据标注")
                .containsEntry("owner", BIZ_NICK).containsEntry("pm", PH_PM_NICK)
                .containsEntry("stage", stageName)
                .containsEntry("sourceDocKind", "project_pricing").containsEntry("sourceDocCode", projCode);
        Map<String, Object> detailRow = findOne(historyRows(biz, "?entryKind=execution_detail&project=" + projCode),
                "executionDetailId", detailId);
        assertThat(detailRow).containsEntry("side", "execution").containsEntry("entryKindText", "执行计价明细")
                .containsEntry("customerPricingId", cpId).containsEntry("execRefPrice", "2.5")
                .containsEntry("dataType", "语音转写").containsEntry("unit", "条")
                .containsEntry("queue", "加急").containsEntry("rawNote", "链路备注")
                .containsEntry("projectCode", projCode).containsEntry("owner", PH_PM_NICK);
    }

    private void updateAndAssertPriceChanges(String biz, long custId, String stage, String projectName,
            String projCode, String cpId, String detailId) {
        String updated = updateFlatProject(projCode, projectName, custId, List.of(stage),
                List.of(row(stage, "语音转写", "条", "加急", 12, 150, 12, "链路备注",
                        List.of(stagePrice("标注", 3, 0)))), "客户议价上调");
        assertThat(code(updated)).as(updated).isEqualTo("OK");
        List<Map<String, Object>> allPricing = historyRows(biz, "?entryKind=customer_pricing&project=" + projCode)
                .stream().filter(r -> cpId.equals(r.get("customerPricingId"))).toList();
        assertThat(allPricing).extracting(r -> r.get("arPrice")).contains("10", "12");
        Map<String, Object> arChange = historyRows(biz,
                "?entryKind=price_change&project=" + projCode + "&side=customer").stream()
                .filter(r -> "ar_price".equals(r.get("priceField"))).findFirst().orElseThrow();
        assertThat(arChange).containsEntry("priceBefore", "10").containsEntry("priceAfter", "12")
                .containsEntry("customerPricingId", cpId).containsEntry("operatorName", SMOKE_NAME)
                .containsEntry("changeReason", "客户议价上调");
        Map<String, Object> apChange = historyRows(biz,
                "?entryKind=price_change&project=" + projCode + "&side=execution").stream()
                .filter(r -> "exec_ref_price".equals(r.get("priceField"))).findFirst().orElseThrow();
        assertThat(apChange).containsEntry("priceBefore", "2.5").containsEntry("priceAfter", "3")
                .containsEntry("executionDetailId", detailId);
        List<Map<String, Object>> details = historyRows(biz, "?entryKind=execution_detail&project=" + projCode)
                .stream().filter(r -> detailId.equals(r.get("executionDetailId"))).toList();
        assertThat(details).extracting(r -> r.get("execRefPrice")).contains("2.5", "3");
    }

    private void assertHistoryFilters(String biz, String projCode, long custId) {
        assertThat(code(postAs(biz, "/api/inquiry/save", inquiryBody(custId, null, null)))).isEqualTo("OK");
        List<Map<String, Object>> byDate = historyRows(biz, "?from=2026-12-01&to=2026-12-01&unit=小时");
        assertThat(byDate).extracting(r -> r.get("entryKind")).containsOnly("inquiry_quote");
        assertThat(historyRows(biz, "?project=" + projCode + "&dataType=语音转写&unit=条")).isNotEmpty();
        assertThat(historyRows(biz, "?condition=安静室内")).extracting(r -> r.get("entryKind"))
                .contains("inquiry_quote");
        assertThat(historyRows(biz, "?customer=甲方客户二&supplier=无此供应商")).isEmpty();
    }

    @Test
    void linkedInquiryCarriesProjectAttributionWithoutFillingOldRows() {
        long custId = insertPricingCustomer("PH-C3", "甲方客户三", "采集");
        String biz = businessCookie();
        String inquiry = postAs(biz, "/api/inquiry/save", inquiryBody(custId, null, null));
        String inquiryId = String.valueOf(dataOf(inquiry).get("id"));
        String stage = createStage("计价环节" + suffix(), List.of("标注"));
        String created = createFlatProject("台账工程" + suffix(), custId, List.of(stage),
                List.of(row(stage, "语音转写", "条", "加急", 10, 100, 12, null,
                        List.of(stagePrice("标注", 2.5, 0)))));
        String projCode = read(created, "$.data.id", String.class);
        String linked = postAs(biz, "/api/inquiry/link", Map.of("id", inquiryId, "projectCode", projCode));
        assertThat(code(linked)).isEqualTo("OK");
        List<Map<String, Object>> rows = historyRows(biz, "?entryKind=inquiry_quote").stream()
                .filter(r -> ("INQ-" + inquiryId).equals(r.get("sourceDocCode"))).toList();
        assertThat(rows).hasSize(2);
        Map<String, Object> latest = rows.stream()
                .filter(r -> Integer.valueOf(2).equals(r.get("sourceVersion"))).findFirst().orElseThrow();
        assertThat(latest).containsEntry("projectCode", projCode).containsEntry("customerName", "甲方客户三")
                .containsEntry("industry", "采集").containsEntry("owner", BIZ_NICK);
        assertThat((List<String>) latest.get("missing")).doesNotContain("project", "ownership");
        Map<String, Object> old = rows.stream()
                .filter(r -> Integer.valueOf(1).equals(r.get("sourceVersion"))).findFirst().orElseThrow();
        assertThat(old).containsEntry("projectCode", "");
        assertThat((List<String>) old.get("missing")).contains("project", "ownership");
    }

    private static Map<String, Object> findOne(List<Map<String, Object>> rows, String field, Object value) {
        return rows.stream().filter(r -> String.valueOf(value).equals(String.valueOf(r.get(field))))
                .findFirst().orElseThrow(() -> new AssertionError("缺行 " + field + "=" + value + " rows=" + rows));
    }

    private static String suffix() {
        return Long.toString(System.nanoTime(), 36);
    }
}
