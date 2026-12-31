package com.jc.oa;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 01 计价修改与调价历史: 首次报价免原因、已有报价调价必填原因且失败无半次变更、
 * 队列/备注独立修改留痕、双侧台账可回查、调价不改写客户结算实际单价、角色与项目读写范围.
 */
@SuppressWarnings("unchecked")
@Tag("data-safety")
class PricingChangeHistoryTest extends PricingChangeHistoryTestSupport {

    private static final String OTHER_PM = "调价其他PM";
    private static final String PM_USER = "pc_pm";
    private static final String STAGE = "语音转写";

    private record ScopeFixture(String projA, String projB, String stageAId, String stageB,
            long custId, String detailB, String supCode, String pm, String biz) {
    }

    @Test
    void pricingChangesRequireReasonAndRecordBothSides() {
        Quote q = createQuote("A", 10, 2.5, "旧队列", "旧备注");
        assertPriceChangeRejected(q);
        assertQueueRemarkChanges(q);
        assertReasonedPriceChange(q);
    }

    private void assertPriceChangeRejected(Quote q) {
        assertThat(code(updateQuote(q, 12, 3, "旧队列", "旧备注", null))).isEqualTo("PRJ-0078");
        assertThat(code(updateQuote(q, 12, 3, "旧队列", "旧备注", "   "))).isEqualTo("PRJ-0078");
        assertThat((BigDecimal) projectPricingRow(q.pid()).get("ar_price")).isEqualByComparingTo("10");
        assertThat(projectExecAp(q.pid())).isEqualByComparingTo("2.5");
        assertThat(historyRows(cookie, "?entryKind=price_change&project=" + q.projCode())).isEmpty();
    }

    private void assertQueueRemarkChanges(Quote q) {
        String noReason = updateQuote(q, 10, 2.5, "新队列", "新备注", null);
        assertThat(code(noReason)).as(noReason).isEqualTo("OK");
        Map<String, Object> row = projectPricingRow(q.pid());
        assertThat(row).containsEntry("queue", "新队列").containsEntry("remark", "新备注");
        assertThat((BigDecimal) row.get("ar_price")).isEqualByComparingTo("10");
        List<Map<String, Object>> snapshots = historyRows(cookie,
                "?entryKind=customer_pricing&project=" + q.projCode()).stream()
                .filter(r -> q.cpId().equals(r.get("customerPricingId"))).toList();
        assertThat(snapshots).extracting(r -> r.get("rawNote")).contains("旧备注", "新备注");
        assertThat(snapshots).extracting(r -> r.get("queue")).contains("旧队列", "新队列");
        assertThat(snapshots).allSatisfy(r -> assertThat(r).containsEntry("operatorName", SMOKE_NAME));
        Map<String, Object> customerNew = snapshots.stream()
                .filter(r -> "新备注".equals(r.get("rawNote"))).findFirst().orElseThrow();
        assertThat((Map<String, Object>) customerNew.get("snapshot"))
                .containsEntry("queue", "新队列").containsEntry("remark", "新备注")
                .containsEntry("previousQueue", "旧队列").containsEntry("previousRemark", "旧备注");
        Map<String, Object> detailNew = historyRows(cookie,
                "?entryKind=execution_detail&project=" + q.projCode()).stream()
                .filter(r -> q.detailId().equals(r.get("executionDetailId"))
                        && "新备注".equals(r.get("rawNote"))).findFirst().orElseThrow();
        assertThat((Map<String, Object>) detailNew.get("snapshot"))
                .containsEntry("queue", "新队列").containsEntry("remark", "新备注")
                .containsEntry("previousQueue", "旧队列").containsEntry("previousRemark", "旧备注");
        assertThat(historyRows(cookie, "?entryKind=price_change&project=" + q.projCode())).isEmpty();
        String withReason = updateQuote(q, 10, 2.5, "最终队列", "最终备注", "调整队列与备注");
        assertThat(code(withReason)).as(withReason).isEqualTo("OK");
        Map<String, Object> snapReason = historyRows(cookie,
                "?entryKind=customer_pricing&project=" + q.projCode()).stream()
                .filter(r -> q.cpId().equals(r.get("customerPricingId"))
                        && "最终备注".equals(r.get("rawNote"))).findFirst().orElseThrow();
        assertThat(snapReason).containsEntry("changeReason", "调整队列与备注")
                .containsEntry("operatorName", SMOKE_NAME);
    }

