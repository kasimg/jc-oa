package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 计价项停用与恢复 (ticket 02): 客户侧按客户结算引用、执行侧按完成量/申请/基地任务分别判定;
 * 停用父行后父行及下属明细退出新结算候选但保留挂载与历史; 单独停用的子项在恢复父行后仍停用;
 * 启停留下前后状态、时间与经办人台账.
 */
@SuppressWarnings("unchecked")
class PricingAvailabilityTest extends PricingAvailabilitySupport {

    private static final String T1 = "语音转写";
    private static final String U1 = "条";
    private static final String T2 = "文本情感";
    private static final String U2 = "张";

    private record Scenario(String code, String name, String cs, String stage, String cp, String d1,
            String d2, String sup) {
    }

    private Scenario setup(String label, long supId) {
        String stage = label + sfx;
        String cs = saveStage(label + "客户" + sfx, List.of(stage));
        String name = label + "项目" + sfx;
        String created = createFlat(name, List.of(cs), List.of(
                row(cs, T1, U1, null, 10, 100, 2, null, List.of(
                        detail(stage, T1, U1, 5, 0),
                        detail(stage, T2, U2, 4, 0)))));
        assertThat(code(created)).as(created).isEqualTo("OK");
        String code = read(created, "$.data.id", String.class);
        String cp = read(created, "$.data.pricingRows[0].id", String.class);
        String d1 = read(created, "$.data.pricingRows[0].stages[0].details[0].id", String.class);
        String d2 = read(created, "$.data.pricingRows[0].stages[0].details[1].id", String.class);
        String mounted = mount(code, supId, label + "供应商" + sfx, List.of(
                mountItem(d1, T1, U1, stage, 3), mountItem(d2, T2, U2, stage, 4)));
        assertThat(code(mounted)).as(mounted).isEqualTo("OK");
        return new Scenario(code, name, cs, stage, cp, d1, d2, "S-" + supId);
    }

    private String update(Scenario s, boolean rowDisabled, boolean d1Disabled, boolean d2Disabled) {
        return post("/api/project/update", updateFlat(s.code(), s.name(), List.of(s.cs()), List.of(
                rowWithId(s.cp(), s.cs(), T1, U1, null, 10, 100, 2, null, List.of(
                        detailWithId(s.d1(), s.stage(), T1, U1, 5, 0, d1Disabled),
                        detailWithId(s.d2(), s.stage(), T2, U2, 4, 0, d2Disabled)), rowDisabled)), false));
    }

    @Test
    void disableCustomerRowRemovesRowAndChildrenFromCandidatesButKeepsMountsAndHistory() {
        Scenario s = setup("可用", 8805);
        String initial = get("/api/project/" + s.code());
        assertThat(read(initial, "$.data.rows[0].pricingRows[0].disabled", Boolean.class)).isFalse();
        assertThat(settleCandidateIds(s.code(), "2026-12")).containsExactly(s.cp());
        assertThat(code(applyDraft(s.code(), s.sup(), s.d1(), s.stage(), T1, U1))).isEqualTo("OK");

        String disabled = update(s, true, false, false);
        assertThat(code(disabled)).as(disabled).isEqualTo("OK");
        assertThat(read(disabled, "$.data.pricingRows[0].available", Boolean.class)).isFalse();
        assertThat(read(disabled, "$.data.pricingRows[0].stages[0].details[0].available", Boolean.class))
                .isFalse();
        assertThat(read(disabled, "$.data.pricingRows[0].stages[0].details[1].available", Boolean.class))
                .isFalse();
        assertThat(list(disabled, "$.data.parties[0].items")).isNotEmpty();
        assertThat(settleCandidateIds(s.code(), "2026-12")).isEmpty();
        assertThat(code(applyDraft(s.code(), s.sup(), s.d1(), s.stage(), T1, U1))).isEqualTo("STL-0025");
        assertThat(jdbc.queryForObject("select disabled from prj_pricing where id = ?::bigint",
                Boolean.class, s.d1())).isFalse();
        assertHistory(s, true);

        String restored = update(s, false, false, false);
        assertThat(code(restored)).as(restored).isEqualTo("OK");
        assertThat(read(restored, "$.data.pricingRows[0].available", Boolean.class)).isTrue();
        assertThat(read(restored, "$.data.pricingRows[0].stages[0].details[0].available", Boolean.class))
                .isTrue();
        assertThat(settleCandidateIds(s.code(), "2026-12")).containsExactly(s.cp());
        assertThat(code(applyDraft(s.code(), s.sup(), s.d1(), s.stage(), T1, U1))).isEqualTo("OK");
        assertHistory(s, false);
    }

