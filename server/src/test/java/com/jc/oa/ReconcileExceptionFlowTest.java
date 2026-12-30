package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 跨月对账异常与待办中心口径验收 (reconcile ticket 10 / T17):
 * 先开票待关联结算、客户已结算未开票、逐票差异、已开票未回款(账期内=待办/次日逾期异常)、
 * 供应商已结算未成单、结算单未付清与累计超支; 切换查询月历史未处理事项与处理记录不丢失。
 */
@SuppressWarnings("unchecked")
class ReconcileExceptionFlowTest extends ReconcileExceptionTestSupport {

    private static final String CODE_A = "PRJ-EX-A";
    private static final String CODE_B = "PRJ-EX-B";
    private static final String CODE_C = "PRJ-EX-C";

    @BeforeEach
    void seedSuppliers() {
        insertSup(9101, "异常供应商甲", "张三", "4402****9101");
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
    }

    @Test
    void crossMonthTodosAndExceptionCategoriesRetainedAcrossMonths() {
        ledgerProject(9111, CODE_A, "异常项目甲", BIZ_NICK);
        Long p1 = savePeriodQty(cookie, CODE_A, "2026-10", "2026-10-01", "2026-10-07", 100);
        long combo = jdbc.queryForObject("select id from prj_pricing where project_id = 9111 "
                + "and supplier_id is null and deleted = false limit 1", Long.class);
        Long p2 = insertLegacyOneLine(9111, combo, pricingKey("9201", "内容审核", "条", "Q-01", ""),
                "2026-10", "2026-10-08", "2026-10-14", "50", "50", "2026-10-02 09:00");
        launchInv(cookie, CODE_A, "EX-DIFF", "2026-10-20", "99.99", "2026-12-20",
                List.of(String.valueOf(p1)));
        launchInv(cookie, CODE_A, "EX-PENDING", "2026-11-05", "30.00", "2026-12-20", null);

        List<Map<String, Object>> oct = exceptionRows(cookie, "month=2026-10&asOf=2026-11-10");
        Map<String, Object> diff = exceptionRow(cookie, "month=2026-10&asOf=2026-11-10",
                "INVOICE_DIFF", "EX-DIFF");
        assertThat(diff).containsEntry("kind", "EXCEPTION").containsEntry("kindText", "异常")
                .containsEntry("checkStatus", "待确认").containsEntry("progressStatus", "待处理")
                .containsEntry("diffAmount", "0.01").containsEntry("diffSide", "结算较高")
                .containsEntry("invoiceAmount", "99.99").containsEntry("linkedAmount", "100.00")
                .containsEntry("proj", CODE_A);
        Map<String, Object> pending = exceptionRow(cookie, "month=2026-10&asOf=2026-11-10",
                "INVOICE_PENDING_LINK", "EX-PENDING");
        assertThat(pending).containsEntry("kind", "TODO").containsEntry("kindText", "待办")
                .containsEntry("checkStatus", "待关联结算").containsEntry("progressStatus", "待办")
                .containsEntry("invoiceAmount", "30.00");
        Map<String, Object> uninvoiced = exceptionRow(cookie, "month=2026-10&asOf=2026-11-10",
                "SETTLE_UNINVOICED", "CS-" + p2);
        assertThat(uninvoiced).containsEntry("kind", "TODO").containsEntry("settleAmount", "50.00")
                .containsEntry("period", "2026-10");
        Map<String, Object> unpaid = exceptionRow(cookie, "month=2026-10&asOf=2026-11-10",
                "INVOICE_UNPAID", "EX-PENDING");
        assertThat(unpaid).containsEntry("kind", "TODO").containsEntry("receivableAmount", "30.00")
                .containsEntry("dueDate", "2026-12-20");

        // 切换查询月 (往前往后) 历史未处理事项与处理记录仍可找回, 不因月份筛掉
        List<Map<String, Object>> dec = exceptionRows(cookie, "month=2026-12&asOf=2026-11-10");
        assertThat(dec).extracting(r -> r.get("key"))
                .containsExactlyInAnyOrderElementsOf(oct.stream().map(r -> r.get("key")).toList());
        assertThat(exceptionRow(cookie, "month=2027-01&asOf=2026-11-10", "INVOICE_DIFF", "EX-DIFF"))
                .containsEntry("progressStatus", "待处理");
    }

