package com.jc.oa;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ticket 05: 项目计价读接口十进制字符串输出 / 平铺保存旧挂载行按明细主键匹配与供应商状态闸 /
 * 单位变更覆盖未配价挂载供应商 / 取消挂载写入历史计价台账 / 驳回撤回写入历史计价台账.
 */
class ProjectPricingGuardTest extends PricingChainSupport {

    @Test
    void pricingReadOutputsDecimalStringsAndKeeps4Decimals() {
        s1 = "精度" + sfx;
        csA = saveStage("精度客户" + sfx, List.of(s1));
        String created = createFlat("精度项目" + sfx, List.of(csA), List.of(
                row(csA, "语音转写", "条", null, "0.0055", 100, 12, null,
                        List.of(price(s1, "0.0055", 0)))));
        assertThat(code(created)).as(created).isEqualTo("OK");
        projCode = read(created, "$.data.id", String.class);
        comboA1 = read(created, "$.data.pricingRows[0].stages[0].comboId", String.class);
        assertThat(read(created, "$.data.ar", String.class)).isEqualTo("0.0055");
        assertThat(read(created, "$.data.pricingRows[0].ar", String.class)).isEqualTo("0.0055");
        assertThat(read(created, "$.data.pricingRows[0].stages[0].ap", String.class)).isEqualTo("0.0055");
        assertThat(read(created, "$.data.pricingRows[0].stages[0].details[0].ap", String.class))
                .isEqualTo("0.0055");
        assertThat(read(created, "$.data.pricing[0].ar", String.class)).isEqualTo("0.0055");
        assertThat(read(created, "$.data.lines[0].combos[0].ap", String.class)).isEqualTo("0.0055");
        assertThat(read(created, "$.data.pricingRows[0].est", Number.class).intValue()).isEqualTo(100);
        String mounted = post("/api/project/party-add", Map.of("id", projCode, "sup", "S-9101",
                "items", List.of(item(comboA1, s1, "0.0055"))));
        assertThat(code(mounted)).as(mounted).isEqualTo("OK");
        assertThat(read(mounted, "$.data.parties[0].items[0].ap", String.class)).isEqualTo("0.0055");
        assertThat(read(mounted, "$.data.parties[0].items[0].ranges[0].ap", String.class))
                .isEqualTo("0.0055");
    }

    @Test
    void pricingSaveMatchesOldMountByDetailIdAndValidatesSupplier() {
        s1 = "匹标" + sfx;
        csA = saveStage("匹配客户" + sfx, List.of(s1));
        String created = createFlat("匹配项目" + sfx, List.of(csA), List.of(
                row(csA, "语音转写", "条", null, 10, 100, 12, null, List.of(price(s1, 3, 0)))));
        projCode = read(created, "$.data.id", String.class);
        comboA1 = read(created, "$.data.pricingRows[0].stages[0].comboId", String.class);
        long pid = jdbc.queryForObject("select id from prj_project where code = ?", Long.class, projCode);
        String mounted = post("/api/project/party-add", Map.of("id", projCode, "sup", "S-9101",
                "items", List.of(item(comboA1, s1, "3"))));
        assertThat(code(mounted)).as(mounted).isEqualTo("OK");
        long oldId = jdbc.queryForObject("select id from prj_pricing where project_id = ? and supplier_id = 9101 "
                + "and deleted = false", Long.class, pid);
        jdbc.update("update prj_pricing set base_done = 5, done_manual = 2, done_qty = 7, supplier_headcount = 9 "
                + "where id = ?", oldId);
        String saved = post("/api/project/pricing-save", Map.of("id", projCode, "sup", "S-9101",
                "reason", "供应商调价",
                "items", List.of(item(comboA1, s1, "4"))));
        assertThat(code(saved)).as(saved).isEqualTo("OK");
        assertThat(read(saved, "$.data.parties[0].items[0].ap", String.class)).isEqualTo("4");
        long newId = jdbc.queryForObject("select id from prj_pricing where project_id = ? and supplier_id = 9101 "
                + "and deleted = false", Long.class, pid);
        assertThat(newId).isNotEqualTo(oldId);
        assertThat(jdbc.queryForObject("select base_done from prj_pricing where id = ?", BigDecimal.class,
                newId)).isEqualByComparingTo("5");
        assertThat(jdbc.queryForObject("select done_manual from prj_pricing where id = ?", BigDecimal.class,
                newId)).isEqualByComparingTo("2");
        assertThat(jdbc.queryForObject("select supplier_headcount from prj_pricing where id = ?", Integer.class,
                newId)).isEqualTo(9);
        jdbc.update("update sup_supplier set status = 1 where id = 9101");
        Map<String, Object> body = Map.of("id", projCode, "sup", "S-9101",
                "items", List.of(item(comboA1, s1, "4")));
        assertThat(code(post("/api/project/pricing-save", body))).isEqualTo("PRJ-0032");
        jdbc.update("update sup_supplier set status = 0, license_expiry = DATE '2020-01-01' where id = 9101");
        assertThat(code(post("/api/project/pricing-save", body))).isEqualTo("PRJ-0034");
    }

