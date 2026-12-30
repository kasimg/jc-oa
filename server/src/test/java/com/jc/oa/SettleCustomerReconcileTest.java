package com.jc.oa;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 月度双侧对账与执行明细验收 (ticket 12): 客户归属月对齐供应商结算周期月;
 * 仅已结算申请计应付 (含系数与奖惩), 待确认/审批中单列, 草稿与已回退不计, 付款归属月不影响应付;
 * 同客户计价行多行汇总且执行成本只计一次; 多批不同价求和; 未匹配执行金额计入应付但不强摊明细;
 * 含税总额仅计项目月合计不推算行价; 未录入差额留空与明确零元区分; 存量同月多笔更正与月份列表/台账一致。
 */
@SuppressWarnings("unchecked")
@Tag("data-safety")
class SettleCustomerReconcileTest extends ReconcileLedgerTestSupport {

    private static final String CODE = "PRJ-REC-12";
    private static final String NAME = "月度双侧对账项目";
    private long cpId;
    private long detailId;

    @BeforeEach
    void cleanPricingBefore() {
        jdbc.update("delete from prj_customer_pricing where project_id between 9100 and 9199");
    }

    @AfterEach
    void cleanPricingAfter() {
        jdbc.update("delete from prj_customer_pricing where project_id between 9100 and 9199");
    }

    private long seedPricing(String type, String unit, String queue, String ar, int sortNo) {
        return jdbc.queryForObject("""
                insert into prj_customer_pricing (project_id, customer_stage_id, data_type, unit,
                    queue, remark, ar_price, sort_no)
                values (9102, 9201, ?, ?, ?, '', ?::numeric, ?)
                returning id
                """, Long.class, type, unit, queue, ar, sortNo);
    }

    private long seedDetail(long cpId, String type, String unit, String stage, String queue) {
        return jdbc.queryForObject("""
                insert into prj_pricing (project_id, customer_pricing_id, data_type, unit, stage,
                    queue, remark, sort_no)
                values (9102, ?, ?, ?, ?, ?, '', 0)
                returning id
                """, Long.class, cpId, type, unit, stage, queue);
    }

    private void seedBase(boolean twoSuppliers) {
        insertSup(9101, "对账供应商甲", "联系人甲", "4402****9101");
        if (twoSuppliers) {
            insertSecondSup(9102, "对账供应商乙", "联系人乙", "4402****9102");
        }
        fixtureProject(9102, CODE, NAME);
        cpId = seedPricing("内容审核", "条", "Q-01", "10", 0);
        detailId = seedDetail(cpId, "内容审核", "条", "标注", "Q-01");
    }

    private static Map<String, Object> line(long cpId, Object ar, Object qty, String remark) {
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("customerPricingId", String.valueOf(cpId));
        line.put("ar", ar);
        line.put("qty", qty);
        line.put("remark", remark);
        return line;
    }

    private long applyLine(long applyId, String type, String unit, String stage, String qty,
            String price, String amount, String bonus, int coef, String queue, Long cpId, Long detailId) {
        long lineId = insertApplyLineMeta(applyId, type, unit, stage, qty, price, amount, bonus,
                coef, queue, "");
        if (cpId != null || detailId != null) {
            jdbc.update("update settle_apply_line set customer_pricing_id = ?, combination_row_id = ? "
                    + "where id = ?", cpId, detailId, lineId);
        }
        return lineId;
    }

    /** 已结算两批不同价: 300×10 系数80 奖惩100=2500; 500×8 系数100=4000; 合计 6500 */
    private void seedSettledTwoBatches(String month) {
        insertApply(9311, "SA-2611-101", 9101, "对账供应商甲", 9102, month, 5, 1, "镇江嘉创", 3, "2500");
        applyLine(9311, "内容审核", "条", "标注", "300", "10", "3000", "100", 80, "Q-01", cpId, detailId);
        insertApply(9312, "SA-2611-102", 9102, "对账供应商乙", 9102, month, 5, 1, "镇江嘉创", 3, "4000");
        applyLine(9312, "内容审核", "条", "标注", "500", "8", "4000", "0", 100, "Q-01", cpId, detailId);
    }

