package com.jc.oa;

import com.jc.oa.common.base.OaTime;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 付款红冲集成测试 (/api/settle/bill-pay-reverse): 正例追加负数行/已付回减/状态回落/留痕;
 * 重复冲、冲冲正行、已付清、冲别单行、原因空、状态闸、写闸点; 净已付归零后可作废; 不变量含负数行。
 */
class SettleBillReverseTest extends SettleChainSupport {

    @BeforeEach
    void seedFixtures() {
        insertSup(9101, "红冲供应商", "张三", "4402****9101");
        insertProject(9101, "PRJ-RV", "红冲项目");
    }

    @Test
    @SuppressWarnings("unchecked")
    void reverseRestoresUnpaidLogsThenAllowsVoid() {
        insertBill(9501, "SB-2612-RV1", 9101, "红冲供应商", "2026-12", "400", "400", "0", 2, null, null);
        assertThat(code(register("SB-2612-RV1", "2026-08-15", 300, "首笔")))
                .as("登记首笔").isEqualTo("OK");
        long paymentId = paymentId("SB-2612-RV1", 0);
        String out = post("/api/settle/bill-pay-reverse",
                Map.of("id", "SB-2612-RV1", "paymentId", paymentId, "note", "记错金额"));
        assertThat(code(out)).isEqualTo("OK");
        Map<String, Object> row = data(out);
        assertThat(row).containsEntry("state", "待付款").containsEntry("paidAmount", "0.00")
                .containsEntry("unpaidAmount", "400.00");
        List<Map<String, Object>> pays = (List<Map<String, Object>>) row.get("payments");
        assertThat(pays).hasSize(2);
        assertThat(asLong(pays.get(0).get("id"))).isEqualTo(paymentId);
        assertThat(pays.get(0)).containsEntry("amount", "300.00").containsEntry("reversed", true)
                .containsEntry("date", "2026-08-15").containsEntry("note", "首笔");
        assertThat(pays.get(1)).containsEntry("amount", "-300.00").containsEntry("reversed", false)
                .containsEntry("note", "记错金额").containsEntry("who", SMOKE_NAME)
                .containsEntry("date", OaTime.DATE.format(OaTime.today()));
        assertThat(pays.get(1).get("id")).isNotEqualTo(pays.get(0).get("id"));
        List<Map<String, Object>> logs = (List<Map<String, Object>>) row.get("logs");
        assertThat(logs.get(logs.size() - 1)).containsEntry("act", "冲正付款登记")
                .containsEntry("detail", "冲正已付 300.00（原付款日 2026-08-15）；原因：记错金额");
        assertThat(jdbc.queryForObject("select sum(amount) from settle_bill_payment where bill_id = 9501",
                BigDecimal.class)).isEqualByComparingTo("0");
        assertThat(jdbc.queryForObject("select paid_amount from settle_bill where id = 9501", BigDecimal.class))
                .isEqualByComparingTo("0");
        assertThat(jdbc.queryForObject("select status from settle_bill where id = 9501", Integer.class)).isEqualTo(2);

        String voided = post("/api/settle/bill-void", Map.of("id", "SB-2612-RV1", "note", "净已付为零可作废"));
        assertThat(code(voided)).isEqualTo("OK");
        assertThat(data(voided)).containsEntry("state", "已退回");
    }

