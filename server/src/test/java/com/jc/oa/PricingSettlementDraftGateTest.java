package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 供应商结算适配计价变更 (ticket 03) 草稿/已回退/旧页面提交闸:
 * 停用项或计价条件失效时不能原样提交 (明确指出需核对的行), 草稿原输入保留;
 * 改用有效明细后草稿与已回退申请均可重新提交; 停用前已打开的旧页面直接提交同样被拒.
 */
@SuppressWarnings("unchecked")
class PricingSettlementDraftGateTest extends PricingAvailabilitySupport {

    private static final String T1 = "语音转写";
    private static final String U1 = "条";
    private static final String T2 = "文本情感";
    private static final String U2 = "张";

    private record Scenario(String code, String name, String cs, String stage, String cp,
            String d1, String d2, String sup, long supId) {
    }

    private Scenario setup(String label, long supId) {
        String stage = label + sfx;
        String cs = saveStage(label + "客户" + sfx, List.of(stage));
        String name = label + "项目" + sfx;
        String created = createFlat(name, List.of(cs), List.of(row(cs, T1, U1, null, 10, 100, 2, null, List.of(
                detail(stage, T1, U1, 5, 0), detail(stage, T2, U2, 4, 0)))));
        assertThat(code(created)).as(created).isEqualTo("OK");
        String code = read(created, "$.data.id", String.class);
        String cp = read(created, "$.data.pricingRows[0].id", String.class);
        String d1 = read(created, "$.data.pricingRows[0].stages[0].details[0].id", String.class);
        String d2 = read(created, "$.data.pricingRows[0].stages[0].details[1].id", String.class);
        String sup = "S-" + supId;
        String mounted = mount(code, supId, label + "供应商" + sfx, List.of(
                mountItem(d1, T1, U1, stage, null), mountItem(d2, T2, U2, stage, null)));
        assertThat(code(mounted)).as(mounted).isEqualTo("OK");
        SettlePortalFixture.grantPortal(jdbc, passwordEncoder, supId, label + "对接人" + sfx);
        return new Scenario(code, name, cs, stage, cp, d1, d2, sup, supId);
    }

    @Test
    void draftAndReturnedBlockedOnDisabledItemThenPassAfterReplacingWithValidItem() {
        Scenario s = setup("草稿", 8812);
        String draft = createApply(s, true, List.of(line(s.d1(), T1, U1, s.stage(), 10, 3, "3")));
        String returned = createApply(s, false, List.of(line(s.d1(), T1, U1, s.stage(), 10, 3, "3")));
        String returnedCode = JsonPath.parse(returned).read("$.data.id", String.class);
        jdbc.update("update settle_apply set status = 6, version = 2 where code = ?", returnedCode);
        String draftCode = JsonPath.parse(draft).read("$.data.id", String.class);

        disableDetail(s, s.d1(), true);
        String blockedDraft = post("/api/settle/draft-submit", Map.of("id", draftCode));
        assertRowBlocked(blockedDraft);
        assertThat(statusOf(draftCode)).isZero();
        assertTrueLineKept(draftCode, T1, U1);

        assertRowBlocked(post("/api/settle/resubmit", Map.of("id", draftCode)));
        assertThat(statusOf(draftCode)).isZero();
        assertRowBlocked(post("/api/settle/resubmit", Map.of("id", returnedCode)));
        assertThat(statusOf(returnedCode)).isEqualTo(6);

        String oldDraft = post("/api/settle/create", applyBody(s, true,
                List.of(line(s.d1(), T1, U1, s.stage(), 10, 3, "3"))));
        assertThat(code(oldDraft)).isEqualTo("STL-0025");
        assertThat(msg(oldDraft)).contains("语音转写 · 条").contains("停用");
        String oldSubmit = post("/api/settle/create", applyBody(s, false,
                List.of(line(s.d1(), T1, U1, s.stage(), 10, 3, "3"))));
        assertThat(code(oldSubmit)).isEqualTo("STL-0025");
        assertThat(msg(oldSubmit)).contains("语音转写 · 条").contains("停用");

        Map<String, Object> valid = line(s.d2(), T2, U2, s.stage(), 5, 4, "4");
        assertThat(code(post("/api/settle/resubmit", editBody(draftCode, List.of(valid)))))
                .isEqualTo("OK");
        assertThat(statusOf(draftCode)).isEqualTo(1);
        assertTrueLineKept(draftCode, T2, U2);
        assertThat(code(post("/api/settle/resubmit", editBody(returnedCode, List.of(valid)))))
                .isEqualTo("OK");
        assertThat(statusOf(returnedCode)).isEqualTo(1);
        assertTrueLineKept(returnedCode, T2, U2);
    }

