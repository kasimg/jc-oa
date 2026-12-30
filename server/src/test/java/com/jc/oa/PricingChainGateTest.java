package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 计价配置新逻辑下游闸与兼容验收 (2026-12-16, 依据 docs/任务计划-计价全链测试-2026-12-16.md §3.1):
 * 空平铺计价 → 结算 STL-0020; 未挂载/不存在 comboId → STL-0025; 缺 comboId 走 legacy 三键回退;
 * 供应商时段价 range-save/range-del 按 comboId 定位 (新键) 与删空 ap=null。
 */
public class PricingChainGateTest extends PricingChainSupport {

    @Test
    void settleGatesFollowFlatCombosAndLegacyFallback() {
        s1 = "链闸" + sfx;
        csA = saveStage("链闸客户" + sfx, List.of(s1));
        String empty = createFlat("计价链空项目" + sfx, List.of(csA), List.of());
        assertThat(code(empty)).as(empty).isEqualTo("OK");
        projCode = read(empty, "$.data.id", String.class);
        assertThat(code(post("/api/settle/create", applyBody(line(null, "语音转写", "条", s1, 1, 1)))))
                .isEqualTo("STL-0020");
        s1 = "链闸二" + sfx;
        csA = saveStage("链闸客户二" + sfx, List.of(s1));
        String created = createFlat("计价链闸项目" + sfx, List.of(csA), List.of(
                row(csA, "语音转写", "条", null, 10, 100, 12, null, List.of(price(s1, 6, 0))),
                row(csA, "文本情感", "张", null, 8, 50, 3, null, List.of(price(s1, 5, 0)))));
        assertThat(code(created)).as(created).isEqualTo("OK");
        projCode = read(created, "$.data.id", String.class);
        comboA1 = read(created, "$.data.pricingRows[0].stages[0].comboId", String.class);
        comboB = read(created, "$.data.pricingRows[1].stages[0].comboId", String.class);
        assertThat(code(post("/api/project/party-add", Map.of("id", projCode, "sup", "S-9101",
                "items", List.of(item(comboA1, s1, 2)))))).isEqualTo("OK");
        assertGatesAndLegacyFallback();
        supplierRangeOpsFollowComboId();
    }

    private void assertGatesAndLegacyFallback() {
        String unmounted = post("/api/settle/create", applyBody(line(comboB, "文本情感", "张", s1, 1, 5)));
        assertThat(code(unmounted)).isEqualTo("STL-0025");
        assertThat(message(unmounted)).isEqualTo("「" + comboB + "」的计价组合不在该供应商的项目计价里");
        String unknown = post("/api/settle/create", applyBody(line("999999999", "语音转写", "条", s1, 1, 1)));
        assertThat(code(unknown)).isEqualTo("STL-0025");
        String legacy = post("/api/settle/create", applyBody(line(null, "语音转写", "条", s1, 2, 3)));
        assertThat(code(legacy)).as(legacy).isEqualTo("OK");
    }

    private void supplierRangeOpsFollowComboId() {
        Map<String, Object> combo = Map.of("type", "语音转写", "unit", "条", "stage", s1, "comboId", comboA1);
        String clearedStart = post("/api/project/range-del", Map.of("id", projCode, "sup", "S-9101",
                "combo", combo, "idx", 0, "reason", "取消起始区间"));
        assertThat(code(clearedStart)).as(clearedStart).isEqualTo("OK");
        assertThat(list(clearedStart, "$.data.parties[0].items[0].ranges")).isEmpty();
        assertThat(mapAt(clearedStart, "$.data.parties[0].items[0]").get("ap")).isNull();
        String added = post("/api/project/range-save", Map.of("id", projCode, "sup", "S-9101", "combo", combo,
                "range", Map.of("ap", 2.2, "from", "2026-01-01", "to", "2026-06-30", "note", "启动价")));
        assertThat(code(added)).as(added).isEqualTo("OK");
        String appended = post("/api/project/range-save", Map.of("id", projCode, "sup", "S-9101", "combo", combo,
                "range", Map.of("ap", 2.6, "from", "2026-07-01", "to", "2026-12-31", "note", "调价"),
                "reason", "二次调价"));
        assertThat(list(appended, "$.data.parties[0].items[0].ranges")).hasSize(2);
        String removed = post("/api/project/range-del", Map.of("id", projCode, "sup", "S-9101",
                "combo", combo, "idx", 1, "reason", "取消区间"));
        assertThat(code(removed)).as(removed).isEqualTo("OK");
        assertThat(read(removed, "$.data.parties[0].items[0].ranges[0].ap", String.class))
                .isEqualTo("2.2");
    }
}
