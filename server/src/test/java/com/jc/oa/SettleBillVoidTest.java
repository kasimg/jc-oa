package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 结算单作废集成测试 (/api/settle/bill-void): 待上传/待财务确认/待付款/已驳回四态正例
 * (删关联、置已退回、意见、留痕、通知、可重新成单); 已付清单 STL-0047; 其它五态 STL-0002;
 * 意见空 STL-0003; 写闸权限点。
 */
class SettleBillVoidTest extends SettleChainSupport {

    @BeforeEach
    void seedFixtures() {
        insertSup(9101, "作废供应商", "张三", "4402****9101");
        insertProject(9101, "PRJ-VD", "作废项目");
    }

    @Test
    void voidsAllFourStatesAndReleasesApplies() {
        int[] states = {0, 1, 2, 5};
        for (int i = 0; i < states.length; i++) {
            long applyId = 9301 + i;
            long billId = 9501 + i;
            String code = "SB-2612-V0" + (i + 1);
            String applyCode = "SA-2612-V0" + (i + 1);
            insertApply(applyId, applyCode, 9101, "作废供应商", 9101, "2026-12", 5, 1, "镇江嘉创", 3, "1000");
            String payMonth = String.format("2026-%02d", 12 - i);
            insertBill(billId, code, 9101, "作废供应商", payMonth, "1000", "1000", "0", states[i], null, null);
            insertBillApply(billId, applyId);

            String out = post("/api/settle/bill-void", Map.of("id", code, "note", "账户变更作废" + i));
            assertThat(code(out)).as("state " + states[i]).isEqualTo("OK");
            Map<String, Object> row = data(out);
            assertThat(row).containsEntry("state", "已退回").containsEntry("rejectNote", "账户变更作废" + i);
            assertThat(jdbc.queryForObject("select status from settle_bill where id = ?", Integer.class, billId))
                    .isEqualTo(7);
            assertThat(jdbc.queryForObject("select count(*) from settle_bill_apply where bill_id = ?",
                    Integer.class, billId)).isZero();
            assertThat(jdbc.queryForObject("select status from settle_apply where id = ?", Integer.class, applyId))
                    .isEqualTo(5);
            Map<String, Object> log = jdbc.queryForMap("select action, detail, operator_name from settle_bill_log "
                    + "where bill_id = ? order by id desc limit 1", billId);
            assertThat(log).containsEntry("action", "作废结算单")
                    .containsEntry("detail", "账户变更作废" + i + "（1 张申请已释放，可重新发起）")
                    .containsEntry("operator_name", SMOKE_NAME);
            assertThat(messageCount("settle_bill_returned", code)).isPositive();
        }
    }

    @Test
    void voidedBillCanBeRegeneratedForSameApply() {
        insertApply(9301, "SA-2612-V11", 9101, "作废供应商", 9101, "2026-12", 5, 1, "镇江嘉创", 3, "1000");
        insertBill(9501, "SB-2612-V11", 9101, "作废供应商", "2026-12", "1000", "1000", "0", 2, null, null);
        insertBillApply(9501, 9301);
        assertThat(code(post("/api/settle/bill-void", Map.of("id", "SB-2612-V11", "note", "错单作废"))))
                .isEqualTo("OK");
        String out = post("/api/settle/bill-generate", Map.of("sup", "S-9101", "acct", "4402****9101"));
        assertThat(code(out)).isEqualTo("OK");
        List<Map<String, Object>> created = JsonPath.parse(out).read("$.data.created");
        assertThat(created).hasSize(1);
        Long newId = jdbc.queryForObject("select bill_id from settle_bill_apply where apply_id = 9301", Long.class);
        assertThat(newId).isNotEqualTo(9501L);
        assertThat(jdbc.queryForObject("select status from settle_bill where id = ?", Integer.class, newId))
                .isEqualTo(6);
    }

    @Test
    void paidBillRejectedWithNewCode() {
        insertApply(9301, "SA-2612-V21", 9101, "作废供应商", 9101, "2026-12", 5, 1, "镇江嘉创", 3, "1000");
        insertBill(9501, "SB-2612-V21", 9101, "作废供应商", "2026-12", "1000", "1000", "0", 2, null, null);
        insertBillApply(9501, 9301);
        insertPayment(9501, "2026-12-01", "100", "已付一笔", SMOKE_NAME);
        jdbc.update("update settle_bill set paid_amount = 100 where id = 9501");
        String out = post("/api/settle/bill-void", Map.of("id", "SB-2612-V21", "note", "想作废"));
        assertThat(code(out)).isEqualTo("STL-0047");
        assertThat(message(out)).isEqualTo("已登记过付款的结算单不能作废");
        assertThat(jdbc.queryForObject("select status from settle_bill where id = 9501", Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select count(*) from settle_bill_apply where bill_id = 9501",
                Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from settle_bill_log where bill_id = 9501",
                Integer.class)).isZero();
    }