    private void assertReasonedPriceChange(Quote q) {
        String priced = updateQuote(q, 12, 3, "最终队列", "最终备注", "客户议价上调");
        assertThat(code(priced)).as(priced).isEqualTo("OK");
        Map<String, Object> arChange = priceChange(q.projCode(), "customer", "ar_price");
        assertThat(arChange).containsEntry("priceBefore", "10").containsEntry("priceAfter", "12")
                .containsEntry("changeReason", "客户议价上调").containsEntry("operatorName", SMOKE_NAME);
        assertThat(String.valueOf(arChange.get("effectiveAt"))).isNotBlank();
        Map<String, Object> apChange = priceChange(q.projCode(), "execution", "exec_ref_price");
        assertThat(apChange).containsEntry("priceBefore", "2.5").containsEntry("priceAfter", "3")
                .containsEntry("changeReason", "客户议价上调").containsEntry("operatorName", SMOKE_NAME);
        assertThat(String.valueOf(apChange.get("effectiveAt"))).isNotBlank();
    }

    @Test
    void firstTimePriceEntryNeedsNoReasonAndMissingOldPriceStaysUnknown() {
        Quote q = createQuote("B", null, null, "队列", "备注");
        String filled = updateQuote(q, 8, 1.5, "队列", "备注", null);
        assertThat(code(filled)).as(filled).isEqualTo("OK");
        assertThat((BigDecimal) projectPricingRow(q.pid()).get("ar_price")).isEqualByComparingTo("8");
        assertThat(projectExecAp(q.pid())).isEqualByComparingTo("1.5");
        List<Map<String, Object>> snaps = historyRows(cookie,
                "?entryKind=customer_pricing&project=" + q.projCode()).stream()
                .filter(r -> q.cpId().equals(r.get("customerPricingId"))).toList();
        assertThat(snaps).extracting(r -> r.get("arPrice")).contains("", "8");
        Map<String, Object> missingOld = snaps.stream().filter(r -> "".equals(r.get("arPrice")))
                .findFirst().orElseThrow();
        assertThat((List<String>) missingOld.get("missing")).contains("ar_price");
        assertThat(historyRows(cookie, "?entryKind=price_change&project=" + q.projCode())).isEmpty();
    }

    @Test
    void supplierReferenceAndRangeChangesRequireReasonAndRecordHistory() {
        Quote q = createQuote("C", 10, 2.5, "队列", "备注");
        long supId = insertPortalSupplier("调价供应商" + q.projCode());
        String supCode = "S-" + supId;
        assertThat(code(addSupplier(q, supCode, "2"))).isEqualTo("OK");
        assertSupplierFlatPricing(q, supId, supCode);
        assertRangeAddAndEdit(q, supCode);
        assertRangeDelete(q, supId, supCode);
    }

    private void assertSupplierFlatPricing(Quote q, long supId, String supCode) {
        assertThat(code(pricingSave(q, supCode, "2.5", null))).isEqualTo("PRJ-0078");
        assertThat(supplierAp(q.pid(), supId)).isEqualByComparingTo("2");
        assertThat(historyRows(cookie, "?entryKind=price_change&project=" + q.projCode()
                + "&side=execution")).isEmpty();
        assertThat(code(pricingSave(q, supCode, "2.5", "  "))).isEqualTo("PRJ-0078");
        String saved = pricingSave(q, supCode, "2.5", "供应商议价上调");
        assertThat(code(saved)).as(saved).isEqualTo("OK");
        assertThat(supplierAp(q.pid(), supId)).isEqualByComparingTo("2.5");
        Map<String, Object> flatChange = historyRows(cookie, "?entryKind=price_change&project="
                + q.projCode() + "&side=execution").stream()
                .filter(r -> "exec_ref_price".equals(r.get("priceField"))
                        && "2.5".equals(r.get("priceAfter"))).findFirst().orElseThrow();
        assertThat(flatChange).containsEntry("priceBefore", "2")
                .containsEntry("changeReason", "供应商议价上调")
                .containsEntry("supplierId", String.valueOf(supId));
    }

