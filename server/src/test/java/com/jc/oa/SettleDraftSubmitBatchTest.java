package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** 批量提交草稿 (/draft-submit-batch): 跨批一次提交、批内展开、同事务全或无与报错点名。 */
class SettleDraftSubmitBatchTest extends SettleChainSupport {

    private long projectId;

    @BeforeEach
    void seedFixtures() {
        insertSup(9101, "批量草稿供应商甲", "张三", "4402****9101");
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        insertSup(9102, "批量草稿供应商乙", "李四", "4402****9102");
        projectId = insertProject(9101, "PRJ-BDB", "批量草稿项目");
        insertSupItem(projectId, 9101, "语音转写", "条", "");
        insertSupItem(projectId, 9102, "语音转写", "条", "");
    }

    @Test
    @DisplayName("多批草稿一次提交: 批次整批展开 + 去重, 全部到待商务并各留一条 PM 提交")
    void draftSubmitBatchSubmitsAllSelectedBatches() {
        List<String> first = createBatchDraft(9101, 9102);
        List<String> second = createBatchDraft(9101);
        String out = post("/api/settle/draft-submit-batch", Map.of("ids",
                List.of(first.get(0), first.get(1), second.get(0))));
        assertThat(code(out)).as(out).isEqualTo("OK");
        assertThat(JsonPath.parse(out).read("$.data.updated", Integer.class)).isEqualTo(3);
        for (String code : List.of(first.get(0), first.get(1), second.get(0))) {
            assertThat(applyStatus(code)).isEqualTo(1);
            assertThat(stepCount(code, "PM 提交", 1, 1)).isEqualTo(1);
        }
    }

    @Test
    @DisplayName("任一行入链闸不过 → 同事务全或无: 整次拒、所有批留草稿, 报错点名批次/单号/供应商/原因")
    void draftSubmitBatchIsAllOrNothingAndNamesOffendingRow() {
        List<String> first = createBatchDraft(9101, 9102);
        List<String> second = createBatchDraft(9101);
        revokePortalAccount(9102, false);
        String out = post("/api/settle/draft-submit-batch", Map.of("ids",
                List.of(first.get(0), second.get(0))));
        assertThat(code(out)).isEqualTo("STL-0043");
        String msg = message(out);
        assertThat(msg).contains(applyBatch(first.get(0)))
                .contains(first.get(1))
                .contains("批量草稿供应商乙")
                .contains("还没有系统账号");
        for (String code : List.of(first.get(0), first.get(1), second.get(0))) {
            assertThat(applyStatus(code)).isZero();
            assertThat(totalStepCount(code)).isZero();
        }
    }

    @Test
    @DisplayName("选中含非草稿 → 整次拒并点名非草稿那行, 草稿不受影响")
    void draftSubmitBatchRejectsNonDraftAndWrapsContext() {
        List<String> draft = createBatchDraft(9101);
        insertApply(9311, "SA-2612-ND1", 9101, "批量草稿供应商甲", projectId, "2026-11", 1, 1,
                "镇江嘉创", 3, "100");
        insertLine(9311, "语音转写", "条", "10", "10", "100", "0");
        String out = post("/api/settle/draft-submit-batch", Map.of("ids",
                List.of(draft.get(0), "SA-2612-ND1")));
        assertThat(code(out)).isEqualTo("STL-0002");
        assertThat(message(out)).contains("SA-2612-ND1").contains("批量草稿供应商甲")
                .contains("当前状态不允许该操作");
        assertThat(applyStatus(draft.get(0))).isZero();
        assertThat(totalStepCount(draft.get(0))).isZero();
    }


    @Test
    @DisplayName("锁批阶段失败 (不存在/分叉批) 也带所选编号上下文")
    void lockBatchesFailureNamesRequestedIds() {
        String out = post("/api/settle/draft-submit-batch", Map.of("ids", List.of("SA-NOPE")));
        assertThat(code(out)).isEqualTo("STL-0001");
        assertThat(message(out)).contains("所选批次").contains("SA-NOPE").contains("结算单/申请不存在");
    }

    @SuppressWarnings("unchecked")
    private List<String> createBatchDraft(long... supIds) {
        List<Map<String, Object>> items = java.util.Arrays.stream(supIds)
                .mapToObj(id -> applyBody("PRJ-BDB", "S-%04d".formatted((int) id), "2026-11", "2026-12",
                        "月末全付", true, List.of(line("语音转写", 10, 10))))
                .toList();
        String out = post("/api/settle/create-batch", Map.of("items", items));
        assertThat(code(out)).as(out).isEqualTo("OK");
        return ((List<Map<String, Object>>) JsonPath.parse(out).read("$.data"))
                .stream().map(r -> String.valueOf(r.get("id"))).toList();
    }

    private int applyStatus(String code) {
        Integer status = jdbc.queryForObject(
                "select status from settle_apply where code = ?", Integer.class, code);
        return status == null ? -1 : status;
    }

    private long stepCount(String code, String node, int action, int version) {
        return jdbc.queryForObject("select count(*) from settle_apply_step s "
                + "join settle_apply a on a.id = s.apply_id where a.code = ? and s.node = ? "
                + "and s.action = ? and s.version = ?", Long.class, code, node, action, version);
    }

    private long totalStepCount(String code) {
        return jdbc.queryForObject("select count(*) from settle_apply_step s "
                + "join settle_apply a on a.id = s.apply_id where a.code = ?", Long.class, code);
    }

    private String applyBatch(String code) {
        return jdbc.queryForObject("select batch_code from settle_apply where code = ?",
                String.class, code);
    }
}
