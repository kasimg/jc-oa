package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 入链明细快照一致性闸与发起结算口径回归测试 (ADR 0011):
 * 1. 草稿直接提交 / 原样重提时, 对应执行计价明细数据类型或计价单位已变更 → 拦截 STL-0061;
 * 2. 带最新明细编辑重提 → 按最新类型/单位重核并成功入链;
 * 3. 无生效价格区间且无项目参考价时手填执行结算单价 (含 0 配合正价行) 正常提交;
 * 4. 已终止 / 已收款项目后端不设硬闸, 允许新发起尾款补结;
 * 5. 同项目同供应商同周期允许多次发起, 零完成量允许手填数量发起。
 */
class SettleSnapshotGateTest extends SettleChainSupport {

    @BeforeEach
    void seedFixtures() {
        insertSup(9101, "快照商", "张三", "4402****9101");
        insertProject(9101, "PRJ-SN", "快照项目");
        insertSupItem(9101, 9101, "语音转写", "条", "");
        long cid = comboIdOf(9101, "语音转写", "条");
        jdbc.update("update prj_pricing set combination_row_id = ? where project_id = 9101 and supplier_id = 9101", cid);
    }

    @Test
    void draftDirectSubmitAndNoEditResubmitBlockWhenExecDetailUnitChanged() {
        grantPortalAccount(9101, "快照商");
        long comboId = comboIdOf(9101, "语音转写", "条");

        // 1. 建草稿 (快照 = 语音转写 · 条)
        String draft = createDraft(List.of(lineWithCombo(comboId, "语音转写", "条", 10, 20)));
        // 模拟执行计价明细与挂载行单位被改成了「人天」
        jdbc.update("update prj_pricing set unit = '人天' where id = ? or combination_row_id = ?",
                comboId, comboId);

        // 草稿直接提交 → STL-0061
        String blockedDraft = post("/api/settle/draft-submit", Map.of("id", draft));
        assertThat(code(blockedDraft)).isEqualTo("STL-0061");
        assertThat(message(blockedDraft)).contains("条").contains("人天");

        // 2. 已回退单原样重提 → STL-0061
        long retId = 9391L;
        insertApply(retId, "SA-2612-SN1", 9101, "快照商", 9101, "2026-11", 6, 2, "镇江嘉创", 3, "200");
        jdbc.update("insert into settle_apply_line (apply_id, combination_row_id, data_type, unit, "
                + "qty, price, amount, bonus, deleted) values (?, ?, '语音转写', '条', 10, 20, 200, 0, false)",
                retId, comboId);
        String blockedResubmit = post("/api/settle/resubmit", Map.of("id", "SA-2612-SN1"));
        assertThat(code(blockedResubmit)).isEqualTo("STL-0061");

        // 3. 带最新明细编辑重提 → OK 并更新行快照
        String ok = post("/api/settle/resubmit", Map.of(
                "id", "SA-2612-SN1", "month", "2026-11", "payMonth", "2026-12",
                "payer", "镇江嘉创", "way", "月末全付", "note", "",
                "lines", List.of(lineWithCombo(comboId, "语音转写", "人天", 5, 100))));
        assertThat(code(ok)).as(ok).isEqualTo("OK");
        assertThat(jdbc.queryForObject("select unit from settle_apply_line where apply_id = ? and deleted = false",
                String.class, retId)).isEqualTo("人天");
    }

    @Test
    void noPriceRangeAndTerminatedPaidProjectAllowManualPriceAndDuplicatePeriod() {
        grantPortalAccount(9101, "快照商");
        long comboId = comboIdOf(9101, "语音转写", "条");
        // 确保无价格区间、无项目参考价、项目已终止 (status=6)、完成量为 0
        jdbc.update("update prj_pricing set ap_price = null, ranges = '[]'::jsonb, done_qty = 0, base_done = 0, done_manual = 0 where project_id = 9101");
        jdbc.update("update prj_project set status = 6 where id = 9101");

        // 第一次发起 (手填单价 12.5, 无参考价无完成量) → OK
        String first = post("/api/settle/create", applyBody("PRJ-SN", "S-9101", "2026-09", "2026-10", "月末全付", false,
                List.of(lineWithCombo(comboId, "语音转写", "条", 10, 12.5))));
        assertThat(code(first)).as(first).isEqualTo("OK");

        // 同项目已收款 (status=5), 同供应商同周期再次发起补结 → OK
        jdbc.update("update prj_project set status = 5 where id = 9101");
        String second = post("/api/settle/create", applyBody("PRJ-SN", "S-9101", "2026-09", "2026-10", "月末全付", false,
                List.of(lineWithCombo(comboId, "语音转写", "条", 2, 10))));
        assertThat(code(second)).as(second).isEqualTo("OK");
    }

    private long comboIdOf(long pid, String type, String unit) {
        return jdbc.queryForObject("select id from prj_pricing where project_id = ? and supplier_id is null "
                + "and data_type = ? and unit = ? and deleted = false limit 1", Long.class, pid, type, unit);
    }

    private Map<String, Object> lineWithCombo(long comboId, String type, String unit, int qty, double price) {
        return Map.of("comboId", String.valueOf(comboId), "type", type, "unit", unit, "stage", "",
                "qty", qty, "price", price, "amount", qty * price, "bonus", 0, "note", "");
    }

    private String createDraft(List<Map<String, Object>> lines) {
        String out = post("/api/settle/create", applyBody("PRJ-SN", "S-9101", "2026-09", "2026-10", "月末全付", true, lines));
        assertThat(code(out)).as(out).isEqualTo("OK");
        return JsonPath.parse(out).read("$.data.id", String.class);
    }
}
