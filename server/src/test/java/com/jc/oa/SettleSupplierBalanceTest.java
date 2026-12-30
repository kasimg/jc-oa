package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 供应商实际未付余额三级组成、红冲/作废/重办与历史缺付款日待核实验收 (ticket 06):
 * T12 未成单 30 + 整单未付 50 + 部分付款剩余 60 = 140, 挂单前后总额不变组成变化, 不分摊到项目;
 * T13 付款登记→红冲→重复红冲拒→净额归零作废→重办仅计一次, 原付款与负数行关系可追溯, 已付清不可红冲;
 * T18 按打款主体独立查询与历史缺实际打款日旧单标待核实 (不拿计划付款月/操作日替代)。
 */
class SettleSupplierBalanceTest extends SettleChainSupport {

    @BeforeEach
    void seedSupplier() {
        insertSup(9101, "余额供应商", "张三", "4402****9101");
        insertProject(9101, "PRJ-BAL", "余额项目");
    }

    @Test
    void t12ActualUnpaidCompositionStableAcrossLinkingAndNotSplitToProjects() {
        insertApply(9301, "SA-2611-B30", 9101, "余额供应商", 9101, "2026-11", 5, 1, "镇江嘉创", 3, "30");
        insertLine(9301, "语音转写", "条", "1", "30", "30", "0");
        insertApply(9302, "SA-2611-B50", 9101, "余额供应商", 9101, "2026-11", 5, 1, "镇江嘉创", 3, "50");
        insertLine(9302, "语音转写", "条", "1", "50", "50", "0");
        insertApply(9303, "SA-2611-B100", 9101, "余额供应商", 9101, "2026-11", 5, 1, "镇江嘉创", 3, "100");
        insertLine(9303, "语音转写", "条", "1", "100", "100", "0");
        insertBill(9501, "SB-2611-U50", 9101, "余额供应商", "2026-10", "50", "50", "0", 2, null, null);
        setBillCreatedOn(9501, "2026-10-01");
        insertBillApply(9501, 9302);
        insertBill(9502, "SB-2611-U100", 9101, "余额供应商", "2026-11", "100", "100", "0", 8, null, null);
        setBillCreatedOn(9502, "2026-11-01");
        jdbc.update("update settle_bill set paid_amount = 40 where id = 9502");
        insertPayment(9502, "2026-12-05", "40", "首笔", SMOKE_NAME);
        insertBillApply(9502, 9303);

        Map<String, Object> before = balance("?month=2026-12");
        assertThat(before).containsEntry("settledTotal", "180.00")
                .containsEntry("paidInPeriod", "40.00").containsEntry("billUnpaidBalance", "110.00")
                .containsEntry("unbilledSettled", "30.00").containsEntry("formedUnpaid", "50.00")
                .containsEntry("partialRemaining", "60.00").containsEntry("actualUnpaidBalance", "140.00");
        // 未成单 30 挂单后: 实际未付仍 140, 未成单与已成单组成相应变化
        insertBill(9503, "SB-2611-U30", 9101, "余额供应商", "2026-12", "30", "30", "0", 6, null, null);
        setBillCreatedOn(9503, "2026-12-01");
        insertBillApply(9503, 9301);
        Map<String, Object> after = balance("?month=2026-12");
        assertThat(after).containsEntry("unbilledSettled", "0.00").containsEntry("formedUnpaid", "80.00")
                .containsEntry("partialRemaining", "60.00").containsEntry("actualUnpaidBalance", "140.00")
                .containsEntry("billUnpaidBalance", "140.00");
        // 140 只在供应商维度汇总, 项目行不带该余额、不按比例拆分
        String rowsBody = get("/api/settlePayableRows?month=2026-11");
        assertThat(code(rowsBody)).isEqualTo("OK");
        List<Map<String, Object>> rows = JsonPath.parse(rowsBody).read("$.data.rows");
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0)).containsEntry("proj", "PRJ-BAL").containsEntry("supplierPayable", "180.00")
                .containsEntry("projectUnsettled", "180.00");
        assertThat(rows.get(0)).doesNotContainKeys("actualUnpaidBalance", "unbilledSettled",
                "formedUnpaid", "partialRemaining");
    }

    @Test
    @SuppressWarnings("unchecked")
    void t13ReverseRelationDuplicateRejected() {
        seedApplyAndBill("SA-2611-R100", "SB-2611-R100", "100");
        assertThat(code(post("/api/settle/bill-pay-register",
                Map.of("id", "SB-2611-R100", "date", "2026-12-01", "amount", 40, "note", "登记"))))
                .isEqualTo("OK");
        long originalId = paymentId("SB-2611-R100", 0);
        String rev = post("/api/settle/bill-pay-reverse",
                Map.of("id", "SB-2611-R100", "paymentId", originalId, "note", "记错金额"));
        assertThat(code(rev)).isEqualTo("OK");
        // 重复红冲被拒; 原付款与负数红冲行均可追溯 (净额归零)
        assertThat(code(post("/api/settle/bill-pay-reverse",
                Map.of("id", "SB-2611-R100", "paymentId", originalId, "note", "重复"))))
                .isEqualTo("STL-0002");
        Map<String, Object> reversedBal = balance("?month=2026-12");
        assertThat(reversedBal).containsEntry("paidInPeriod", "0.00")
                .containsEntry("billUnpaidBalance", "100.00")
                .containsEntry("formedUnpaid", "100.00")
                .containsEntry("actualUnpaidBalance", "100.00");
        Map<String, Object> billAfter = billView(reversedBal, "SB-2611-R100");
        List<Map<String, Object>> pays = (List<Map<String, Object>>) billAfter.get("payments");
        assertThat(pays).hasSize(2);
        assertThat(pays.get(0)).containsEntry("amount", "40.00").containsEntry("reversed", true);
        assertThat(pays.get(1)).containsEntry("amount", "-40.00").containsEntry("reversed", false);
        assertThat(String.valueOf(pays.get(1).get("reversedPaymentId")))
                .isEqualTo(String.valueOf(pays.get(0).get("id")));
    }

    @Test
    @SuppressWarnings("unchecked")
    void t13VoidAndRegenerateCountsApplyOnce() {
        seedApplyAndBill("SA-2611-V100", "SB-2611-V100", "100");
        assertThat(code(post("/api/settle/bill-void",
                Map.of("id", "SB-2611-V100", "note", "误记作废")))).isEqualTo("OK");
        String sup = supplierSession("bal_sup_a", "余额供应商号", 9101);
        String gen = postAs(sup, "/api/settle/bill-generate",
                Map.of("sup", "S-9101", "acct", "4402****9101"));
        assertThat(code(gen)).isEqualTo("OK");
        String newBillId = JsonPath.parse(gen).read("$.data.created[0].id", String.class);
        Map<String, Object> afterRegen = balance("?month=2026-12");
        assertThat(afterRegen).containsEntry("settledTotal", "100.00")
                .containsEntry("unbilledSettled", "0.00")
                .containsEntry("formedUnpaid", "100.00").containsEntry("actualUnpaidBalance", "100.00");
        List<Map<String, Object>> bills = (List<Map<String, Object>>) afterRegen.get("bills");
        assertThat(bills).extracting(b -> b.get("id")).contains("SB-2611-V100", newBillId);
        Map<String, Object> oldBill = billView(afterRegen, "SB-2611-V100");
        Map<String, Object> newBill = billView(afterRegen, newBillId);
        assertThat(oldBill).containsEntry("active", false).containsEntry("unpaidBalance", "0.00");
        assertThat(newBill).containsEntry("active", true).containsEntry("unpaidBalance", "100.00");
    }

    @Test
    void t13FullPaidBillCannotReverse() {
        seedApplyAndBill("SA-2611-F100", "SB-2611-F100", "100");
        assertThat(code(post("/api/settle/bill-pay-register",
                Map.of("id", "SB-2611-F100", "date", "2026-12-20", "amount", 100, "note", "付清"))))
                .isEqualTo("OK");
        long paidId = paymentId("SB-2611-F100", 0);
        assertThat(code(post("/api/settle/bill-pay-reverse",
                Map.of("id", "SB-2611-F100", "paymentId", paidId, "note", "想冲付清单"))))
                .isEqualTo("STL-0002");
    }

    @Test
    void t18PayerDimensionIndependent() {
        seedLegacyBill();
        insertProject(9102, "PRJ-BJ", "北京主体项目");
        insertApply(9302, "SA-2611-H40", 9101, "余额供应商", 9102, "2026-12", 5, 1, "北京嘉创", 3, "40");
        insertLine(9302, "语音转写", "条", "1", "40", "40", "0");
        jdbc.update("update settle_apply set payer_id = 2 where id = 9302");
        insertBill(9502, "SB-2611-H40", 9101, "余额供应商", "2026-12", "40", "40", "0", 2, null, null);
        setBillCreatedOn(9502, "2026-12-01");
        jdbc.update("update settle_bill set payer_id = 2, payer_name = '北京嘉创' where id = 9502");
        insertBillApply(9502, 9302);

        assertThat(balances("?month=2026-12")).hasSize(2);
        List<Map<String, Object>> bj = balances("?month=2026-12&payer=" + "北京嘉创");
        assertThat(bj).singleElement().satisfies(r -> assertThat(r)
                .containsEntry("payer", "北京嘉创").containsEntry("actualUnpaidBalance", "40.00"));
        List<Map<String, Object>> zj = balances("?month=2026-12&payer=" + "镇江嘉创");
        assertThat(zj).singleElement().satisfies(r -> assertThat(r)
                .containsEntry("payer", "镇江嘉创").containsEntry("actualUnpaidBalance", "0.00"));
    }

    @Test
    void t18LegacyMissingPayDateUnverifiedNoAttribution() {
        seedLegacyBill();
        List<Map<String, Object>> zj = balances("?month=2026-11&payer=" + "镇江嘉创");
        Map<String, Object> legacy = billView(zj.get(0), "SB-2610-H100");
        assertThat(legacy).containsEntry("paidDate", "").containsEntry("paidMonth", "")
                .containsEntry("paidDateStatus", "待核实").containsEntry("unpaidBalance", "0.00")
                .containsEntry("paidAsOf", "100.00");
        assertThat(zj.get(0)).containsEntry("paidInPeriod", "0.00");
        assertThat(JsonPath.parse(get("/api/settlePayableRows?month=2026-10"))
                .read("$.data.rows", List.class)).isEmpty();
        assertThat(JsonPath.parse(get("/api/settlePayableRows?month=2026-11"))
                .read("$.data.rows", List.class)).isEmpty();
        String sep = get("/api/settlePayableRows?month=2026-09");
        List<Map<String, Object>> sepRows = JsonPath.parse(sep).read("$.data.rows");
        assertThat(sepRows).hasSize(1);
        assertThat(sepRows.get(0)).containsEntry("supplierPaid", "0.00")
                .containsEntry("projectUnsettled", "100.00");
        List<Map<String, Object>> unsettled = JsonPath.parse(sep).read("$.data.rows[0].unsettledDetails");
        assertThat(unsettled).singleElement().satisfies(u -> assertThat(u)
                .containsEntry("apply", "SA-2611-H100").containsEntry("paidDateStatus", "待核实"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void periodEndCutoffExcludesFutureAppliesBillsPayments() {
        seedCutoffApplies();
        insertBill(9502, "SB-2611-CUT1", 9101, "余额供应商", "2026-11", "100", "100", "0", 8, null, null);
        setBillCreatedOn(9502, "2026-11-01");
        jdbc.update("update settle_bill set paid_amount = 40 where id = 9502");
        insertPayment(9502, "2026-12-05", "40", "跨月付款", SMOKE_NAME);
        insertBillApply(9502, 9312);
        insertBill(9503, "SB-2612-CUT2", 9101, "余额供应商", "2026-12", "50", "50", "0", 2, null, null);
        setBillCreatedOn(9503, "2026-12-01");
        insertBillApply(9503, 9314);

        Map<String, Object> nov = balance("?month=2026-11");
        assertThat(nov).containsEntry("settledTotal", "180.00").containsEntry("paidInPeriod", "0.00")
                .containsEntry("billUnpaidBalance", "100.00").containsEntry("unbilledSettled", "80.00")
                .containsEntry("formedUnpaid", "100.00").containsEntry("partialRemaining", "0.00")
                .containsEntry("actualUnpaidBalance", "180.00");
        List<Map<String, Object>> novBills = (List<Map<String, Object>>) nov.get("bills");
        assertThat(novBills).extracting(b -> b.get("id")).containsExactly("SB-2611-CUT1");

        Map<String, Object> dec = balance("?month=2026-12");
        assertThat(dec).containsEntry("settledTotal", "250.00").containsEntry("paidInPeriod", "40.00")
                .containsEntry("billUnpaidBalance", "110.00").containsEntry("unbilledSettled", "100.00")
                .containsEntry("formedUnpaid", "50.00").containsEntry("partialRemaining", "60.00")
                .containsEntry("actualUnpaidBalance", "210.00");
    }

    private void seedCutoffApplies() {
        insertApply(9312, "SA-2611-CUT1", 9101, "余额供应商", 9101, "2026-11", 5, 1, "镇江嘉创", 3, "100");
        insertLine(9312, "语音转写", "条", "1", "100", "100", "0");
        insertApply(9313, "SA-2611-CUT2", 9101, "余额供应商", 9101, "2026-11", 5, 1, "镇江嘉创", 3, "30");
        insertLine(9313, "语音转写", "条", "1", "30", "30", "0");
        insertApply(9314, "SA-2611-CUT3", 9101, "余额供应商", 9101, "2026-11", 5, 1, "镇江嘉创", 3, "50");
        insertLine(9314, "语音转写", "条", "1", "50", "50", "0");
        insertApply(9315, "SA-2611-CUT4", 9101, "余额供应商", 9101, "2026-12", 5, 1, "镇江嘉创", 3, "70");
        insertLine(9315, "语音转写", "条", "1", "70", "70", "0");
    }

    // ---------- 夹具 ----------

    private void seedApplyAndBill(String applyCode, String billCode, String amount) {
        insertApply(9301, applyCode, 9101, "余额供应商", 9101, "2026-11", 5, 1, "镇江嘉创", 3, amount);
        insertLine(9301, "语音转写", "条", "1", amount, amount, "0");
        insertBill(9501, billCode, 9101, "余额供应商", "2026-11", amount, amount, "0", 2, null, null);
        setBillCreatedOn(9501, "2026-11-01");
        insertBillApply(9501, 9301);
    }

    private void seedLegacyBill() {
        insertApply(9301, "SA-2611-H100", 9101, "余额供应商", 9101, "2026-09", 5, 1, "镇江嘉创", 3, "100");
        insertLine(9301, "语音转写", "条", "1", "100", "100", "0");
        insertBill(9501, "SB-2610-H100", 9101, "余额供应商", "2026-10", "100", "100", "0", 3,
                "2026-10-20", "E2-4");
        setBillCreatedOn(9501, "2026-10-20");
        jdbc.update("update settle_bill set paid_at = timestamptz '2026-10-21 10:00:00' where id = 9501");
        insertBillApply(9501, 9301);
    }


    private List<Map<String, Object>> balances(String query) {
        String body = get("/api/settleSupplierBalances" + query);
        assertThat(code(body)).as(body).isEqualTo("OK");
        return JsonPath.parse(body).read("$.data.rows");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> billView(Map<String, Object> balance, String billId) {
        List<Map<String, Object>> bills = (List<Map<String, Object>>) balance.get("bills");
        return bills.stream().filter(b -> billId.equals(b.get("id"))).findFirst()
                .orElseThrow(() -> new AssertionError("缺结算单 " + billId));
    }

    @SuppressWarnings("unchecked")
    private long paymentId(String billCode, int index) {
        List<Map<String, Object>> pays = (List<Map<String, Object>>) billRow(billCode).get("payments");
        Object value = pays.get(index).get("id");
        return value instanceof Number n ? n.longValue() : Long.parseLong(String.valueOf(value));
    }
}