    private void assertRangeAddAndEdit(Quote q, String supCode) {
        long supId = Long.parseLong(supCode.substring(2));
        assertThat(code(rangeSave(q, supCode, "2.8", null, "", null))).isEqualTo("PRJ-0078");
        assertThat(supplierRanges(q.pid(), supId)).isEmpty();
        // 仅保留区间备注（如默认「起始价格」）不填独立调价原因一律拒绝且不落半次变更
        assertThat(code(rangeSave(q, supCode, "2.8", null, "起始价格", null))).isEqualTo("PRJ-0078");
        assertThat(supplierRanges(q.pid(), supId)).isEmpty();
        String saved = rangeSave(q, supCode, "2.8", null, "补充区间备注", "补充区间报价");
        assertThat(code(saved)).as(saved).isEqualTo("OK");
        List<Map<String, Object>> ranges = supplierRanges(q.pid(), supId);
        assertThat(ranges).hasSize(1);
        assertThat(ranges.get(0)).containsEntry("note", "补充区间备注");
        assertThat(new BigDecimal(String.valueOf(ranges.get(0).get("ap")))).isEqualByComparingTo("2.8");
        assertThat(historyRows(cookie, "?entryKind=supplier_reference&project=" + q.projCode()).stream()
                .filter(r -> "2.8".equals(r.get("execRefPrice"))).findFirst().orElseThrow())
                .containsEntry("priceBasis", "补充区间备注")
                .containsEntry("changeReason", "补充区间报价");
        assertThat(code(rangeSave(q, supCode, "3", 0, "二次备注", null))).isEqualTo("PRJ-0078");
        ranges = supplierRanges(q.pid(), supId);
        assertThat(ranges).hasSize(1);
        assertThat(ranges.get(0)).containsEntry("note", "补充区间备注");
        assertThat(new BigDecimal(String.valueOf(ranges.get(0).get("ap")))).isEqualByComparingTo("2.8");
        String edit = rangeSave(q, supCode, "3", 0, "二次区间备注", "二次调价");
        assertThat(code(edit)).as(edit).isEqualTo("OK");
        assertThat(supplierRanges(q.pid(), supId).get(0)).containsEntry("note", "二次区间备注");
        Map<String, Object> change = historyRows(cookie, "?entryKind=price_change&project="
                + q.projCode() + "&side=execution").stream()
                .filter(r -> "2.8".equals(r.get("priceBefore"))).findFirst().orElseThrow();
        assertThat(change).containsEntry("priceAfter", "3")
                .containsEntry("changeReason", "二次调价").containsEntry("operatorName", SMOKE_NAME);
    }

    private void assertRangeDelete(Quote q, long supId, String supCode) {
        assertThat(code(rangeDel(q, supCode, 0, null))).isEqualTo("PRJ-0078");
        assertThat(supplierRanges(q.pid(), supId)).hasSize(1);
        String deleted = rangeDel(q, supCode, 0, "取消区间报价");
        assertThat(code(deleted)).as(deleted).isEqualTo("OK");
        assertThat(supplierRanges(q.pid(), supId)).isEmpty();
        Map<String, Object> change = historyRows(cookie, "?entryKind=price_change&project="
                + q.projCode() + "&side=execution").stream()
                .filter(r -> "3".equals(r.get("priceBefore")) && "".equals(r.get("priceAfter")))
                .findFirst().orElseThrow();
        assertThat(change).containsEntry("changeReason", "取消区间报价");
    }