    @Test
    void partialReverseKeepsPayingUntilZeroAndFailedStateReversible() {
        insertBill(9501, "SB-2612-RV2", 9101, "红冲供应商", "2026-12", "500", "500", "0", 2, null, null);
        assertThat(code(register("SB-2612-RV2", "2026-08-01", 200, "甲"))).isEqualTo("OK");
        assertThat(code(register("SB-2612-RV2", "2026-08-02", 100, "乙"))).isEqualTo("OK");
        long first = paymentId("SB-2612-RV2", 0);
        long second = paymentId("SB-2612-RV2", 1);
        String out = post("/api/settle/bill-pay-reverse",
                Map.of("id", "SB-2612-RV2", "paymentId", String.valueOf(first), "note", "部分冲"));
        assertThat(code(out)).isEqualTo("OK");
        assertThat(data(out)).containsEntry("state", "支付中").containsEntry("paidAmount", "100.00");
        String out2 = post("/api/settle/bill-pay-reverse",
                Map.of("id", "SB-2612-RV2", "paymentId", second, "note", "全部冲零"));
        assertThat(code(out2)).isEqualTo("OK");
        assertThat(data(out2)).containsEntry("state", "待付款").containsEntry("paidAmount", "0.00");

        insertApply(9303, "SA-2612-RV3", 9101, "红冲供应商", 9101, "2026-11", 5, 1, "镇江嘉创", 3, "400");
        insertBill(9502, "SB-2612-RV3", 9101, "红冲供应商", "2026-11", "400", "400", "0", 2, null, null);
        insertBillApply(9502, 9303);
        assertThat(code(register("SB-2612-RV3", "2026-08-03", 200, "失败单"))).isEqualTo("OK");
        assertThat(code(post("/api/settle/bill-mark-result",
                Map.of("id", "SB-2612-RV3", "ok", false, "note", "退汇")))).isEqualTo("OK");
        long failedPay = paymentId("SB-2612-RV3", 0);
        String failed = post("/api/settle/bill-pay-reverse",
                Map.of("id", "SB-2612-RV3", "paymentId", failedPay, "note", "银行退汇"));
        assertThat(code(failed)).isEqualTo("OK");
        assertThat(data(failed)).containsEntry("state", "支付失败").containsEntry("paidAmount", "0.00");
        // 净已付归零后允许作废并释放所挂申请
        String voided = post("/api/settle/bill-void", Map.of("id", "SB-2612-RV3", "note", "全额红冲后作废"));
        assertThat(code(voided)).isEqualTo("OK");
        assertThat(data(voided)).containsEntry("state", "已退回");
        assertThat(jdbc.queryForObject("select count(*) from settle_bill_apply where bill_id = 9502",
                Integer.class)).isZero();
    }

    @Test
    void failedStatePartialReverseKeepsFailedState() {
        insertBill(9503, "SB-2612-RV9", 9101, "红冲供应商", "2026-10", "400", "400", "0", 2, null, null);
        assertThat(code(register("SB-2612-RV9", "2026-08-03", 300, "甲"))).isEqualTo("OK");
        assertThat(code(register("SB-2612-RV9", "2026-08-04", 50, "乙"))).isEqualTo("OK");
        assertThat(code(post("/api/settle/bill-mark-result",
                Map.of("id", "SB-2612-RV9", "ok", false, "note", "退汇")))).isEqualTo("OK");
        long first = paymentId("SB-2612-RV9", 0);
        String failed = post("/api/settle/bill-pay-reverse",
                Map.of("id", "SB-2612-RV9", "paymentId", first, "note", "银行退汇部分"));
        assertThat(code(failed)).isEqualTo("OK");
        assertThat(data(failed)).containsEntry("state", "支付失败").containsEntry("paidAmount", "50.00");
        // 仍净已付 > 0 → 作废被拒
        assertThat(code(post("/api/settle/bill-void", Map.of("id", "SB-2612-RV9", "note", "还有已付"))))
                .isEqualTo("STL-0047");
    }

