package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 已结算后驳回集成测试 (/api/settle/reject 放行 status=5): 整批回退 ver+1 + 留痕「财务驳回」+ 通知;
 * 批内挂在用结算单拒 STL-0045; 已退回单不算在用; 供应商会话对已结算拒; 草稿/已回退 STL-0002;
 * 被驳后申请可照常修改重提。
 */
class SettleAfterSettleRejectTest extends SettleChainSupport {

    @BeforeEach
    void seedFixtures() {
        insertSup(9101, "后驳供应商", "张三", "4402****9101");
        insertProject(9101, "PRJ-RJ", "后驳项目");
        insertSupItem(9101, 9101, "语音转写", "条", "");
    }

    @Test
    @SuppressWarnings("unchecked")
    void rejectsWholeSettledBatchWithFinanceNodeAndNotice() {
        settled(9301, "SA-2612-R01", "400");
        settled(9302, "SA-2612-R02", "500");
        jdbc.update("update settle_apply set batch_code = 'BT-2612-R1' where id in (9301, 9302)");
        String out = post("/api/settle/reject", Map.of("id", "SA-2612-R01", "note", "金额有误"));
        assertThat(code(out)).isEqualTo("OK");
        for (String code : List.of("SA-2612-R01", "SA-2612-R02")) {
            Map<String, Object> row = applyRow(code);
            assertThat(row).containsEntry("state", "已回退").containsEntry("ver", 2).containsEntry("note", "金额有误");
            List<Map<String, Object>> steps = (List<Map<String, Object>>) row.get("steps");
            assertThat(steps.get(steps.size() - 1)).containsEntry("node", "财务驳回")
                    .containsEntry("role", "财务").containsEntry("ok", false)
                    .containsEntry("who", SMOKE_NAME).containsEntry("note", "金额有误");
        }
        assertThat(jdbc.queryForObject("select count(*) from settle_apply_step where node = '财务驳回' "
                + "and action = 3 and comment = '金额有误' and operator_name = ? and apply_id in (9301, 9302)",
                Integer.class, SMOKE_NAME)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select remark from settle_apply where id = 9301", String.class))
                .isEqualTo("金额有误");
        List<String> notices = jdbc.queryForList("select content from sys_message where msg_type = 'settle_rejected' "
                + "and content like ?", String.class, "%SA-2612-R01%");
        assertThat(notices).anyMatch(c -> c.contains("财务驳回") && c.contains("金额有误"));
    }

    @Test
    void rejectsWhenApplyBoundToActiveBillButAllowsReturnedBill() {
        settled(9311, "SA-2612-R11", "400");
        insertBill(9511, "SB-2612-R11", 9101, "后驳供应商", "2026-12", "400", "400", "0", 1, null, null);
        insertBillApply(9511, 9311);
        String out = post("/api/settle/reject", Map.of("id", "SA-2612-R11", "note", "金额有误"));
        assertThat(code(out)).isEqualTo("STL-0045");
        assertThat(message(out)).isEqualTo("这批申请已挂在结算单上，请先作废结算单再驳回");
        assertThat(jdbc.queryForObject("select status from settle_apply where id = 9311", Integer.class))
                .isEqualTo(5);
        assertThat(jdbc.queryForObject("select version from settle_apply where id = 9311", Integer.class))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from settle_apply_step where apply_id = 9311",
                Integer.class)).isZero();

        settled(9312, "SA-2612-R12", "400");
        insertBill(9512, "SB-2612-R12", 9101, "后驳供应商", "2026-11", "400", "400", "0", 7, null, null);
        insertBillApply(9512, 9312);
        assertThat(code(post("/api/settle/reject", Map.of("id", "SA-2612-R12", "note", "已退回可驳"))))
                .isEqualTo("OK");
        assertThat(applyRow("SA-2612-R12")).containsEntry("state", "已回退").containsEntry("ver", 2);
    }

    @Test
    void supplierSessionAndOtherStatesBlocked() {
        settled(9321, "SA-2612-R21", "400");
        String sup = supplierRoleSession("after_sup", "后驳供应商号", 9101, "[\"act:settle.reject\"]");
        assertThat(code(postAs(sup, "/api/settle/reject", Map.of("id", "SA-2612-R21", "note", "门户驳"))))
                .isEqualTo("STL-0002");
        insertApply(9322, "SA-2612-R22", 9101, "后驳供应商", 9101, "2026-12", 0, 1, "镇江嘉创", 3, "100");
        assertThat(code(post("/api/settle/reject", Map.of("id", "SA-2612-R22", "note", "草稿"))))
                .isEqualTo("STL-0002");
        insertApply(9323, "SA-2612-R23", 9101, "后驳供应商", 9101, "2026-12", 6, 2, "镇江嘉创", 3, "100");
        assertThat(code(post("/api/settle/reject", Map.of("id", "SA-2612-R23", "note", "已回退"))))
                .isEqualTo("STL-0002");
    }

    @Test
    void rejectedSettledApplyCanResubmit() {
        settled(9331, "SA-2612-R31", "400");
        insertLine(9331, "语音转写", "条", "10", "40", "400", "0");
        assertThat(code(post("/api/settle/reject", Map.of("id", "SA-2612-R31", "note", "改数量"))))
                .isEqualTo("OK");
        String out = post("/api/settle/resubmit", Map.of("id", "SA-2612-R31"));
        assertThat(code(out)).isEqualTo("OK");
        assertThat(applyRow("SA-2612-R31")).containsEntry("state", "待商务审批").containsEntry("ver", 2);
    }

    private void settled(long id, String code, String amount) {
        insertApply(id, code, 9101, "后驳供应商", 9101, "2026-12", 5, 1, "镇江嘉创", 3, amount);
    }
}