    @Test
    void priceChangeDoesNotRewriteSavedCustomerSettlementActualPrices() {
        Quote q = createQuote("D", 10, 2.5, "队列", "备注");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("project", q.projCode());
        body.put("month", "2026-11");
        body.put("startOn", "2026-11-01");
        body.put("endOn", "2026-11-30");
        body.put("lines", List.of(customerLine(q.cpId(), 100, null)));
        String saved = saveCustomerPeriod(cookie, body);
        assertThat(code(saved)).as(saved).isEqualTo("OK");
        String periodId = periodIdOf(saved);
        String updated = updateQuote(q, 12, 3, "队列", "备注", "客户议价上调");
        assertThat(code(updated)).as(updated).isEqualTo("OK");
        Map<String, Object> line = jdbc.queryForMap("""
                select ar_price, qty, final_amount from settle_customer_line
                 where customer_id = ? and deleted = false order by id limit 1
                """, Long.valueOf(periodId));
        assertThat((BigDecimal) line.get("ar_price")).isEqualByComparingTo("10");
        assertThat((BigDecimal) line.get("final_amount")).isEqualByComparingTo("1000.00");
        String view = getAs(cookie, "/api/settleCustomer?project=" + q.projCode() + "&month=2026-11");
        assertThat(view).contains("\"ar\":\"10\"").contains("\"total\":\"1000.00\"");
        assertThat(historyRows(cookie, "?entryKind=price_change&project=" + q.projCode()
                + "&side=customer")).isNotEmpty();
    }

    @Test
    void pricingWritesAndHistoryRespectProjectAndRoleScope() {
        ScopeFixture f = seedScopeFixture();
        Map<String, Object> bBody = scopeBody(f.projB(), "范围工程B", OTHER_PM, f.custId(), f.stageB(),
                "Q-B2", 20, 4);
        assertThat(code(postAs(f.pm(), "/api/project/update", bBody))).isEqualTo("PRJ-0001");
        assertScopeDenied(f);
        assertScopeOwnWrites(f);
        assertScopeHistory(f);
    }

    private ScopeFixture seedScopeFixture() {
        String sfx = Long.toString(System.nanoTime(), 36);
        long custId = insertPricingCustomer("PC-S-" + sfx, "范围客户" + sfx, "数据标注");
        String stageA = createStage("范围环节A" + sfx, List.of("标注"));
        String stageB = createStage("范围环节B" + sfx, List.of("标注"));
        String createdA = createFlatProjectAs("范围工程A" + sfx, custId, List.of(stageA),
                List.of(detailRow(stageA, STAGE, "条", "Q-A", 10, 100, 2, "备注A", "标注",
                        List.of(detail("语音转写", "条", "Q-A", "备注A", 2.5, 0)))), PH_PM_NICK, PH_BIZ_NICK);
        String createdB = createFlatProjectAs("范围工程B" + sfx, custId, List.of(stageB),
                List.of(detailRow(stageB, STAGE, "条", "Q-B", 20, 100, 2, "备注B", "标注",
                        List.of(detail("语音转写", "条", "Q-B", "备注B", 4, 0)))), OTHER_PM, PH_BIZ_NICK);
        assertThat(code(createdA)).isEqualTo("OK");
        assertThat(code(createdB)).isEqualTo("OK");
        String projA = read(createdA, "$.data.id", String.class);
        String projB = read(createdB, "$.data.id", String.class);
        String detailB = read(createdB, "$.data.pricingRows[0].stages[0].details[0].id", String.class);
        long supId = insertPortalSupplier("范围供应商" + sfx);
        String supCode = "S-" + supId;
        assertThat(code(post("/api/project/party-add", Map.of("id", projB, "sup", supCode,
                "items", List.of(detailItem(new Quote(projB, "", detailB, stageB, custId, 0), "4"))))))
                .isEqualTo("OK");
        ensureUser(PM_USER, PH_PM_NICK, PW);
        String pm = scopedRoleSession(PM_USER, PH_PM_NICK, "pc_pm_rl", "pm", 5,
                "[\"menu:pricingHistory\",\"page:pricingHistory\",\"page:project\",\"act:project.stages\","
                        + "\"act:project.price\",\"act:project.party\",\"act:project.tab.pm\"]");
        return new ScopeFixture(projA, projB, stageA, stageB, custId, detailB, supCode, pm, businessCookie());
    }

