package com.jc.oa;

import java.util.List;
import java.util.Map;
import com.jc.oa.common.base.OaTime;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 历史计价台账结算自动沉淀 (ticket 06): 客户结算明细/含税总额与更正、执行结算提交/审批/结算、
 * 未提前舍入精度与人工覆盖、供应商时段参考价调价留痕、旧记录缺失标记不回填现价.
 */
@SuppressWarnings("unchecked")
class PricingHistorySettlementTest extends PricingHistoryChainTestSupport {

    private record Scenario(String projCode, String cpId, String detailId, String biz, String supCode,
            long supId, String supName) {
    }

    @Test
    void customerSettlementDetailCorrectionAndGrossHarvest() {
        Scenario sc = seedScenario();
        String periodId = saveDetail(sc, 1000, null, null);
        assertCustomerDetail(sc, periodId, 1, "5.50");
        String correctedId = saveDetail(sc, 2000, periodId, "客户追加分钟数");
        assertThat(correctedId).isEqualTo(periodId);
        List<Map<String, Object>> detailRows = historyRows(sc.biz(),
                "?entryKind=customer_settlement&project=" + sc.projCode()).stream()
                .filter(r -> ("CS-" + periodId).equals(r.get("sourceDocCode"))).toList();
        assertThat(detailRows).hasSize(2);
        assertThat(detailRows).extracting(r -> r.get("customerAmount")).containsExactlyInAnyOrder("5.50", "11.00");
        assertThat(detailRows).extracting(r -> r.get("sourceVersion")).containsExactlyInAnyOrder(1, 2);
        String grossId = saveGross(sc, "1000.00", "2026-12-08", "2026-12-31", null, null);
        assertGross(sc, grossId);
        String grossCorrected = saveGross(sc, "900.00", "2026-12-08", "2026-12-31", grossId, "客户复核调整");
        assertThat(grossCorrected).isEqualTo(grossId);
        List<Map<String, Object>> grossRows = historyRows(sc.biz(),
                "?entryKind=customer_settlement_gross&project=" + sc.projCode()).stream()
                .filter(r -> ("CS-" + grossId).equals(r.get("sourceDocCode"))).toList();
        assertThat(grossRows).hasSize(2);
        assertThat(grossRows).extracting(r -> r.get("customerAmount")).containsExactlyInAnyOrder("1000.00", "900.00");
        assertThat(grossRows).extracting(r -> r.get("sourceVersion")).containsExactlyInAnyOrder(1, 2);
    }

    @Test
    void customerSettlementRecordsEachSplitLineTraceably() {
        Scenario sc = seedScenario();
        Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("project", sc.projCode());
        body.put("month", "2026-12");
        body.put("startOn", "2026-12-01");
        body.put("endOn", "2026-12-07");
        body.put("lines", List.of(customerLine(sc.cpId(), 300, 10), customerLine(sc.cpId(), 500, 12)));
        String response = saveCustomerPeriod(sc.biz(), body);
        String periodId = periodIdOf(response);
        List<Map<String, Object>> periodLines = (List<Map<String, Object>>) periodsOf(dataOf(response))
                .stream().findFirst().map(p -> p.get("lines")).orElse(List.of());
        assertThat(periodLines).hasSize(2);
        List<String> lineRefs = periodLines.stream().map(l -> "csl:" + l.get("id")).toList();
        List<Map<String, Object>> rows = historyRows(sc.biz(),
                "?entryKind=customer_settlement&project=" + sc.projCode()).stream()
                .filter(r -> ("CS-" + periodId).equals(r.get("sourceDocCode"))).toList();
        assertThat(rows).hasSize(2);
        assertThat(rows).extracting(r -> r.get("sourceLineRef"))
                .containsExactlyInAnyOrderElementsOf(lineRefs);
        assertThat(rows).extracting(r -> r.get("customerAmount"))
                .containsExactlyInAnyOrder("3000.00", "6000.00");
        assertThat(rows).extracting(r -> r.get("arPrice")).containsExactlyInAnyOrder("10", "12");
        assertThat(rows).extracting(r -> r.get("qty")).containsExactlyInAnyOrder("300", "500");
        assertThat(rows).extracting(r -> r.get("customerPricingId")).containsOnly(sc.cpId());
        assertThat(rows).extracting(r -> r.get("sourceVersion")).containsOnly(1);
    }