    @Test
    @SuppressWarnings("unchecked")
    void invalidTargetsAndStatesRejected() {
        insertBill(9501, "SB-2612-RV4", 9101, "红冲供应商", "2026-12", "500", "500", "0", 2, null, null);
        insertBill(9502, "SB-2612-RV5", 9101, "红冲供应商", "2026-11", "500", "500", "0", 2, null, null);
        assertThat(code(register("SB-2612-RV4", "2026-08-01", 300, "原"))).isEqualTo("OK");
        assertThat(code(register("SB-2612-RV5", "2026-08-01", 100, "别单"))).isEqualTo("OK");
        long original = paymentId("SB-2612-RV4", 0);
        long otherBill = paymentId("SB-2612-RV5", 0);
        String ok = post("/api/settle/bill-pay-reverse",
                Map.of("id", "SB-2612-RV4", "paymentId", original, "note", "首次冲正"));
        assertThat(code(ok)).isEqualTo("OK");
        List<Map<String, Object>> pays = (List<Map<String, Object>>) data(ok).get("payments");
        long reversalId = asLong(pays.get(1).get("id"));
        // 重复冲同一笔 → STL-0002, 台账不再加行
        assertThat(code(post("/api/settle/bill-pay-reverse",
                Map.of("id", "SB-2612-RV4", "paymentId", original, "note", "重复")))).isEqualTo("STL-0002");
        // 冲冲正行 → STL-0002
        assertThat(code(post("/api/settle/bill-pay-reverse",
                Map.of("id", "SB-2612-RV4", "paymentId", reversalId, "note", "冲冲正")))).isEqualTo("STL-0002");
        // 冲别单的登记行 → STL-0002
        assertThat(code(post("/api/settle/bill-pay-reverse",
                Map.of("id", "SB-2612-RV4", "paymentId", otherBill, "note", "串单")))).isEqualTo("STL-0002");
        assertThat(jdbc.queryForObject("select count(*) from settle_bill_payment where bill_id = 9501",
                Integer.class)).isEqualTo(2);
        // 已付清 (status=3) → STL-0002
        insertBill(9503, "SB-2612-RV6", 9101, "红冲供应商", "2026-10", "100", "100", "0", 2, null, null);
        assertThat(code(register("SB-2612-RV6", "2026-08-01", 100, "付清"))).isEqualTo("OK");
        long paidId = paymentId("SB-2612-RV6", 0);
        assertThat(code(post("/api/settle/bill-pay-reverse",
                Map.of("id", "SB-2612-RV6", "paymentId", paidId, "note", "冲付清")))).isEqualTo("STL-0002");
        // 其余状态闸 → STL-0002
        for (int s : new int[] {0, 1, 5, 6, 7}) {
            long id = 9510 + s;
            String billCode = "SB-2612-S" + s;
            String payMonth = String.format("2025-%02d", s + 1);
            insertBill(id, billCode, 9101, "红冲供应商", payMonth, "100", "100", "0", s, null, null);
            assertThat(code(post("/api/settle/bill-pay-reverse",
                    Map.of("id", billCode, "paymentId", original, "note", "坏态"))))
                    .as("status " + s).isEqualTo("STL-0002");
        }
    }

    @Test
    void blankReasonAndWriteGateRejected() {
        insertBill(9501, "SB-2612-RV7", 9101, "红冲供应商", "2026-12", "500", "500", "0", 2, null, null);
        insertBill(9502, "SB-2612-RV8", 9101, "红冲供应商", "2026-11", "500", "500", "0", 2, null, null);
        assertThat(code(register("SB-2612-RV7", "2026-08-01", 100, "原因空测试"))).isEqualTo("OK");
        assertThat(code(register("SB-2612-RV8", "2026-08-01", 100, "权限测试"))).isEqualTo("OK");
        long p1 = paymentId("SB-2612-RV7", 0);
        long p2 = paymentId("SB-2612-RV8", 0);
        assertThat(code(post("/api/settle/bill-pay-reverse",
                Map.of("id", "SB-2612-RV7", "paymentId", p1, "note", "  ")))).isEqualTo("STL-0049");
        String noNote = post("/api/settle/bill-pay-reverse", Map.of("id", "SB-2612-RV7", "paymentId", p1));
        assertThat(code(noNote)).isEqualTo("STL-0049");
        assertThat(message(noNote)).isEqualTo("请写明冲正原因，便于对账追溯");
        assertThat(jdbc.queryForObject("select count(*) from settle_bill_payment where bill_id = 9501",
                Integer.class)).isEqualTo(1);

        String noPoint = roleSession("reverse_nopoint", "finance", "[]");
        ResponseEntity<String> denied = rawPost(noPoint, "/api/settle/bill-pay-reverse",
                Map.of("id", "SB-2612-RV8", "paymentId", p2, "note", "无权冲"));
        assertThat(denied.getStatusCode().value()).isEqualTo(403);
        String withPoint = roleSession("reverse_fin", "finance", "[\"act:settle.pay\"]");
        assertThat(code(postAs(withPoint, "/api/settle/bill-pay-reverse",
                Map.of("id", "SB-2612-RV8", "paymentId", p2, "note", "有权冲")))).isEqualTo("OK");
    }

    private String register(String billCode, String date, Number amount, String note) {
        return post("/api/settle/bill-pay-register",
                Map.of("id", billCode, "date", date, "amount", amount, "note", note));
    }

    @SuppressWarnings("unchecked")
    private long paymentId(String billCode, int index) {
        List<Map<String, Object>> pays = (List<Map<String, Object>>) billRow(billCode).get("payments");
        return asLong(pays.get(index).get("id"));
    }

    private static long asLong(Object value) {
        return value instanceof Number n ? n.longValue() : Long.parseLong(String.valueOf(value));
    }
}