    private void assertScopeDenied(ScopeFixture f) {
        assertThat(code(postAs(f.pm(), "/api/project/pricing-save", Map.of("id", f.projB(),
                "sup", f.supCode(), "reason", "越权调价", "items", List.of(Map.of("comboId", f.detailB(),
                        "type", STAGE, "unit", "条", "stage", "标注", "ap", "5")))))).isEqualTo("PRJ-0001");
        Map<String, Object> combo = Map.of("comboId", f.detailB(), "type", STAGE, "unit", "条", "stage", "标注");
        assertThat(code(postAs(f.pm(), "/api/project/range-save", Map.of("id", f.projB(), "sup", f.supCode(),
                "combo", combo, "range", rangeBody("5", "2026-01-01", "2099-12-31", "越权"),
                "reason", "越权")))).isEqualTo("PRJ-0001");
        assertThat(code(postAs(f.pm(), "/api/project/range-del", Map.of("id", f.projB(), "sup", f.supCode(),
                "combo", combo, "idx", 0, "reason", "越权")))).isEqualTo("PRJ-0001");
    }

    private void assertScopeOwnWrites(ScopeFixture f) {
        Map<String, Object> aBody = scopeBody(f.projA(), "范围工程A", PH_PM_NICK, f.custId(), f.stageAId(),
                "Q-A2", 10, 2.5);
        assertThat(code(postAs(f.pm(), "/api/project/update", aBody))).as("项目经理可改自己项目队列").isEqualTo("OK");
        aBody = scopeBody(f.projA(), "范围工程A", PH_PM_NICK, f.custId(), f.stageAId(), "Q-A2", 12, 3);
        aBody.put("reason", "项目经理调价");
        String priced = postAs(f.pm(), "/api/project/update", aBody);
        assertThat(code(priced)).as(priced).isEqualTo("OK");
    }

    private static Map<String, Object> scopeBody(String projCode, String name, String pm, long custId,
            String stageId, String queue, Object ar, Object ap) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", projCode);
        body.put("name", name);
        body.put("pm", pm);
        body.put("bizOwners", List.of(PH_BIZ_NICK));
        body.put("started", "2026-09-01");
        body.put("customer", String.valueOf(custId));
        body.put("customerStages", List.of(stageId));
        body.put("pricingRows", List.of(detailRow(stageId, STAGE, "条", queue, ar, 100, 2, "备注",
                "标注", List.of(detail("语音转写", "条", queue, "备注", ap, 0)))));
        return body;
    }

    private void assertScopeHistory(ScopeFixture f) {
        List<Map<String, Object>> allPm = (List<Map<String, Object>>) historyData(f.pm(), "").get("rows");
        assertThat(allPm).isNotEmpty().allSatisfy(r -> {
            assertThat(r).containsEntry("side", "execution");
            assertThat(r).doesNotContainKeys("arPrice", "customerName");
        });
        List<Map<String, Object>> pmRows = historyRows(f.pm(), "?project=" + f.projA());
        assertThat(pmRows).isNotEmpty().allSatisfy(r -> assertThat(r).containsEntry("side", "execution"));
        assertThat(pmRows).noneMatch(r -> "ar_price".equals(r.get("priceField")));
        assertThat((List<Map<String, Object>>) historyData(f.pm(), "?side=customer").get("rows")).isEmpty();
        assertThat(historyRows(f.pm(), "?project=" + f.projB())).isEmpty();
        List<Map<String, Object>> bizRows = historyRows(f.biz(), "?project=" + f.projA());
        assertThat(bizRows).anySatisfy(r -> assertThat(r).containsEntry("side", "customer")
                .containsEntry("changeReason", "项目经理调价"));
    }
}