    private static List<Map<String, Object>> periodsOf(Map<String, Object> data) {
        return (List<Map<String, Object>>) data.get("periods");
    }

    private Scenario seedScenario() {
        String sfx = Long.toString(System.nanoTime(), 36);
        long custId = insertPricingCustomer("PH-S-" + sfx, "甲方" + sfx, "数据标注");
        ensureUser("ph_pm", PH_PM_NICK, PW);
        String biz = businessCookie();
        String stageName = "结算环节" + sfx;
        String stageId = createStage(stageName, List.of("标注"));
        String created = createFlatProject("台账工程" + sfx, custId, List.of(stageId),
                List.of(detailRow(stageId, "内容审核", "分钟", "Q-C", "0.0055", 1000, 2, "客户备注", "标注",
                        List.of(detail("语音转写", "条", "Q-S", "执行备注", "0.335", 0),
                                detail("语音转写", "帧", "Q-F", "帧备注", "0.2", 0)))));
        assertThat(code(created)).as(created).isEqualTo("OK");
        String projCode = read(created, "$.data.id", String.class);
        String cpId = read(created, "$.data.pricingRows[0].id", String.class);
        String detailId = read(created, "$.data.pricingRows[0].stages[0].details[0].id", String.class);
        String supName = "历史计价供应商甲" + sfx;
        long supId = insertPortalSupplier(supName);
        String supCode = "S-" + supId;
        String mounted = post("/api/project/party-add", Map.of("id", projCode, "sup", supCode,
                "items", List.of(
                        Map.of("comboId", detailId, "type", "语音转写", "unit", "条", "stage", "标注", "ap", "0.335"),
                        Map.of("comboId", read(created, "$.data.pricingRows[0].stages[0].details[1].id", String.class),
                                "type", "语音转写", "unit", "帧", "stage", "标注", "ap", "0.2"))));
        assertThat(code(mounted)).as(mounted).isEqualTo("OK");
        OaTime.pinForTest(java.time.LocalDateTime.of(2026, 12, 5, 10, 0));
        return new Scenario(projCode, cpId, detailId, biz, supCode, supId, supName);
    }

    private String saveDetail(Scenario sc, Object qty, String recordId, String reason) {
        Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("project", sc.projCode());
        body.put("month", "2026-12");
        body.put("startOn", "2026-12-01");
        body.put("endOn", "2026-12-07");
        body.put("lines", List.of(customerLine(sc.cpId(), qty, null)));
        if (recordId != null) {
            body.put("recordId", Long.valueOf(recordId));
        }
        if (reason != null) {
            body.put("reason", reason);
        }
        String response = saveCustomerPeriod(sc.biz(), body);
        return periodIdOf(response);
    }

    private String saveGross(Scenario sc, String total, String startOn, String endOn, String recordId,
            String reason) {
        Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("project", sc.projCode());
        body.put("month", "2026-11");
        body.put("startOn", startOn);
        body.put("endOn", endOn);
        body.put("mode", "gross");
        body.put("grossTotal", total);
        body.put("lines", List.of(customerLine(sc.cpId(), 999, "9.99")));
        if (recordId != null) {
            body.put("recordId", Long.valueOf(recordId));
        }
        if (reason != null) {
            body.put("reason", reason);
        }
        String response = saveCustomerPeriod(sc.biz(), body);
        assertThat(code(response)).as(response).isEqualTo("OK");
        List<Map<String, Object>> periods = (List<Map<String, Object>>) dataOf(response).get("periods");
        return periods.stream().filter(p -> startOn.equals(p.get("startOn")))
                .map(p -> String.valueOf(p.get("id"))).findFirst().orElseThrow();
    }

