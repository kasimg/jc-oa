package com.jc.oa;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import com.jayway.jsonpath.JsonPath;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * V319 分次付款登记集成测试 (/bill-pay-register + 批量/失败腿连带):
 * 部分登记 → 支付中 (status=8) + paid_amount 累加 + 台账行 + 留痕「登记付款」, 不落成本;
 * 付清 → 支付成功 + costAt=该笔付款日 + costNode=E2-4 + 挂申请补「付款」节点;
 * 超额 STL-0040 (文案带待付额) / 非正数与缺日期 STL-0005 / 状态闸 STL-0002 / 缺单 STL-0001;
 * 失败/重付保留已付; 批量 mark-paid 对支付中单 = 整额付清剩余。
 * 口径 (2026-12-11 拍板): 待付 = amount - paid_amount; 月中缺口滚动为读侧派生 (payProgress), 库列不动。
 */
public class SettleBillPayRegisterTest extends SettleTestSupport {

    /** 待付款桩单 400 (月中 200/月末 200) + 挂一张已结算申请 */
    private void seedBill() {
        insertSup(9101, "分次付供应商", "张三", "4402****9101");
        insertProject(9101, "PRJ-Q1", "分次付项目");
        insertApply(9301, "SA-2607-901", 9101, "分次付供应商", 9101, "2026-07", 5, 1, "镇江嘉创", 3, "400");
        insertBill(9501, "SB-2607-S9101", 9101, "分次付供应商", "2026-07", "400", "200", "200", 2, null, null);
        insertBillApply(9501, 9301);
    }

    private String register(String date, Object amount, String note) {
        return post("/api/settle/bill-pay-register",
                Map.of("id", "SB-2607-S9101", "date", date, "amount", amount, "note", note));
    }

    @Test
    @SuppressWarnings("unchecked")
    void partialRegisterMovesToPayingWithLedgerAndNoCost() {
        seedBill();
        String out = register("2026-08-15", 150, "月中批部分付款");
        assertThat(code(out)).isEqualTo("OK");
        Map<String, Object> row = data(out);
        assertThat(row).containsEntry("state", "支付中")
                .containsEntry("paidAmount", "150.00").containsEntry("unpaidAmount", "250.00")
                .containsEntry("costAt", ""); // 部分登记不落成本
        List<Map<String, Object>> payments = (List<Map<String, Object>>) row.get("payments");
        assertThat(payments).hasSize(1);
        assertThat(payments.get(0)).containsEntry("date", "2026-08-15").containsEntry("amount", "150.00")
                .containsEntry("note", "月中批部分付款").containsEntry("who", SMOKE_NAME);
        List<Map<String, Object>> logs = (List<Map<String, Object>>) row.get("logs");
        assertThat(logs.get(logs.size() - 1)).containsEntry("act", "登记付款")
                .containsEntry("detail", "已付 150.00（2026-08-15），累计已付 150.00 / 待付 250.00");
        // 库侧: paid_amount 与台账 Σ 一致 (不变量), 状态 8
        assertThat(jdbc.queryForObject("select status from settle_bill where id = 9501", Integer.class)).isEqualTo(8);
        assertThat(jdbc.queryForObject(
                "select paid_amount from settle_bill where id = 9501", BigDecimal.class))
                .isEqualByComparingTo("150");
        assertThat(jdbc.queryForObject(
                "select sum(amount) from settle_bill_payment where bill_id = 9501", BigDecimal.class))
                .isEqualByComparingTo("150");
        // 月中/月末应付列不动 (滚动是读侧派生)
        assertThat(jdbc.queryForObject(
                "select amount_mid from settle_bill where id = 9501", BigDecimal.class))
                .isEqualByComparingTo("200");
    }

    @Test
    @SuppressWarnings("unchecked")
    void settleOffCompletesWithCostOnPayDateAndPayStepOnce() {
        seedBill();
        assertThat(code(register("2026-08-15", 150, ""))).isEqualTo("OK");
        String out = register("2026-08-31", 250, "月末批付清");
        assertThat(code(out)).isEqualTo("OK");
        Map<String, Object> row = data(out);
        assertThat(row).containsEntry("state", "支付成功")
                .containsEntry("paidAmount", "400.00").containsEntry("unpaidAmount", "0.00")
                .containsEntry("costAt", "2026-08-31").containsEntry("costNode", "E2-4");
        assertThat((List<Map<String, Object>>) row.get("payments")).hasSize(2);
        List<Map<String, Object>> logs = (List<Map<String, Object>>) row.get("logs");
        assertThat(logs.get(logs.size() - 1)).containsEntry("act", "付款结果")
                .containsEntry("detail", "支付成功；成本计入「生产成本-项目成本 / 外协采购」；备注：月末批付清");
        // 挂申请补「付款」节点只在付清时一次
        List<Map<String, Object>> steps = (List<Map<String, Object>>) applyRow("SA-2607-901").get("steps");
        assertThat(steps.stream().filter(s -> "付款".equals(s.get("node")))).hasSize(1);
        // 付清再登 → 状态闸 STL-0002
        assertThat(code(register("2026-09-01", 1, ""))).isEqualTo("STL-0002");
    }