    @Test
    void unitChangeCoversUnpricedMountAndUnmountWritesHistory() {
        s1 = "改单" + sfx;
        csA = saveStage("改单客户" + sfx, List.of(s1));
        String created = createFlat("改单项目" + sfx, List.of(csA), List.of(
                row(csA, "语音转写", "条", null, 10, 100, 12, null, List.of(price(s1, 3, 0)))));
        projCode = read(created, "$.data.id", String.class);
        comboA1 = read(created, "$.data.pricingRows[0].stages[0].comboId", String.class);
        long pid = jdbc.queryForObject("select id from prj_project where code = ?", Long.class, projCode);
        Map<String, Object> noPrice = new LinkedHashMap<>();
        noPrice.put("comboId", comboA1);
        noPrice.put("type", "语音转写");
        noPrice.put("unit", "条");
        noPrice.put("stage", s1);
        String mounted = post("/api/project/party-add", Map.of("id", projCode, "sup", "S-9101",
                "items", List.of(noPrice)));
        assertThat(code(mounted)).as(mounted).isEqualTo("OK");
        String need = post("/api/project/update", detailUnitBody(s1, comboA1, "张", false));
        assertThat(code(need)).isEqualTo("PRJ-0076");
        assertThat(message(need)).contains("计价链供应商");
        String ok = post("/api/project/update", detailUnitBody(s1, comboA1, "张", true));
        assertThat(code(ok)).as(ok).isEqualTo("OK");
        assertThat(jdbc.queryForObject("select count(*) from prj_change_log where project_id = ? "
                + "and detail like '%计价单位改为「张」%'", Long.class, pid)).isGreaterThan(0L);
        assertThat(jdbc.queryForObject("select count(*) from pricing_history where project_id = ? "
                + "and supplier_id = 9101 and entry_kind = 'price_change'", Long.class, pid)).isZero();
        String priced = post("/api/project/pricing-save", Map.of("id", projCode, "sup", "S-9101",
                "reason", "补充参考价", "items", List.of(Map.of("comboId", comboA1, "type", "语音转写",
                        "unit", "张", "stage", s1, "ap", "4"))));
        assertThat(code(priced)).as(priced).isEqualTo("OK");
        String unmounted = post("/api/project/pricing-save", Map.of("id", projCode, "sup", "S-9101",
                "reason", "取消挂载", "items", List.of()));
        assertThat(code(unmounted)).as(unmounted).isEqualTo("OK");
        assertThat(jdbc.queryForObject("select count(*) from pricing_history where project_id = ? "
                + "and supplier_id = 9101 and entry_kind = 'price_change' and change_reason = '取消挂载'",
                Long.class, pid)).isGreaterThan(0L);
    }

    @Test
    void rejectWithdrawAndWithdrawBatchWritePricingHistory() {
        s1 = "台账" + sfx;
        csA = saveStage("台账客户" + sfx, List.of(s1));
        String created = createFlat("台账项目" + sfx, List.of(csA), List.of(
                row(csA, "语音转写", "条", null, 10, 100, 12, null, List.of(price(s1, 3, 0)))));
        projCode = read(created, "$.data.id", String.class);
        comboA1 = read(created, "$.data.pricingRows[0].stages[0].comboId", String.class);
        long pid = jdbc.queryForObject("select id from prj_project where code = ?", Long.class, projCode);
        String mounted = post("/api/project/party-add", Map.of("id", projCode, "sup", "S-9101",
                "items", List.of(item(comboA1, s1, "3"))));
        assertThat(code(mounted)).as(mounted).isEqualTo("OK");
        String rejectId = expectApplyOk();
        assertThat(code(post("/api/settle/reject", Map.of("id", rejectId, "note", "价格有误"))))
                .isEqualTo("OK");
        assertSettlementHistory(pid, rejectId, "REJECT", "6", 2);
        String settledRejectId = expectApplyOk();
        for (int i = 0; i < 4; i++) {
            assertThat(code(post("/api/settle/pass", Map.of("id", settledRejectId)))).isEqualTo("OK");
        }
        assertThat(code(post("/api/settle/reject", Map.of("id", settledRejectId, "note", "已结算后驳回"))))
                .isEqualTo("OK");
        assertSettlementHistory(pid, settledRejectId, "REJECT", "6", 2);
        String withdrawId = expectApplyOk();
        assertThat(code(post("/api/settle/withdraw", Map.of("id", withdrawId)))).isEqualTo("OK");
        assertSettlementHistory(pid, withdrawId, "WITHDRAW", "0", 1);
        String batchA = expectApplyOk();
        String batchB = expectApplyOk();
        assertThat(code(post("/api/settle/withdraw-batch", Map.of("ids", List.of(batchA, batchB)))))
                .isEqualTo("OK");
        assertSettlementHistory(pid, batchA, "WITHDRAW", "0", 1);
        assertSettlementHistory(pid, batchB, "WITHDRAW", "0", 1);
    }

    private String expectApplyOk() {
        String resp = post("/api/settle/create", applyBody(line(comboA1, "语音转写", "条", s1, 1, 3)));
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        return read(resp, "$.data.id", String.class);
    }

    private void assertSettlementHistory(long pid, String code, String event, String status, int version) {
        Integer count = jdbc.queryForObject("select count(*) from pricing_history where project_id = ? "
                + "and entry_kind = 'execution_settlement' and source_doc_code = ? "
                + "and snapshot->>'event' = ? and snapshot->>'status' = ? and source_version = ?",
                Integer.class, pid, code, event, status, version);
        assertThat(count).as(event + " " + code).isGreaterThan(0);
    }

    private Map<String, Object> detailUnitBody(String stage, String detailId, String unit, boolean confirm) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("id", detailId);
        detail.put("type", "语音转写");
        detail.put("unit", unit);
        detail.put("ap", 3);
        detail.put("doneManual", 0);
        Map<String, Object> row = row(csA, "语音转写", "条", null, 10, 100, 12, null, List.of());
        row.put("stages", List.of(Map.of("stage", stage, "details", List.of(detail))));
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", projCode);
        body.put("name", "改单项目" + sfx);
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
