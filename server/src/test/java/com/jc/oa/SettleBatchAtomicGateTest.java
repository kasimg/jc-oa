package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** 整批原子流转 S8–S14 (计划档 §3.1): 草稿提交/撤回/删除/重提、旧版本确认失效、读侧键、单张批、分叉批与负例。 */
@Tag("data-safety")
public class SettleBatchAtomicGateTest extends SettleBatchAtomicBase {

    private static final List<String> APPLY_ROW_KEYS = List.of("id", "at", "pm", "sup", "supplierName",
            "proj", "month", "payMonth", "payer", "way", "state", "ver", "note", "steps", "lines",
            "batch", "supAccount", "attachments", "supplierConfirmed");

    @Test
    @DisplayName("S8 草稿批: draft-submit 整批到 1 → withdraw 整批回 0 → draft-delete 整批物理删 updated=2")
    @SuppressWarnings("unchecked")
    void s8DraftSubmitWithdrawAndDeleteWholeBatch() {
        String[] c = createBatchBoth(true);
        assertThat(applyStatus(c[0])).isZero();
        assertThat(code(post("/api/settle/draft-submit", Map.of("id", c[0])))).isEqualTo("OK");
        assertThat(applyStatus(c[0])).isEqualTo(1);
        assertThat(applyStatus(c[1])).isEqualTo(1);
        assertThat(stepCount(c[0], "PM 提交", 1, 1)).isEqualTo(1);
        assertThat(stepCount(c[1], "PM 提交", 1, 1)).isEqualTo(1);
        assertThat(code(post("/api/settle/withdraw", Map.of("id", c[1])))).isEqualTo("OK");
        assertThat(applyStatus(c[0])).isZero();
        assertThat(applyStatus(c[1])).isZero();
        assertThat(stepCount(c[0], "PM 撤回", 4, 1)).isEqualTo(1);
        assertThat(stepCount(c[1], "PM 撤回", 4, 1)).isEqualTo(1);
        String out = post("/api/settle/draft-delete", Map.of("ids", List.of(c[0])));
        assertThat(code(out)).isEqualTo("OK");
        assertThat(JsonPath.parse(out).read("$.data.updated", Integer.class)).isEqualTo(2);
        Long left = jdbc.queryForObject("select count(*) from settle_apply where code in (?, ?)",
                Long.class, c[0], c[1]);
        assertThat(left).isZero();
        Long lines = jdbc.queryForObject("select count(*) from settle_apply_line l "
                + "where not exists (select 1 from settle_apply a where a.id = l.apply_id)", Long.class);
        assertThat(lines).isZero();
    }

    @Test
    @DisplayName("S9 整批 6 后对 A resubmit → 整批到 1, 各留一条 PM 提交·修改后重新提交")
    void s9ResubmitWholeBatch() {
        String[] c = createBatchBoth(false);
        assertThat(code(postAs(bizUser, "/api/settle/reject", Map.of("id", c[0], "note", "打回"))))
                .isEqualTo("OK");
        assertThat(code(post("/api/settle/resubmit", Map.of("id", c[0])))).isEqualTo("OK");
        for (String code : c) {
            assertThat(applyStatus(code)).isEqualTo(1);
            assertThat(applyVersion(code)).isEqualTo(2);
            assertThat(stepCount(code, "PM 提交", 5, 2)).isEqualTo(1);
            Long resubmitNote = jdbc.queryForObject("select count(*) from settle_apply_step s "
                    + "join settle_apply a on a.id = s.apply_id where a.code = ? "
                    + "and s.comment = '修改后重新提交'", Long.class, code);
            assertThat(resubmitNote).isEqualTo(1);
        }
    }