    private void assertHistory(Scenario s, boolean disabled) {
        Map<String, Object> cpRow = historyRows("?project=" + s.code() + "&entryKind=customer_pricing").stream()
                .filter(r -> s.cp().equals(r.get("customerPricingId"))).findFirst().orElseThrow();
        Map<String, Object> cpSnap = (Map<String, Object>) cpRow.get("snapshot");
        assertThat(cpSnap).containsEntry("disabled", disabled)
                .containsEntry("available", !disabled)
                .containsEntry("previousDisabled", !disabled);
        assertThat(cpRow.get("operatorName")).isEqualTo(SMOKE_NAME);
        assertThat(String.valueOf(cpRow.get("effectiveAt"))).isNotBlank();
        Map<String, Object> detailRow = historyRows("?project=" + s.code() + "&entryKind=execution_detail")
                .stream().filter(r -> s.d1().equals(r.get("executionDetailId"))).findFirst().orElseThrow();
        Map<String, Object> detailSnap = (Map<String, Object>) detailRow.get("snapshot");
        assertThat(detailSnap).containsEntry("disabled", false).containsEntry("available", !disabled);
    }

    @Test
    void disableChildOnlyKeepsCustomerAndSiblingsAndRestoreParentKeepsChildDisabled() {
        Scenario s = setup("子项", 8806);
        String childOff = update(s, false, true, false);
        assertThat(code(childOff)).as(childOff).isEqualTo("OK");
        assertThat(read(childOff, "$.data.pricingRows[0].available", Boolean.class)).isTrue();
        assertChildStates(childOff, true, false, true);
        assertThat(settleCandidateIds(s.code(), "2026-12")).containsExactly(s.cp());
        assertThat(code(applyDraft(s.code(), s.sup(), s.d1(), s.stage(), T1, U1))).isEqualTo("STL-0025");
        assertThat(code(applyDraft(s.code(), s.sup(), s.d2(), s.stage(), T2, U2))).isEqualTo("OK");

        String parentOff = update(s, true, true, false);
        assertThat(code(parentOff)).as(parentOff).isEqualTo("OK");
        assertThat(settleCandidateIds(s.code(), "2026-12")).isEmpty();
        assertChildStates(parentOff, true, false, false);

        String parentOn = update(s, false, true, false);
        assertThat(code(parentOn)).as(parentOn).isEqualTo("OK");
        assertThat(read(parentOn, "$.data.pricingRows[0].available", Boolean.class)).isTrue();
        assertChildStates(parentOn, true, false, true);
        assertThat(settleCandidateIds(s.code(), "2026-12")).containsExactly(s.cp());
        assertThat(code(applyDraft(s.code(), s.sup(), s.d1(), s.stage(), T1, U1))).isEqualTo("STL-0025");
        assertThat(code(applyDraft(s.code(), s.sup(), s.d2(), s.stage(), T2, U2))).isEqualTo("OK");
    }

    private static void assertChildStates(String json, boolean d1Off, boolean d1Available,
            boolean d2Available) {
        assertThat(read(json, "$.data.pricingRows[0].stages[0].details[0].disabled", Boolean.class))
                .isEqualTo(d1Off);
        assertThat(read(json, "$.data.pricingRows[0].stages[0].details[0].available", Boolean.class))
                .isEqualTo(d1Available);
        assertThat(read(json, "$.data.pricingRows[0].stages[0].details[1].disabled", Boolean.class))
                .isFalse();
        assertThat(read(json, "$.data.pricingRows[0].stages[0].details[1].available", Boolean.class))
                .isEqualTo(d2Available);
    }
}