    @Test
    void invoiceDueDateBoundaryTodoVsOverdueAndAgreedTermDefault() {
        ledgerProject(9112, CODE_C, "异常项目丙", BIZ_NICK);
        Map<String, Object> launched = launchInv(cookie, CODE_C, "EX-DUE", "2026-11-01",
                "50.00", "2026-11-10", null);
        String arCode = String.valueOf(((Map<String, Object>) launched.get("ar")).get("id"));

        Map<String, Object> dueDay = exceptionRow(cookie, "asOf=2026-11-10&project=" + CODE_C,
                "INVOICE_UNPAID", "EX-DUE");
        assertThat(dueDay).containsEntry("kind", "TODO").containsEntry("dueDate", "2026-11-10")
                .containsEntry("overdueDays", 0);
        Map<String, Object> nextDay = exceptionRow(cookie, "asOf=2026-11-11&project=" + CODE_C,
                "INVOICE_OVERDUE", "EX-DUE");
        assertThat(nextDay).containsEntry("kind", "EXCEPTION").containsEntry("kindText", "异常")
                .containsEntry("overdueDays", 1).containsEntry("dueDate", "2026-11-10");
        assertThat(exceptionRows(cookie, "asOf=2026-11-10&project=" + CODE_C + "&category=INVOICE_OVERDUE"))
                .isEmpty();
        // 切换查询月历史逾期事项仍可找回
        assertThat(exceptionRow(cookie, "month=2026-12&asOf=2026-11-11&project=" + CODE_C,
                "INVOICE_OVERDUE", "EX-DUE")).containsEntry("overdueDays", 1);

        assertThat(code(postAs(cookie, "/api/ar/confirm-pay",
                Map.of("id", arCode, "receivedOn", "2026-11-11")))).isEqualTo("OK");
        List<Map<String, Object>> afterPaid = exceptionRows(cookie,
                "asOf=2026-11-12&project=" + CODE_C);
        assertThat(afterPaid).extracting(r -> r.get("category"))
                .doesNotContain("INVOICE_UNPAID", "INVOICE_OVERDUE");

        // 无约定回款日: 不推算账期, 始终留在账期内待办, 不因评估日推移或 dueDays 参数变为逾期
        ledgerProject(9113, "PRJ-EX-D", "异常项目丁", BIZ_NICK);
        launchInv(cookie, "PRJ-EX-D", "EX-TERM", "2026-11-01", "20.00", null, null);
        assertThat(exceptionRow(cookie, "asOf=2027-06-01&project=PRJ-EX-D",
                "INVOICE_UNPAID", "EX-TERM")).containsEntry("kind", "TODO")
                .containsEntry("dueDate", "").containsEntry("overdueDays", 0);
        assertThat(exceptionRows(cookie, "asOf=2027-06-01&project=PRJ-EX-D&category=INVOICE_OVERDUE"))
                .isEmpty();
        assertThat(exceptionRow(cookie, "asOf=2027-06-01&project=PRJ-EX-D&dueDays=10",
                "INVOICE_UNPAID", "EX-TERM")).containsEntry("dueDate", "");
    }