    @Test
    @DisplayName("S10 驳回后重提: 旧版本确认不计, B 先确认只算 B, A 再确认才整批到 3")
    void s10OldVersionConfirmationDoesNotCount() {
        String[] c = createBatchBoth(false);
        assertThat(code(postAs(bizUser, "/api/settle/pass", Map.of("id", c[0])))).isEqualTo("OK");
        assertThat(code(postAs(supA, "/api/settle/pass", Map.of("id", c[0], "who", SUP_A_CONTACT))))
                .isEqualTo("OK");
        assertThat(stepCount(c[0], "供应商确认", 2, 1)).isEqualTo(1);
        assertThat(applyStatus(c[0])).isEqualTo(2);
        assertThat(code(postAs(bizUser, "/api/settle/reject", Map.of("id", c[0], "note", "版本二"))))
                .isEqualTo("STL-0019");
        assertThat(code(post("/api/settle/reject", Map.of("id", c[0], "note", "版本二"))))
                .isEqualTo("OK");
        assertThat(applyVersion(c[0])).isEqualTo(2);
        assertThat(code(post("/api/settle/resubmit", Map.of("id", c[0])))).isEqualTo("OK");
        assertThat(code(postAs(bizUser, "/api/settle/pass", Map.of("id", c[0])))).isEqualTo("OK");
        assertThat(code(postAs(supB, "/api/settle/pass", Map.of("id", c[1], "who", SUP_B_CONTACT))))
                .isEqualTo("OK");
        assertThat(applyStatus(c[0])).isEqualTo(2);
        assertThat(applyStatus(c[1])).isEqualTo(2);
        assertThat(applyRowFromApi(c[1])).containsEntry("supplierConfirmed", true);
        assertThat(applyRowFromApi(c[0])).containsEntry("supplierConfirmed", false);
        assertThat(stepCount(c[0], "供应商确认", 2, 2)).isZero();
        assertThat(stepCount(c[0], "供应商确认", 2, 1)).isEqualTo(1);
        assertThat(code(postAs(supA, "/api/settle/pass", Map.of("id", c[0], "who", SUP_A_CONTACT))))
                .isEqualTo("OK");
        assertThat(applyStatus(c[0])).isEqualTo(3);
        assertThat(applyStatus(c[1])).isEqualTo(3);
        assertThat(messageCount(TPL_GM, gmUserId, c[0])).isEqualTo(1);
    }

    @Test
    @DisplayName("S11 读侧键集末尾 supplierConfirmed: 状态 2 且本版本有留痕才 true, 其余恒 false")
    @SuppressWarnings("unchecked")
    void s11ReadShapeAndSupplierConfirmedFlag() {
        String[] c = createBatchBoth(false);
        String passOut = postAs(bizUser, "/api/settle/pass", Map.of("id", c[0]));
        Map<String, Object> passRow = JsonPath.parse(passOut).read("$.data");
        assertThat(passRow.keySet()).containsExactlyElementsOf(APPLY_ROW_KEYS);
        assertThat(passRow).containsEntry("supplierConfirmed", false);
        String confirmOut = postAs(supA, "/api/settle/pass", Map.of("id", c[0], "who", SUP_A_CONTACT));
        Map<String, Object> confirmRow = JsonPath.parse(confirmOut).read("$.data");
        assertThat(confirmRow.keySet()).containsExactlyElementsOf(APPLY_ROW_KEYS);
        assertThat(confirmRow).containsEntry("supplierConfirmed", true);
        List<Map<String, Object>> applies = JsonPath.parse(get("/api/settleApplies")).read("$.data.rows");
        Map<String, Object> rowA = findRow(applies, c[0]);
        Map<String, Object> rowB = findRow(applies, c[1]);
        assertThat(rowA.keySet()).containsExactlyElementsOf(APPLY_ROW_KEYS);
        assertThat(rowB.keySet()).containsExactlyElementsOf(APPLY_ROW_KEYS);
        assertThat(rowA).containsEntry("supplierConfirmed", true);
        assertThat(rowB).containsEntry("supplierConfirmed", false);
        List<Map<String, Object>> mine = JsonPath.parse(get("/api/mySettleApplies"))
                .read("$.data.rows");
        assertThat(findRow(mine, c[0]).keySet()).containsExactlyElementsOf(APPLY_ROW_KEYS);
        assertThat(findRow(mine, c[0])).containsEntry("supplierConfirmed", true);
        assertThat(findRow(mine, c[1])).containsEntry("supplierConfirmed", false);
        String bOut = postAs(supB, "/api/settle/pass", Map.of("id", c[1], "who", SUP_B_CONTACT));
        Map<String, Object> bRow = JsonPath.parse(bOut).read("$.data");
        // 供应商会话响应走门户投影词 (state 仅五词); 内部态由 admin 读口/_status 核
        assertThat(bRow.keySet()).containsExactlyElementsOf(APPLY_ROW_KEYS);
        assertThat(bRow).containsEntry("state", "已确认").containsEntry("supplierConfirmed", false);
        assertThat(applyRowFromApi(c[0])).containsEntry("state", "待总经办审批")
                .containsEntry("supplierConfirmed", false);
    }