    @Test
    void failedBillWithZeroNetPaidCanBeVoided() {
        insertApply(9301, "SA-2612-V13", 9101, "作废供应商", 9101, "2026-12", 5, 1, "镇江嘉创", 3, "1000");
        insertBill(9501, "SB-2612-V13", 9101, "作废供应商", "2026-12", "1000", "1000", "0", 4, null, null);
        insertBillApply(9501, 9301);
        jdbc.update("update settle_bill set paid_amount = 100 where id = 9501");
        assertThat(code(post("/api/settle/bill-void", Map.of("id", "SB-2612-V13", "note", "还有净已付"))))
                .isEqualTo("STL-0047");
        jdbc.update("update settle_bill set paid_amount = 0 where id = 9501");
        String out = post("/api/settle/bill-void", Map.of("id", "SB-2612-V13", "note", "红冲归零作废"));
        assertThat(code(out)).isEqualTo("OK");
        assertThat(data(out)).containsEntry("state", "已退回");
        assertThat(jdbc.queryForObject("select status from settle_bill where id = 9501", Integer.class)).isEqualTo(7);
        assertThat(jdbc.queryForObject("select count(*) from settle_bill_apply where bill_id = 9501",
                Integer.class)).isZero();
    }

    @Test
    void otherStatesRejectedAsBadState() {
        int[] states = {6, 8, 3, 7};
        for (int i = 0; i < states.length; i++) {
            long billId = 9511 + i;
            String code = "SB-2612-V3" + (i + 1);
            String payMonth = String.format("2026-%02d", 12 - i);
            insertBill(billId, code, 9101, "作废供应商", payMonth, "1000", "1000", "0", states[i], null, null);
            String out = post("/api/settle/bill-void", Map.of("id", code, "note", "不可作废"));
            assertThat(code(out)).as("state " + states[i]).isEqualTo("STL-0002");
            assertThat(message(out)).isEqualTo("当前状态不允许该操作");
            assertThat(jdbc.queryForObject("select status from settle_bill where id = ?", Integer.class, billId))
                    .isEqualTo(states[i]);
            assertThat(jdbc.queryForObject("select count(*) from settle_bill_log where bill_id = ?",
                    Integer.class, billId)).isZero();
        }
    }

    @Test
    void blankNoteRejectedAndUnchanged() {
        insertBill(9501, "SB-2612-V41", 9101, "作废供应商", "2026-12", "1000", "1000", "0", 2, null, null);
        assertThat(code(post("/api/settle/bill-void", Map.of("id", "SB-2612-V41", "note", "   "))))
                .isEqualTo("STL-0003");
        assertThat(code(post("/api/settle/bill-void", Map.of("id", "SB-2612-V41")))).isEqualTo("STL-0003");
        assertThat(jdbc.queryForObject("select status from settle_bill where id = 9501", Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select count(*) from settle_bill_log where bill_id = 9501",
                Integer.class)).isZero();
    }

    @Test
    void writeGateRequiresFinApprovePoint() {
        insertBill(9501, "SB-2612-V51", 9101, "作废供应商", "2026-12", "1000", "1000", "0", 2, null, null);
        insertBill(9502, "SB-2612-V52", 9101, "作废供应商", "2026-11", "2000", "2000", "0", 2, null, null);
        String noPoint = roleSession("void_nopoint", "finance", "[]");
        ResponseEntity<String> denied = rawPost(noPoint, "/api/settle/bill-void",
                Map.of("id", "SB-2612-V51", "note", "无权作废"));
        assertThat(denied.getStatusCode().value()).isEqualTo(403);
        assertThat(code(denied.getBody())).isEqualTo("AUTH-403");
        assertThat(message(denied.getBody())).isEqualTo("无权访问");
        assertThat(jdbc.queryForObject("select status from settle_bill where id = 9501", Integer.class)).isEqualTo(2);

        String withPoint = roleSession("void_fin", "finance", "[\"act:settle.finApprove\"]");
        String ok = postAs(withPoint, "/api/settle/bill-void", Map.of("id", "SB-2612-V52", "note", "有权作废"));
        assertThat(code(ok)).isEqualTo("OK");
        assertThat(jdbc.queryForObject("select status from settle_bill where id = 9502", Integer.class)).isEqualTo(7);
    }
}
