package com.jc.oa;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 修改执行计价明细单位且省略明细主键: 仍须走 PRJ-0076 确认并按同一路径清价留痕,
 * 不得落成新建+删除而被挂载锁误拒.
 */
class ProjectPricingOmittedDetailIdTest extends PricingChainSupport {

    @Test
    void unitChangeWithOmittedDetailIdStillRequiresConfirmAndResets() {
        s1 = "省键" + sfx;
        csA = saveStage("省键客户" + sfx, List.of(s1));
        String created = createFlat("省键项目" + sfx, List.of(csA), List.of(
                row(csA, "语音转写", "条", null, 10, 100, 12, null, List.of(price(s1, 3, 0)))));
        assertThat(code(created)).as(created).isEqualTo("OK");
        projCode = read(created, "$.data.id", String.class);
        comboA1 = read(created, "$.data.pricingRows[0].stages[0].details[0].id", String.class);
        long pid = jdbc.queryForObject("select id from prj_project where code = ?", Long.class, projCode);
        String mounted = post("/api/project/party-add", Map.of("id", projCode, "sup", "S-9101",
                "items", List.of(item(comboA1, s1, "3"))));
        assertThat(code(mounted)).as(mounted).isEqualTo("OK");

        String need = post("/api/project/update", omittedIdBody("张", false));
        assertThat(code(need)).as(need).isEqualTo("PRJ-0076");
        assertThat(message(need)).contains("计价链供应商");

        String ok = post("/api/project/update", omittedIdBody("张", true));
        assertThat(code(ok)).as(ok).isEqualTo("OK");
        assertThat(read(ok, "$.data.pricingRows[0].stages[0].details[0].id", String.class))
                .isEqualTo(comboA1);
        assertThat(read(ok, "$.data.pricingRows[0].stages[0].details[0].unit", String.class)).isEqualTo("张");
        assertThat(read(ok, "$.data.parties[0].items[0].unit", String.class)).isEqualTo("张");
        assertThat(read(ok, "$.data.parties[0].items[0].ap", Object.class)).isNull();
        assertThat(list(ok, "$.data.parties[0].items[0].ranges")).isEmpty();
        assertThat(jdbc.queryForObject("select count(*) from pricing_history where project_id = ? "
                + "and supplier_id = 9101 and change_reason like '%计价单位%'", Long.class, pid)).isGreaterThan(0L);
    }

    private Map<String, Object> omittedIdBody(String unit, boolean confirm) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("type", "语音转写");
        detail.put("unit", unit);
        detail.put("ap", 3);
        detail.put("doneManual", 0);
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("customerStage", csA);
        row.put("type", "语音转写");
        row.put("unit", "条");
        row.put("queue", null);
        row.put("ar", 10);
        row.put("est", 100);
        row.put("people", 12);
        row.put("remark", null);
        row.put("stages", List.of(Map.of("stage", s1, "details", List.of(detail))));
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", projCode);
        body.put("name", "省键项目" + sfx);
        body.put("pm", "沈枭雄");
        body.put("started", "2026-09-01");
        body.put("customer", pool);
        body.put("customerStages", List.of(csA));
        body.put("pricingRows", List.of(row));
        if (confirm) {
            body.put("confirmUnitPriceReset", true);
        }
        return body;
    }
}