    @Test
    void draftWithChangedPricingConditionBlockedUntilResubmittedWithCurrentCondition() {
        Scenario s = setup("条件", 8813);
        updateQueue(s, "Q-旧");
        String draft = createApply(s, true, List.of(line(s.d2(), T2, U2, s.stage(), 5, 4, "4")));
        String draftCode = JsonPath.parse(draft).read("$.data.id", String.class);
        updateQueue(s, "Q-新");
        String blocked = post("/api/settle/draft-submit", Map.of("id", draftCode));
        assertThat(code(blocked)).isEqualTo("STL-0061");
        assertThat(msg(blocked)).contains("第 1 行").contains("队列").contains("Q-旧").contains("Q-新");
        assertThat(statusOf(draftCode)).isZero();
        assertTrueLineKept(draftCode, T2, U2);
        assertThat(code(post("/api/settle/resubmit", editBody(draftCode,
                List.of(line(s.d2(), T2, U2, s.stage(), 5, 4, "4")))))).isEqualTo("OK");
        assertThat(statusOf(draftCode)).isEqualTo(1);
    }

    private void updateQueue(Scenario s, String queue) {
        String out = post("/api/project/update", updateFlatBody(s, queue));
        assertThat(code(out)).as(out).isEqualTo("OK");
    }

    private Map<String, Object> updateFlatBody(Scenario s, String queue) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", s.code());
        body.put("name", s.name());
        body.put("pm", "沈枭雄");
        body.put("started", "2026-09-01");
        body.put("customer", pool);
        body.put("customerStages", List.of(s.cs()));
        body.put("confirmUnitPriceReset", false);
        body.put("reason", "计价条件变化");
        List<Map<String, Object>> details = List.of(
                detailFull(s.d1(), s.stage(), T1, U1, null, null, 5, 0, false),
                detailFull(s.d2(), s.stage(), T2, U2, queue, null, 4, 0, false));
        body.put("pricingRows", List.of(rowWithId(s.cp(), s.cs(), T1, U1, null, 10, 100, 2, null,
                details, false)));
        return body;
    }

    private void disableDetail(Scenario s, String detailId, boolean disabled) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", s.code());
        body.put("name", s.name());
        body.put("pm", "沈枭雄");
        body.put("started", "2026-09-01");
        body.put("customer", pool);
        body.put("customerStages", List.of(s.cs()));
        body.put("confirmUnitPriceReset", false);
        body.put("reason", "停用测试");
        body.put("pricingRows", List.of(rowWithId(s.cp(), s.cs(), T1, U1, null, 10, 100, 2, null, List.of(
                detailWithId(s.d1(), s.stage(), T1, U1, 5, 0, detailId.equals(s.d1()) && disabled),
                detailWithId(s.d2(), s.stage(), T2, U2, 4, 0, detailId.equals(s.d2()) && disabled)),
                false)));
        String out = post("/api/project/update", body);
        assertThat(code(out)).as(out).isEqualTo("OK");
    }

    private static void assertRowBlocked(String out) {
        assertThat(code(out)).as(out).isEqualTo("STL-0074");
        assertThat(msg(out)).contains("第 1 行").contains("语音转写 · 条")
                .contains("停用").contains("核对");
    }

    private void assertTrueLineKept(String code, String type, String unit) {
        Map<String, Object> row = applyOf(code);
        List<Map<String, Object>> lines = (List<Map<String, Object>>) row.get("lines");
        assertThat(lines).singleElement().satisfies(l -> assertThat(l)
                .containsEntry("type", type).containsEntry("unit", unit));
    }

    private static String msg(String json) {
        return JsonPath.parse(json).read("$.message", String.class);
    }

    private Map<String, Object> applyOf(String code) {
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = JsonPath.parse(get("/api/settleApplies"))
                .read("$.data.rows");
        return rows.stream().filter(r -> code.equals(r.get("id"))).findFirst().orElseThrow();
    }

    private int statusOf(String code) {
        Integer status = jdbc.queryForObject("select status from settle_apply where code = ?",
                Integer.class, code);
        return status == null ? -1 : status;
    }

    private String createApply(Scenario s, boolean draft, List<Map<String, Object>> lines) {
        String out = post("/api/settle/create", applyBody(s, draft, lines));
        assertThat(code(out)).as(out).isEqualTo("OK");
        return out;
    }

    private Map<String, Object> editBody(String code, List<Map<String, Object>> lines) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", code);
        body.put("month", "2026-12");
        body.put("payMonth", "2026-12");
        body.put("payer", "镇江嘉创");
        body.put("way", "月末全付");
        body.put("note", "");
        body.put("lines", lines);
        return body;
    }

    private static Map<String, Object> applyBody(Scenario s, boolean draft,
            List<Map<String, Object>> lines) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("proj", s.code());
        body.put("sup", s.sup());
        body.put("month", "2026-12");
        body.put("payMonth", "2026-12");
        body.put("payer", "镇江嘉创");
        body.put("way", "月末全付");
        body.put("note", "");
        body.put("asDraft", draft);
        body.put("lines", lines);
        return body;
    }

    private static Map<String, Object> line(String comboId, String type, String unit, String stage,
            int qty, double price, String listPrice) {
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("comboId", comboId);
        line.put("type", type);
        line.put("unit", unit);
        line.put("stage", stage);
        line.put("qty", qty);
        line.put("price", price);
        line.put("amount", "");
        line.put("bonus", 0);
        line.put("note", "");
        line.put("listPrice", listPrice);
        return line;
    }
}