    @Test
    void receiptDiffAppearsAfterPaidInvoiceCorrectionAndDisappearsWhenAligned() {
        ledgerProject(9116, "PRJ-EX-RD", "回款差异项目", BIZ_NICK);
        Map<String, Object> launched = launchInv(cookie, "PRJ-EX-RD", "EX-RD", "2026-10-20",
                "100.00", "2026-12-20", null);
        @SuppressWarnings("unchecked")
        Map<String, Object> inv = (Map<String, Object>) launched.get("inv");
        @SuppressWarnings("unchecked")
        Map<String, Object> ar = (Map<String, Object>) launched.get("ar");
        String invId = String.valueOf(inv.get("id"));
        String arId = String.valueOf(ar.get("id"));
        confirmPay(cookie, arId, "2026-11-05");
        assertThat(exceptionRows(cookie, "project=PRJ-EX-RD&category=RECEIPT_DIFF")).isEmpty();

        String corrected = postAs(cookie, "/api/ar/invoice-update",
                Map.of("id", invId, "amount", "99.99", "reason", "票面金额更正"));
        assertThat(code(corrected)).as(corrected).isEqualTo("OK");
        Map<String, Object> row = exceptionRow(cookie,
                "project=PRJ-EX-RD&category=RECEIPT_DIFF", "RECEIPT_DIFF", "EX-RD");
        assertThat(row).containsEntry("categoryText", "回款金额差异")
                .containsEntry("kind", "EXCEPTION").containsEntry("kindText", "异常")
                .containsEntry("proj", "PRJ-EX-RD")
                .containsEntry("customerName", "结算兜底客户")
                .containsEntry("refType", "invoice").containsEntry("refId", invId)
                .containsEntry("month", "2026-10")
                .containsEntry("invoiceAmount", "99.99")
                .containsEntry("receivableAmount", "100.00")
                .containsEntry("diffAmount", "0.01").containsEntry("open", true);
        Map<String, Object> detail = detailOfKey(cookie, keyOf(row), "project=PRJ-EX-RD");
        assertThat(detail).isNotNull();
        assertThat(listOf(detail.get("timeline")))
                .extracting(t -> t.get("docType")).contains("sales_invoice");

        String restored = postAs(cookie, "/api/ar/invoice-update",
                Map.of("id", invId, "amount", "100.00", "reason", "改回与到账一致"));
        assertThat(code(restored)).as(restored).isEqualTo("OK");
        assertThat(exceptionRows(cookie, "project=PRJ-EX-RD&category=RECEIPT_DIFF")).isEmpty();
    }

    @Test
    void supplierTodosBillUnpaidAndCumulativeOverspendOnlyAfterCumulativePaidExceedsSettlement() {
        ledgerProject(9114, CODE_B, "异常项目乙", BIZ_NICK);
        savePeriodQty(cookie, CODE_B, "2026-10", "2026-10-01", "2026-10-31", 100);
        seedFirstPaidSandUnbilledApply();
        assertSingleMonthPaymentNotOverspend();
        seedPartialBill();
        assertBillUnpaidAndStillNoOverspend();
        assertPaidOffTriggersCumulativeOverspend();
    }

    private void seedFirstPaidSandUnbilledApply() {
        insertApply(9301, "SA-2610-EXA", 9101, "异常供应商甲", 9114, "2026-10", 5, 1,
                "镇江嘉创", 3, "80");
        insertApply(9302, "SA-2610-EXC", 9101, "异常供应商甲", 9114, "2026-10", 5, 1,
                "镇江嘉创", 3, "30");
        insertLedgerBill(9501, "SB-2610-EX1", 9101, "异常供应商甲", "2026-10", "80", 2,
                "镇江嘉创", 1);
        insertBillApply(9501, 9301);
        assertThat(code(registerPayment(cookie, "SB-2610-EX1", "2026-11-10", 80))).isEqualTo("OK");
    }

    private void assertSingleMonthPaymentNotOverspend() {
        List<Map<String, Object>> rows = exceptionRows(cookie, "project=" + CODE_B);
        assertThat(exceptionRow(cookie, "project=" + CODE_B, "APPLY_UNBILLED", "SA-2610-EXC"))
                .containsEntry("kind", "TODO").containsEntry("applyAmount", "30.00")
                .containsEntry("supplierName", "异常供应商甲").containsEntry("period", "2026-10");
        assertThat(rows).extracting(r -> r.get("category")).doesNotContain("CUMULATIVE_OVERSPEND");
        assertThat(exceptionRows(cookie, "project=" + CODE_B + "&category=BILL_UNPAID")).isEmpty();
    }