    @Test
    @DisplayName("S12 单张批 (无 batch_code) 门户确认即到 3, 留痕一条")
    void s12SingleRowBatchConfirmAdvances() {
        insertApply(9311, "SA-BTA-S12", 9101, "批原子供应商甲", projectId, "2026-11", 2, 1,
                "镇江嘉创", 3, "100");
        insertLine(9311, "内容审核", "条", "100", "1", "100", "0");
        assertThat(applyBatch("SA-BTA-S12")).isNull();
        String out = postAs(supA, "/api/settle/pass",
                Map.of("id", "SA-BTA-S12", "who", SUP_A_CONTACT));
        assertThat(code(out)).isEqualTo("OK");
        assertThat(applyStatus("SA-BTA-S12")).isEqualTo(3);
        assertThat(stepCount("SA-BTA-S12", "供应商确认", 2, 1)).isEqualTo(1);
        Map<String, Object> row = JsonPath.parse(out).read("$.data");
        assertThat(row).containsEntry("state", "已确认").containsEntry("supplierConfirmed", false);
        assertThat(applyRow("SA-BTA-S12")).containsEntry("state", "待总经办审批")
                .containsEntry("supplierConfirmed", false);
    }

    @Test
    @DisplayName("S13 历史分叉批: 任一整批动作拒 STL-0002, 状态/留痕/通知全不变")
    void s13SplitBatchRejectsWholeBatchActions() {
        insertApply(9311, "SA-BTA-F01", 9101, "批原子供应商甲", projectId, "2026-11", 2, 1,
                "镇江嘉创", 3, "100");
        insertApply(9312, "SA-BTA-F02", 9102, "批原子供应商乙", projectId, "2026-11", 3, 1,
                "镇江嘉创", 3, "100");
        jdbc.update("update settle_apply set batch_code = 'BT-FORK' where id in (9311, 9312)");
        String a = "SA-BTA-F01";
        String b = "SA-BTA-F02";
        assertThat(code(post("/api/settle/pass", Map.of("id", a)))).isEqualTo("STL-0002");
        assertThat(code(post("/api/settle/pass", Map.of("id", b)))).isEqualTo("STL-0002");
        assertThat(code(post("/api/settle/reject", Map.of("id", a, "note", "x")))).isEqualTo("STL-0002");
        assertThat(code(post("/api/settle/resubmit", Map.of("id", b)))).isEqualTo("STL-0002");
        assertThat(code(post("/api/settle/withdraw", Map.of("id", a)))).isEqualTo("STL-0002");
        assertThat(code(post("/api/settle/draft-submit", Map.of("id", b)))).isEqualTo("STL-0002");
        assertThat(applyStatus(a)).isEqualTo(2);
        assertThat(applyStatus(b)).isEqualTo(3);
        assertThat(applyVersion(a)).isEqualTo(1);
        assertThat(applyVersion(b)).isEqualTo(1);
        assertThat(totalStepCount(a)).isZero();
        assertThat(totalStepCount(b)).isZero();
        String types = "'" + String.join("','", TPL_SUBMITTED, TPL_SUP_CONFIRM, TPL_GM, TPL_FIN,
                TPL_DONE, TPL_REJECTED) + "'";
        Long msgs = jdbc.queryForObject("select count(*) from sys_message where msg_type in ("
                + types + ")", Long.class);
        assertThat(msgs).isZero();
    }

    @Test
    @DisplayName("S14 乙供应商探甲行 /pass → STL-0001; 链上态空意见 /reject → STL-0003 且整批不变")
    void s14NegativeGatesLeaveWholeBatchUntouched() {
        String[] c = createBatchBoth(false);
        assertThat(code(postAs(bizUser, "/api/settle/pass", Map.of("id", c[0])))).isEqualTo("OK");
        assertThat(code(postAs(supB, "/api/settle/pass", Map.of("id", c[0], "who", SUP_B_CONTACT))))
                .isEqualTo("STL-0001");
        assertThat(applyStatus(c[0])).isEqualTo(2);
        assertThat(applyStatus(c[1])).isEqualTo(2);
        assertThat(stepCount(c[0], "供应商确认", 2, 1)).isZero();
        assertThat(stepCount(c[1], "供应商确认", 2, 1)).isZero();
        assertThat(messageCount(TPL_GM, gmUserId, c[0])).isZero();
        String[] d = createBatchBoth(false);
        long beforeA = totalStepCount(d[0]);
        long beforeB = totalStepCount(d[1]);
        assertThat(code(postAs(bizUser, "/api/settle/reject", Map.of("id", d[0], "note", "   "))))
                .isEqualTo("STL-0003");
        assertThat(applyStatus(d[0])).isEqualTo(1);
        assertThat(applyStatus(d[1])).isEqualTo(1);
        assertThat(applyVersion(d[0])).isEqualTo(1);
        assertThat(totalStepCount(d[0])).isEqualTo(beforeA);
        assertThat(totalStepCount(d[1])).isEqualTo(beforeB);
        assertThat(messageCount(TPL_REJECTED, smokeUserId, d[0])).isZero();
    }

    private static Map<String, Object> findRow(List<Map<String, Object>> rows, String code) {
        return rows.stream().filter(r -> code.equals(r.get("id"))).findFirst().orElseThrow();
    }
}