    /** 待供应商确认 500 + 审批中 300 单列; 草稿/已回退不计 */
    private void seedPendingAndExcluded(String month) {
        insertApply(9313, "SA-2611-201", 9101, "对账供应商甲", 9102, month, 2, 1, "镇江嘉创", 3, "500");
        applyLine(9313, "内容审核", "条", "标注", "50", "10", "500", "0", 100, "Q-01", cpId, detailId);
        insertApply(9314, "SA-2611-202", 9101, "对账供应商甲", 9102, month, 4, 1, "镇江嘉创", 3, "300");
        applyLine(9314, "内容审核", "条", "标注", "30", "10", "300", "0", 100, "Q-01", cpId, detailId);
        insertApply(9315, "SA-2611-301", 9101, "对账供应商甲", 9102, month, 0, 1, "镇江嘉创", 3, "999");
        applyLine(9315, "内容审核", "条", "标注", "99", "10", "990", "0", 100, "Q-01", cpId, detailId);
        insertApply(9316, "SA-2611-401", 9101, "对账供应商甲", 9102, month, 6, 1, "镇江嘉创", 3, "888");
        applyLine(9316, "内容审核", "条", "标注", "88", "10", "880", "0", 100, "Q-01", cpId, detailId);
    }

    private void seedBillPaidNextMonth() {
        insertLedgerBill(9501, "SB-2612-101", 9101, "对账供应商甲", "2026-12", "6500.00", 3,
                "镇江嘉创", 1);
        insertBillApply(9501, 9311);
        insertBillApply(9501, 9312);
        insertLedgerBillPayment(9501, "2026-12-15", "6500.00", "付清", null);
    }

    private String saveSplitMonth(String biz, String month) {
        String saved = savePeriod(biz, CODE, month, month + "-01", month + "-30",
                List.of(line(cpId, 10, 300, "第一批"), line(cpId, 12, 500, "第二批")));
        assertThat(code(saved)).as(saved).isEqualTo("OK");
        return saved;
    }

    private Map<String, Object> ledgerFor(String month) {
        return ledgerRow(cookie, "?month=" + month, CODE, month);
    }

    @Test
    void multiBatchSplitLinesSumAndDedupExecutionCost() {
        seedBase(true);
        seedSettledTwoBatches("2026-11");
        seedPendingAndExcluded("2026-11");
        String biz = bizCookie();
        Map<String, Object> view = dataOf(saveSplitMonth(biz, "2026-11"));
        assertSplitView(view);
        Map<String, Object> months = rowsOf(getAs(biz, "/api/settleCustomerMonths?project=" + CODE));
        assertThat(months).containsEntry("customerTotal", "9000.00")
                .containsEntry("supplierPayable", "6500.00")
                .containsEntry("pendingTotal", "800.00").containsEntry("diff", "2500.00");
        assertMonthRow(monthRow(biz, CODE, "2026-11"), "9000.00", "6500.00", "800.00", "2500.00");
        assertLedger(ledgerFor("2026-11"), "9000.00", "6500.00", "800.00", "2500.00");
    }

    private void assertSplitView(Map<String, Object> view) {
        assertThat(view).containsEntry("total", "9000.00")
                .containsEntry("supplierTotal", "6500.00").containsEntry("pendingTotal", "800.00");
        List<Map<String, Object>> lines = linesOf(view);
        assertThat(lines).hasSize(1);
        assertThat(lines.get(0)).containsEntry("qty", "800").containsEntry("amount", "9000.00")
                .containsEntry("finalAmount", "9000.00").containsEntry("supplierTotal", "6500.00")
                .containsEntry("diff", "2500.00");
        List<Map<String, Object>> details = (List<Map<String, Object>>) lines.get(0).get("details");
        assertThat(details).hasSize(1);
        assertThat(details.get(0)).containsEntry("detailId", String.valueOf(detailId))
                .containsEntry("supplierTotal", "6500.00");
        List<Map<String, Object>> supplierLines = (List<Map<String, Object>>) view.get("supplierLines");
        assertThat(supplierLines).hasSize(2);
        assertThat(supplierLines.get(0).keySet()).contains("coef", "bonus", "qty", "price", "amount");
        assertThat(supplierLines.get(0)).containsEntry("applyCode", "SA-2611-101")
                .containsEntry("customerPricingId", String.valueOf(cpId))
                .containsEntry("detailId", String.valueOf(detailId))
                .containsEntry("qty", "300").containsEntry("price", "10").containsEntry("coef", 80)
                .containsEntry("bonus", "100.00").containsEntry("amount", "2500.00");
        assertThat(supplierLines.get(1)).containsEntry("applyCode", "SA-2611-102")
                .containsEntry("qty", "500").containsEntry("price", "8").containsEntry("coef", 100)
                .containsEntry("bonus", "0.00").containsEntry("amount", "4000.00");
    }