    private void assertCustomerDetail(Scenario sc, String periodId, int version, String amount) {
        Map<String, Object> row = historyRows(sc.biz(), "?entryKind=customer_settlement&project=" + sc.projCode())
                .stream().filter(r -> ("CS-" + periodId).equals(r.get("sourceDocCode"))
                        && Integer.valueOf(version).equals(r.get("sourceVersion"))).findFirst().orElseThrow();
        assertThat(row).containsEntry("side", "customer").containsEntry("entryKindText", "客户结算")
                .containsEntry("arPrice", "0.0055").containsEntry("qty", "1000")
                .containsEntry("customerAmount", amount).containsEntry("customerPricingId", sc.cpId())
                .containsEntry("period", "2026-12").containsEntry("applicableFrom", "2026-12-01")
                .containsEntry("applicableTo", "2026-12-07").containsEntry("dataType", "内容审核")
                .containsEntry("unit", "分钟").containsEntry("queue", "Q-C").containsEntry("rawNote", "客户备注")
                .containsEntry("sourceDocKind", "customer_settlement").containsEntry("sourceDocId", periodId)
                .containsEntry("operatorName", BIZ_NICK);
        assertThat((Map<String, Object>) row.get("calcBasis")).containsEntry("ruleVersion", "MONEY_RULE_V1");
    }

    private void assertGross(Scenario sc, String grossId) {
        Map<String, Object> row = historyRows(sc.biz(),
                "?entryKind=customer_settlement_gross&project=" + sc.projCode())
                .stream().filter(r -> ("CS-" + grossId).equals(r.get("sourceDocCode"))).findFirst().orElseThrow();
        assertThat(row).containsEntry("side", "customer").containsEntry("customerAmount", "1000.00")
                .containsEntry("arPrice", "").containsEntry("qty", "")
                .containsEntry("period", "2026-11").containsEntry("applicableFrom", "2026-12-08")
                .containsEntry("applicableTo", "2026-12-31").containsEntry("sourceDocId", grossId);
        assertThat((List<String>) row.get("missing")).contains("customer_settle_price", "qty",
                "customer_pricing_ownership");
        assertThat((Map<String, Object>) row.get("snapshot")).containsEntry("settlementMode", "gross");
        assertThat(historyRows(sc.biz(), "?entryKind=customer_settlement&project=" + sc.projCode()).stream()
                .filter(r -> ("CS-" + grossId).equals(r.get("sourceDocCode"))).count()).isZero();
        assertThat(historyRows(sc.biz(), "?entryKind=customer_pricing&project=" + sc.projCode()).stream()
                .filter(r -> sc.cpId().equals(r.get("customerPricingId"))).count()).isEqualTo(1);
    }

    @Test
    void executionSettlementPrecisionRefPriceAndSupplierRangeChange() {
        Scenario sc = seedScenario();
        String applyId = applyIdOf(post("/api/settle/create", settleApplyBody(sc.projCode(), sc.supCode(),
                "2026-12", List.of(settleLine(sc.detailId(), "语音转写", "条", "标注", 3, "0.335",
                        "0.335", 50, 0, "", false, "执行行备注")))));
        assertExecutionSubmitRow(sc, applyId);
        for (int i = 0; i < 4; i++) {
            String passed = post("/api/settle/pass", Map.of("id", applyId));
            assertThat(code(passed)).as(passed).isEqualTo("OK");
        }
        assertExecutionSettledRows(sc, applyId);
        assertManualOverrideRow(sc);
        assertSupplierReferenceHarvest(sc);
        assertRangeChangeKeepsHistory(sc);
    }

