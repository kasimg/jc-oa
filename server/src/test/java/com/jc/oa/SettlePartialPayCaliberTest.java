package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.sql.Date;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 分次付款口径 (settle-caliber-align 02 / ticket 06): 支付中按净已付/未付拆分 (含小数/红冲),
 * 部分付款不落成本快照; 支付失败重付按净已付回支付中或待付款 (旧月报已下线, 改读结算单行)。
 */
class SettlePartialPayCaliberTest extends SettleChainSupport {

    @BeforeEach
    void seedCaliber() {
        insertSup(9101, "口径付款供应商", "联系人甲", "4402****9101");
        insertProject(9101, "PRJ-PAYC", "口径付款项目");
        insertApply(9301, "SA-2610-9101", 9101, "口径付款供应商", 9101, "2026-10", 5, 1,
                "镇江嘉创", 3, "400.50");
        insertLine(9301, "内容审核", "条", "10", "40.05", "400.50", "0");
    }

    private void seedBill(long id, String code) {
        insertBill(id, code, 9101, "口径付款供应商", "2026-10", "400.50", "400.50", "0", 2, null, null);
        insertBillApply(id, 9301);
    }

    @Test
    void partialPaymentAndPartialReversalDriveBillPaidAndUnpaidSplitWithoutCost() {
        seedBill(9501, "SB-2610-C1");
        assertThat(code(register("SB-2610-C1", "2026-10-15", 150.25, "首笔"))).isEqualTo("OK");
        Map<String, Object> paying = billRow("SB-2610-C1");
        assertThat(paying).containsEntry("state", "支付中").containsEntry("paidAmount", "150.25")
                .containsEntry("costAt", "");
        assertThat(jdbc.queryForObject("select cost_at from settle_bill where id = 9501", Date.class))
                .isNull();
        assertThat(billRow("SB-2610-C1")).containsEntry("amount", "400.50")
                .containsEntry("paidAmount", "150.25").containsEntry("unpaidAmount", "250.25");

        assertThat(code(register("SB-2610-C1", "2026-10-20", 50.25, "二笔"))).isEqualTo("OK");
        long first = paymentId("SB-2610-C1", 0);
        String reversed = post("/api/settle/bill-pay-reverse",
                Map.of("id", "SB-2610-C1", "paymentId", first, "note", "部分红冲"));
        assertThat(code(reversed)).isEqualTo("OK");
        assertThat(data(reversed)).containsEntry("state", "支付中").containsEntry("paidAmount", "50.25")
                .containsEntry("costAt", "");
        assertThat(jdbc.queryForObject("select cost_at from settle_bill where id = 9501", Date.class))
                .isNull();
        assertThat(billRow("SB-2610-C1")).containsEntry("amount", "400.50")
                .containsEntry("paidAmount", "50.25").containsEntry("unpaidAmount", "350.25");

        String done = register("SB-2610-C1", "2026-10-31", 350.25, "尾款");
        assertThat(code(done)).isEqualTo("OK");
        assertThat(data(done)).containsEntry("state", "支付成功").containsEntry("paidAmount", "400.50")
                .containsEntry("costAt", "2026-10-31");
        assertThat(billRow("SB-2610-C1")).containsEntry("amount", "400.50")
                .containsEntry("paidAmount", "400.50").containsEntry("unpaidAmount", "0.00");
    }

    @Test
    void repayWithZeroNetPaidReturnsUnpaid() {
        seedBill(9502, "SB-2610-C2");
        assertThat(code(post("/api/settle/bill-mark-result",
                Map.of("id", "SB-2610-C2", "ok", false, "note", "账户冻结")))).isEqualTo("OK");
        String repay = post("/api/settle/bill-repay",
                Map.of("id", "SB-2610-C2", "note", "解冻后重发"));
        assertThat(code(repay)).isEqualTo("OK");
        assertThat(data(repay)).containsEntry("state", "待付款").containsEntry("paidAmount", "0.00")
                .containsEntry("costAt", "");
    }

    @Test
    void repayWithPartialNetPaidReturnsPaying() {
        seedBill(9503, "SB-2610-C3");
        assertThat(code(register("SB-2610-C3", "2026-10-15", 150.25, "首笔"))).isEqualTo("OK");
        String fail = post("/api/settle/bill-mark-result",
                Map.of("id", "SB-2610-C3", "ok", false, "note", "余额不足"));
        assertThat(code(fail)).isEqualTo("OK");
        assertThat(data(fail)).containsEntry("state", "支付失败").containsEntry("paidAmount", "150.25")
                .containsEntry("costAt", "");
        String repay = post("/api/settle/bill-repay",
                Map.of("id", "SB-2610-C3", "note", "补足余额重付"));
        assertThat(code(repay)).isEqualTo("OK");
        assertThat(data(repay)).containsEntry("state", "支付中").containsEntry("paidAmount", "150.25")
                .containsEntry("costAt", "");
        String trail = jdbc.queryForObject("select payload::text from biz_trail_record "
                + "where doc_type = 'settle_bill' and doc_code = 'SB-2610-C3' and action = 'UPDATE' "
                + "order by id desc limit 1", String.class);
        assertThat(JsonPath.parse(trail).read("$.toStatus", String.class)).isEqualTo("支付中");
        assertThat(billRow("SB-2610-C3")).containsEntry("paidAmount", "150.25")
                .containsEntry("unpaidAmount", "250.25");
    }

    private long paymentId(String billCode, int index) {
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> pays = (List<Map<String, Object>>) billRow(billCode).get("payments");
        Object value = pays.get(index).get("id");
        return value instanceof Number n ? n.longValue() : Long.parseLong(String.valueOf(value));
    }

    private String register(String billCode, String date, Number amount, String note) {
        return post("/api/settle/bill-pay-register",
                Map.of("id", billCode, "date", date, "amount", amount, "note", note));
    }
}