    private static void assertMonthRow(Map<String, Object> row, String total, String payable,
            String pending, String diff) {
        assertThat(row).containsEntry("total", total).containsEntry("supplierPayable", payable)
                .containsEntry("pendingTotal", pending).containsEntry("diff", diff);
    }

    private static void assertLedger(Map<String, Object> ledger, String receivable,
            String payable, String pending, String diff) {
        assertThat(ledger).containsEntry("projectReceivable", receivable)
                .containsEntry("supplierPayable", payable).containsEntry("pendingTotal", pending)
                .containsEntry("dualDiff", diff);
    }

    @Test
    void paymentMonthDoesNotChangePayableOrDiff() {
        seedBase(true);
        seedSettledTwoBatches("2026-11");
        seedPendingAndExcluded("2026-11");
        seedBillPaidNextMonth();
        String biz = bizCookie();
        saveSplitMonth(biz, "2026-11");
        assertMonthRow(monthRow(biz, CODE, "2026-12"), "0.00", "0.00", "0.00", null);
        Map<String, Object> paidLedger = ledgerFor("2026-12");
        assertThat(paidLedger).containsEntry("supplierPayable", "0.00")
                .containsEntry("supplierPaid", "6500.00").containsEntry("projectReceivable", null);
        assertThat(ledgerFor("2026-11")).containsEntry("supplierPaid", "0.00")
                .containsEntry("supplierPayable", "6500.00");
    }

    private void assertReconciled(String biz, String month, String total, String payable,
            String pending, String diff) {
        assertMonthRow(monthRow(biz, CODE, month), total, payable, pending, diff);
        assertLedger(ledgerFor(month), total, payable, pending, diff);
    }

    @Test
    void unmatchedExecutionStaysInMonthPayableWithoutAllocation() {
        seedBase(false);
        insertApply(9321, "SA-2612-101", 9101, "对账供应商甲", 9102, "2026-12", 5, 1,
                "镇江嘉创", 3, "500");
        applyLine(9321, "内容审核", "条", "标注", "20", "10", "200", "0", 100, "Q-01", cpId, detailId);
        applyLine(9321, "外呼", "条", "外呼", "50", "6", "300", "0", 100, "", null, null);
        String biz = bizCookie();
        String saved = savePeriod(biz, CODE, "2026-12", "2026-12-01", "2026-12-31",
                List.of(line(cpId, 10, 100, "")));
        assertThat(code(saved)).as(saved).isEqualTo("OK");
        Map<String, Object> view = dataOf(saved);
        assertThat(view).containsEntry("total", "1000.00")
                .containsEntry("supplierTotal", "500.00").containsEntry("pendingTotal", "0.00");
        assertThat(linesOf(view).get(0)).containsEntry("supplierTotal", "200.00")
                .containsEntry("diff", "800.00");
        assertThat((List<Map<String, Object>>) view.get("supplierLines")).hasSize(2);
        assertReconciled(biz, "2026-12", "1000.00", "500.00", "0.00", "500.00");
    }