    private void assertExecutionSubmitRow(Scenario sc, String applyId) {
        Map<String, Object> row = historyRows(sc.biz(), "?entryKind=execution_settlement&project=" + sc.projCode())
                .stream().filter(r -> applyId.equals(r.get("sourceDocCode"))
                        && Integer.valueOf(1).equals(((Map<String, Object>) r.get("snapshot")).get("status")))
                .findFirst().orElseThrow();
        assertThat(row).containsEntry("side", "execution").containsEntry("entryKindText", "执行结算")
                .containsEntry("customerPricingId", sc.cpId()).containsEntry("executionDetailId", sc.detailId())
                .containsEntry("execRefPrice", "0.335").containsEntry("execSettlePrice", "0.335")
                .containsEntry("priceBasis", "供应商时段参考价").containsEntry("applicableFrom", "2026-11-15")
                .containsEntry("applicableTo", "2099-12-31").containsEntry("qty", "3")
                .containsEntry("coef", 50).containsEntry("bonus", "0.00").containsEntry("finalAmount", "0.50")
                .containsEntry("manualOverride", false).containsEntry("stage", "标注")
                .containsEntry("dataType", "语音转写").containsEntry("unit", "条").containsEntry("queue", "Q-S")
                .containsEntry("rawNote", "执行行备注").containsEntry("sourceDocKind", "settle_apply")
                .containsEntry("operatorName", SMOKE_NAME);
        Map<String, Object> calc = (Map<String, Object>) row.get("calcBasis");
        assertThat(calc).containsEntry("rawProduct", "1.005").containsEntry("scaledPreRound", "0.5025")
                .containsEntry("roundedAmount", "0.50").containsEntry("finalAmount", "0.50");
    }

    private void assertExecutionSettledRows(Scenario sc, String applyId) {
        List<Map<String, Object>> rows = historyRows(sc.biz(),
                "?entryKind=execution_settlement&project=" + sc.projCode()).stream()
                .filter(r -> applyId.equals(r.get("sourceDocCode"))).toList();
        assertThat(rows).hasSize(5);
        List<Object> statuses = rows.stream()
                .map(r -> ((Map<String, Object>) r.get("snapshot")).get("status")).toList();
        assertThat(statuses).containsExactlyInAnyOrder(1, 2, 3, 4, 5);
        Map<String, Object> settled = rows.stream().filter(r -> Integer.valueOf(5)
                .equals(((Map<String, Object>) r.get("snapshot")).get("status"))).findFirst().orElseThrow();
        assertThat(settled).containsEntry("finalAmount", "0.50").containsEntry("bizDate", "2026-12-05");
        assertThat((Map<String, Object>) settled.get("snapshot")).containsEntry("event", "SETTLE");
    }

    private void assertManualOverrideRow(Scenario sc) {
        String applyId = applyIdOf(post("/api/settle/create", settleApplyBody(sc.projCode(), sc.supCode(),
                "2026-12", List.of(settleLine(sc.detailId(), "语音转写", "条", "标注", 1, "1.0050",
                        "", 50, "-0.20", "10.01", true, "人工覆盖")))));
        Map<String, Object> row = historyRows(sc.biz(), "?entryKind=execution_settlement&project=" + sc.projCode())
                .stream().filter(r -> applyId.equals(r.get("sourceDocCode"))).findFirst().orElseThrow();
        assertThat(row).containsEntry("manualOverride", true).containsEntry("finalAmount", "4.81")
                .containsEntry("execSettlePrice", "1.005").containsEntry("execRefPrice", "")
                .containsEntry("priceBasis", "未知");
        assertThat((List<String>) row.get("missing")).contains("exec_ref_price", "price_source");
        assertThat((Map<String, Object>) row.get("calcBasis")).containsEntry("manualOverride", true)
                .containsEntry("amountOverride", "10.01").containsEntry("scaledPreRound", "5.005")
                .containsEntry("roundedAmount", "5.01").containsEntry("manualAdjustment", "-0.20")
                .containsEntry("finalAmount", "4.81");
    }