    @Test
    void exceedsUnpaidRejectedWithAmountInMessage() {
        seedBill();
        assertThat(code(register("2026-08-15", 150, ""))).isEqualTo("OK");
        String out = register("2026-08-31", 300, "");
        assertThat(code(out)).isEqualTo("STL-0040");
        assertThat(message(out)).isEqualTo("本笔付款金额超出待付金额 —— 当前待付 250.00 元，请核对后再登记");
        assertThat(jdbc.queryForObject("select count(*) from settle_bill_payment where bill_id = 9501",
                Integer.class)).isEqualTo(1); // 拒单不落台账
    }

    @Test
    void invalidFormAndStateGateRejected() {
        seedBill();
        assertThat(code(register("2026-08-15", 0, ""))).isEqualTo("STL-0005");
        assertThat(code(register("2026-08-15", -5, ""))).isEqualTo("STL-0005");
        assertThat(code(register("", 100, ""))).isEqualTo("STL-0005");
        assertThat(code(register("2026/08/15", 100, ""))).isEqualTo("STL-0005");
        assertThat(code(post("/api/settle/bill-pay-register",
                Map.of("id", "SB-404-404", "date", "2026-08-15", "amount", 100)))).isEqualTo("STL-0001");
        // 链上态 (待财务审批 6) 不可登记
        jdbc.update("update settle_bill set status = 6 where id = 9501");
        assertThat(code(register("2026-08-15", 100, ""))).isEqualTo("STL-0002");
    }

    @Test
    void rejectsSubCentAmountAndNormalizesToCents() {
        seedBill();
        assertThat(code(register("2026-08-15", new BigDecimal("100.123"), "亚分"))).isEqualTo("STL-0005");
        assertThat(code(register("2026-08-15", new BigDecimal("0.001"), "亚分"))).isEqualTo("STL-0005");
        assertThat(jdbc.queryForObject("select count(*) from settle_bill_payment where bill_id = 9501",
                Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select status from settle_bill where id = 9501", Integer.class))
                .isEqualTo(2);

        String ok = register("2026-08-15", new BigDecimal("100.1"), "归分");
        assertThat(code(ok)).isEqualTo("OK");
        assertThat(data(ok)).containsEntry("paidAmount", "100.10");
        assertThat(jdbc.queryForObject("select paid_amount from settle_bill where id = 9501",
                BigDecimal.class)).isEqualByComparingTo("100.10");
        assertThat(jdbc.queryForObject("select sum(amount) from settle_bill_payment where bill_id = 9501",
                BigDecimal.class)).isEqualByComparingTo("100.10");
    }

    @Test
    void blocksMarkPaidAndMarkResultWhenUnpaidNotPositive() {
        seedBill();
        jdbc.update("update settle_bill set status = 8, paid_amount = 400 where id = 9501");
        assertThat(code(post("/api/settle/mark-paid", Map.of("ids", List.of("SB-2607-S9101")))))
                .isEqualTo("STL-0002");
        assertThat(code(post("/api/settle/bill-mark-result",
                Map.of("id", "SB-2607-S9101", "ok", true)))).isEqualTo("STL-0002");
        assertThat(code(register("2026-08-15", 1, "待付为零"))).isEqualTo("STL-0040");
        assertThat(jdbc.queryForObject("select count(*) from settle_bill_payment where bill_id = 9501",
                Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select status from settle_bill where id = 9501", Integer.class))
                .isEqualTo(8);
    }

    @Test
    void failAndRepayKeepPaidThenSettleRemainder() {
        seedBill();
        assertThat(code(register("2026-08-15", 150, ""))).isEqualTo("OK");
        // 支付中可标失败, 已付保留
        String fail = post("/api/settle/bill-mark-result",
                Map.of("id", "SB-2607-S9101", "ok", false, "note", "账户冻结"));
        assertThat(code(fail)).isEqualTo("OK");
        assertThat(data(fail)).containsEntry("state", "支付失败").containsEntry("paidAmount", "150.00");
        // 净已付 > 0 重付回支付中, 已付保留; 续登剩余付清
        String repay = post("/api/settle/bill-repay", Map.of("id", "SB-2607-S9101", "note", "解冻后重发"));
        assertThat(code(repay)).isEqualTo("OK");
        assertThat(data(repay)).containsEntry("state", "支付中").containsEntry("paidAmount", "150.00");
        assertThat(code(register("2026-08-31", 250, ""))).isEqualTo("OK");
        assertThat(billRow("SB-2607-S9101")).containsEntry("state", "支付成功").containsEntry("paidAmount", "400.00");
    }

    @Test
    void batchMarkPaidFromPayingSettlesRemainder() {
        seedBill();
        assertThat(code(register("2026-08-15", 150, ""))).isEqualTo("OK");
        String out = post("/api/settle/mark-paid", Map.of("ids", List.of("SB-2607-S9101")));
        assertThat(code(out)).isEqualTo("OK");
        assertThat(data(out)).containsEntry("updated", 1);
        Map<String, Object> row = billRow("SB-2607-S9101");
        assertThat(row).containsEntry("state", "支付成功").containsEntry("paidAmount", "400.00");
        assertThat((List<Map<String, Object>>) row.get("payments")).hasSize(2);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> data(String body) {
        return JsonPath.parse(body).read("$.data");
    }
}