    @Test
    void grossOnlyCountsMonthTotalAndUnenteredDiffBlank() {
        seedBase(false);
        insertApply(9322, "SA-2610-101", 9101, "对账供应商甲", 9102, "2026-10", 5, 1,
                "镇江嘉创", 3, "300");
        applyLine(9322, "内容审核", "条", "标注", "30", "10", "300", "0", 100, "Q-01", cpId, detailId);
        String biz = bizCookie();
        String grossSaved = postAs(biz, SAVE_URL, Map.of(
                "project", CODE, "month", "2026-10", "startOn", "2026-10-01", "endOn", "2026-10-31",
                "mode", "gross", "grossTotal", "1000.00",
                "lines", List.of(line(cpId, 10, 300, "应被忽略"))));
        assertThat(code(grossSaved)).as(grossSaved).isEqualTo("OK");
        Map<String, Object> grossView = dataOf(grossSaved);
        assertThat(grossView).containsEntry("total", "1000.00").containsEntry("supplierTotal", "300.00");
        assertThat(linesOf(grossView)).isEmpty();
        assertReconciled(biz, "2026-10", "1000.00", "300.00", "0.00", "700.00");
        Map<String, Object> emptyRow = monthRow(biz, CODE, "2026-08");
        assertThat(emptyRow).containsEntry("exists", false).containsEntry("entered", false)
                .containsEntry("total", "0.00").containsEntry("supplierPayable", "0.00")
                .containsEntry("pendingTotal", "0.00").containsEntry("diff", null);
        String zero = savePeriod(biz, CODE, "2026-09", "2026-09-01", "2026-09-30",
                List.of(line(cpId, 10, 0, "")));
        assertThat(code(zero)).as(zero).isEqualTo("OK");
        Map<String, Object> zeroRow = monthRow(biz, CODE, "2026-09");
        assertThat(zeroRow).containsEntry("exists", true).containsEntry("entered", true)
                .containsEntry("diff", "0.00");
        assertMonthRow(zeroRow, "0.00", "0.00", "0.00", "0.00");
    }

    private static void assertLegacyPeriods(List<Map<String, Object>> periods, long firstId,
            long secondId) {
        assertThat(periods).hasSize(2);
        assertThat(periods).extracting(p -> p.get("id"))
                .containsExactlyInAnyOrder(String.valueOf(firstId), String.valueOf(secondId));
        Map<String, Object> first = periods.stream()
                .filter(p -> firstId == idOf(p)).findFirst().orElseThrow();
        Map<String, Object> second = periods.stream()
                .filter(p -> secondId == idOf(p)).findFirst().orElseThrow();
        assertThat(first).containsEntry("amount", "120.00");
        assertThat(second).containsEntry("amount", "50.00");
    }

    @Test
    void legacySameMonthMultiCorrectionConsistentWithMonthListAndLedger() {
        fixtureProject(9102, CODE, NAME);
        long comboId = insertCustomerCombo(9102, "内容审核", "条", "标注", "1", "Q-01", "");
        String key = lineKey();
        long firstId = insertLegacyOneLine(9102, comboId, key, "2026-12", "2026-12-01",
                "2026-12-10", "100", "100.00", "2026-12-01 09:00");
        long secondId = insertLegacyOneLine(9102, comboId, key, "2026-12", "2026-12-11",
                "2026-12-20", "50", "50.00", "2026-12-11 09:00");
        insertApply(9331, "SA-2612-301", 9101, "对账供应商甲", 9102, "2026-12", 5, 1,
                "镇江嘉创", 3, "80");
        applyLine(9331, "内容审核", "条", "标注", "80", "1", "80", "0", 100, "Q-01", null, null);
        String biz = bizCookie();
        assertThat(monthRow(biz, CODE, "2026-12")).containsEntry("periodCount", 2);
        assertReconciled(biz, "2026-12", "150.00", "80.00", "0.00", "70.00");

        String noReason = savePeriod(biz, CODE, "2026-12", "2026-12-01", "2026-12-10",
                lineOf(120), firstId, null, null);
        assertThat(code(noReason)).isEqualTo("STL-0054");
        assertThat(monthRow(biz, CODE, "2026-12")).containsEntry("total", "150.00");
        String corrected = savePeriod(biz, CODE, "2026-12", "2026-12-01", "2026-12-10",
                lineOf(120), firstId, null, "补录第一批");
        assertThat(code(corrected)).as(corrected).isEqualTo("OK");
        Map<String, Object> view = dataOf(corrected);
        assertThat(view).containsEntry("total", "170.00").containsEntry("supplierTotal", "80.00");
        assertLegacyPeriods(periodsOf(view), firstId, secondId);
        assertThat(linesOf(view).get(0)).containsEntry("finalAmount", "170.00")
                .containsEntry("supplierTotal", "80.00").containsEntry("diff", "90.00");
        assertReconciled(biz, "2026-12", "170.00", "80.00", "0.00", "90.00");
    }
}