    private void assertSupplierReferenceHarvest(Scenario sc) {
        Map<String, Object> ref = historyRows(sc.biz(),
                "?entryKind=supplier_reference&project=" + sc.projCode() + "&supplier=" + sc.supName())
                .stream().filter(r -> "0.335".equals(r.get("execRefPrice"))).findFirst().orElseThrow();
        assertThat(ref).containsEntry("side", "execution").containsEntry("entryKindText", "供应商参考价")
                .containsEntry("execRefPrice", "0.335").containsEntry("applicableFrom", "2026-11-15")
                .containsEntry("applicableTo", "2099-12-31").containsEntry("priceBasis", "新增供应商时建立的起始区间")
                .containsEntry("customerPricingId", sc.cpId()).containsEntry("executionDetailId", sc.detailId())
                .containsEntry("dataType", "语音转写").containsEntry("unit", "条").containsEntry("queue", "Q-S")
                .containsEntry("rawNote", "执行备注").containsEntry("supplierName", sc.supName());
    }

    private void assertRangeChangeKeepsHistory(Scenario sc) {
        String saved = rangeSave(cookie, sc.projCode(), sc.supCode(), "语音转写", "条", "标注", 0,
                "0.4", "2026-11-15", "2099-12-31", "区间备注", "供应商调价");
        assertThat(code(saved)).as(saved).isEqualTo("OK");
        Map<String, Object> change = historyRows(sc.biz(),
                "?entryKind=price_change&project=" + sc.projCode() + "&side=execution").stream()
                .filter(r -> "exec_ref_price".equals(r.get("priceField"))).findFirst().orElseThrow();
        assertThat(change).containsEntry("priceBefore", "0.335").containsEntry("priceAfter", "0.4")
                .containsEntry("changeReason", "供应商调价").containsEntry("operatorName", SMOKE_NAME)
                .containsEntry("effectiveAt", "2026-11-15 00:00:00")
                .containsEntry("applicableFrom", "2026-11-15").containsEntry("applicableTo", "2099-12-31");
        assertThat(historyRows(sc.biz(), "?entryKind=supplier_reference&project=" + sc.projCode()).stream()
                .filter(r -> "0.4".equals(r.get("execRefPrice"))).count()).isEqualTo(1);
        assertThat(historyRows(sc.biz(), "?entryKind=supplier_reference&project=" + sc.projCode()).stream()
                .filter(r -> "0.335".equals(r.get("execRefPrice"))).count()).isEqualTo(1);
        List<Map<String, Object>> settledRows = historyRows(sc.biz(),
                "?entryKind=execution_settlement&project=" + sc.projCode()).stream()
                .filter(r -> r.get("finalAmount") instanceof String s && "0.50".equals(s)).toList();
        assertThat(settledRows).isNotEmpty().allSatisfy(r -> assertThat(r)
                .containsEntry("execRefPrice", "0.335").containsEntry("priceBasis", "供应商时段参考价"));
    }

    @Test
    void legacySettlementMarksMissingWithoutBackfillingCurrentConfig() {
        Scenario sc = seedScenario();
        Long projectId = jdbc.queryForObject("select id from prj_project where code = ?", Long.class, sc.projCode());
        insertLegacyApply(97801, "SA-LEGACY-1", projectId, sc.supId(), sc.supName(), 97802);
        String passed = post("/api/settle/pass", Map.of("id", "SA-LEGACY-1"));
        assertThat(code(passed)).as(passed).isEqualTo("OK");
        Map<String, Object> row = historyRows(sc.biz(), "?entryKind=execution_settlement&project=" + sc.projCode())
                .stream().filter(r -> "SA-LEGACY-1".equals(r.get("sourceDocCode"))).findFirst().orElseThrow();
        assertThat(row).containsEntry("execRefPrice", "").containsEntry("priceBasis", "未知")
                .containsEntry("customerPricingId", "").containsEntry("executionDetailId", "")
                .containsEntry("dataType", "语音转写").containsEntry("unit", "条");
        assertThat((List<String>) row.get("missing")).contains("customer_pricing_ownership", "ownership",
                "exec_ref_price", "price_source");
        assertThat(row.get("execRefPrice")).isNotEqualTo("0.335");
        assertThat(row.get("priceBasis")).isNotEqualTo("供应商时段参考价");
    }
}