    private void seedPartialBill() {
        insertApply(9303, "SA-2610-EXD", 9101, "异常供应商甲", 9114, "2026-11", 5, 1,
                "镇江嘉创", 3, "40");
        insertLedgerBill(9502, "SB-2610-EX2", 9101, "异常供应商甲", "2026-11", "40", 2,
                "镇江嘉创", 1);
        insertBillApply(9502, 9303);
        assertThat(code(registerPayment(cookie, "SB-2610-EX2", "2026-11-15", 10))).isEqualTo("OK");
    }

    private void assertBillUnpaidAndStillNoOverspend() {
        Map<String, Object> billTodo = exceptionRow(cookie, "project=" + CODE_B,
                "BILL_UNPAID", "SB-2610-EX2");
        assertThat(billTodo).containsEntry("kind", "TODO").containsEntry("billAmount", "40.00")
                .containsEntry("paidAmount", "10.00").containsEntry("unpaidAmount", "30.00")
                .containsEntry("supplierName", "异常供应商甲").containsEntry("payerName", "镇江嘉创");
        assertThat(exceptionRows(cookie, "project=" + CODE_B)).extracting(r -> r.get("category"))
                .doesNotContain("CUMULATIVE_OVERSPEND");
    }

    private void assertPaidOffTriggersCumulativeOverspend() {
        assertThat(code(registerPayment(cookie, "SB-2610-EX2", "2026-11-16", 30))).isEqualTo("OK");
        List<Map<String, Object>> afterPaid = exceptionRows(cookie, "project=" + CODE_B);
        assertThat(afterPaid).extracting(r -> r.get("category")).doesNotContain("BILL_UNPAID");
        Map<String, Object> over = exceptionRow(cookie, "project=" + CODE_B,
                "CUMULATIVE_OVERSPEND", CODE_B);
        assertThat(over).containsEntry("kind", "EXCEPTION").containsEntry("kindText", "异常")
                .containsEntry("supplierPaidAmount", "120.00")
                .containsEntry("customerSettledAmount", "100.00")
                .containsEntry("overAmount", "20.00").containsEntry("proj", CODE_B);
    }

    @Test
    void legacyStatus3BillWithoutVerifiedPaymentsDoesNotCountAsCumulativePaid() {
        ledgerProject(9115, "PRJ-EX-LEG", "异常项目存量", BIZ_NICK);
        savePeriodQty(cookie, "PRJ-EX-LEG", "2026-10", "2026-10-01", "2026-10-31", 50);
        insertApply(9311, "SA-2610-LEG", 9101, "异常供应商甲", 9115, "2026-10", 5, 1,
                "镇江嘉创", 3, "80");
        insertLedgerBill(9511, "SB-2610-LEG", 9101, "异常供应商甲", "2026-10", "80", 3,
                "镇江嘉创", 1);
        insertBillApply(9511, 9311);

        assertThat(exceptionRows(cookie, "project=PRJ-EX-LEG"))
                .extracting(r -> r.get("category")).doesNotContain("CUMULATIVE_OVERSPEND");

        insertLedgerBillPayment(9511, "2026-10-20", "80", "补录实际打款流水", null);
        Map<String, Object> over = exceptionRow(cookie, "project=PRJ-EX-LEG",
                "CUMULATIVE_OVERSPEND", "PRJ-EX-LEG");
        assertThat(over).containsEntry("kind", "EXCEPTION")
                .containsEntry("supplierPaidAmount", "80.00")
                .containsEntry("customerSettledAmount", "50.00")
                .containsEntry("overAmount", "30.00").containsEntry("proj", "PRJ-EX-LEG");
    }
}
