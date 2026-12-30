package com.jc.oa;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 供应商价格区间被清空时的历史计价台账留痕: 平铺保存逐条补记被清空区间,
 * 改执行计价明细单位先采变更前快照 (旧单位) 再同步挂载行.
 */
@SuppressWarnings("unchecked")
class PricingHistoryClearedRangeTest extends PricingHistoryChainTestSupport {

    private record Fixture(String projCode, long pid, String detailId, String stage, String biz,
            String supCode, long supId) {
    }

    private Fixture seedFixture(String tag) {
        String sfx = Long.toString(System.nanoTime(), 36) + tag;
        long custId = insertPricingCustomer("PH-" + sfx, "清零客户" + sfx, "数据标注");
        String biz = businessCookie();
        String stageName = "清零环节" + sfx;
        String stageId = createStage(stageName, List.of("标注"));
        String projName = "清零工程" + sfx;
        String created = createFlatProject(projName, custId, List.of(stageId),
                List.of(detailRow(stageId, "内容审核", "分钟", "Q-C", "0.0055", 1000, 2, null, "标注",
                        List.of(detail("语音转写", "条", "Q-S", null, "3", 0)))));
        assertThat(code(created)).as(created).isEqualTo("OK");
        String projCode = read(created, "$.data.id", String.class);
        long pid = jdbc.queryForObject("select id from prj_project where code = ?", Long.class, projCode);
        String detailId = read(created, "$.data.pricingRows[0].stages[0].details[0].id", String.class);
        long supId = insertPortalSupplier("清零供应商" + sfx);
        String mounted = post("/api/project/party-add", Map.of("id", projCode, "sup", "S-" + supId,
                "items", List.of(Map.of("comboId", detailId, "type", "语音转写", "unit", "条",
                        "stage", "标注", "ap", "3"))));
        assertThat(code(mounted)).as(mounted).isEqualTo("OK");
        return new Fixture(projCode, pid, detailId, stageId, biz, "S-" + supId, supId);
    }

    @Test
    void pricingSaveClearingRangesRecordsEachClearedRangePriceChange() {
        Fixture f = seedFixture("PS");
        String added = rangeSave(cookie, f.projCode(), f.supCode(), "语音转写", "条", "标注", null,
                "2", "2026-01-01", "2026-11-14", "旧档", "补录区间");
        assertThat(code(added)).as(added).isEqualTo("OK");

        String saved = post("/api/project/pricing-save", Map.of("id", f.projCode(),
                "sup", f.supCode(), "reason", "供应商调价", "items", List.of(Map.of("comboId", f.detailId(),
                        "type", "语音转写", "unit", "条", "stage", "标注", "ap", "4"))));
        assertThat(code(saved)).as(saved).isEqualTo("OK");

        List<BigDecimal> cleared = jdbc.queryForList("""
                select price_before from pricing_history
                 where project_id = ? and supplier_id = ? and entry_kind = 'price_change'
                   and price_field = 'exec_ref_price' and price_after is null
                 order by id
                """, BigDecimal.class, f.pid(), f.supId());
        assertThat(cleared.stream().map(v -> v.stripTrailingZeros().toPlainString()).toList())
                .containsExactlyInAnyOrder("2", "3");
    }

    @Test
    void unitResetCapturesOldUnitBeforeDetailUpdate() {
        Fixture f = seedFixture("UR");
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("id", f.detailId());
        detail.put("type", "语音转写");
        detail.put("unit", "张");
        detail.put("ap", 5);
        detail.put("doneManual", 0);
        Map<String, Object> row = detailRow(f.stage(), "内容审核", "分钟", "Q-C", "0.0055", 1000, 2,
                null, "标注", List.of(detail));
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", f.projCode());
        body.put("name", "清零工程" + f.projCode());
        body.put("pm", PH_PM_NICK);
        body.put("bizOwners", List.of(PH_BIZ_NICK));
        body.put("started", "2026-09-01");
        body.put("customer", jdbc.queryForObject("select customer_id::text from prj_project where id = ?",
                String.class, f.pid()));
        body.put("customerStages", List.of(f.stage()));
        body.put("pricingRows", List.of(row));
        body.put("confirmUnitPriceReset", true);
        body.put("reason", "调价并改单位");
        String updated = post("/api/project/update", body);
        assertThat(code(updated)).as(updated).isEqualTo("OK");

        Map<String, Object> change = jdbc.queryForMap("""
                select unit, data_type, price_before, price_after from pricing_history
                 where project_id = ? and supplier_id = ? and entry_kind = 'price_change'
                   and price_field = 'exec_ref_price' and price_after is null
                 order by id limit 1
                """, f.pid(), f.supId());
        assertThat((BigDecimal) change.get("price_before")).isEqualByComparingTo("3");
        assertThat(change.get("unit")).as("变更前单位应为旧单位").isEqualTo("条");
        assertThat(change.get("data_type")).isEqualTo("语音转写");
        assertThat(jdbc.queryForObject("""
                select count(*) from pricing_history
                 where project_id = ? and supplier_id = ? and entry_kind = 'supplier_reference' and unit = '张'
                """, Integer.class, f.pid(), f.supId())).isGreaterThan(0);
    }
}
