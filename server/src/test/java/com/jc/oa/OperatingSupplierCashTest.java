package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 供应商三口径隔离验收 (ticket 08):
 * 两项目 60/40 一张结算单; 11 月付 30 → 逐笔实付现金 30、供应商实际未付 70、项目实付 0;
 * 12 月付清 70 → 逐笔实付现金 70、项目口径实付 60/40 归付清月、实际未付 0;
 * 不拿项目未付清结算金额相加代替实际未付; 与台账供应商实付/项目未付清逐分对上.
 */
@SuppressWarnings("unchecked")
class OperatingSupplierCashTest extends OperatingTestSupport {

    private static final String PROJ_A = "PRJ-OP-SUP-A";
    private static final String PROJ_B = "PRJ-OP-SUP-B";

    @BeforeEach
    void seedBase() {
        insertSup(9101, "经营供应商甲", "张三", "4402****9101");
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        ledgerProjectAs(9111, PROJ_A, "供应商口径甲", PM_NICK, BIZ_NICK, "1", null, null);
        ledgerProjectAs(9112, PROJ_B, "供应商口径乙", PM_NICK, BIZ_NICK, "1", null, null);
        seedSettledApply(9301, "SA-2611-OPSA", 9101, "经营供应商甲", 9111, "2026-11", "60");
        seedSettledApply(9302, "SA-2611-OPSB", 9101, "经营供应商甲", 9112, "2026-11", "40");
        insertLedgerBill(9501, "SB-2611-OPS", 9101, "经营供应商甲", "2026-11", "100", 2,
                "镇江嘉创", 1);
        insertBillApply(9501, 9301);
        insertBillApply(9501, 9302);
    }

    @Test
    void partialPaymentThenPaidOffKeepsThreeCalibersSeparate() {
        insertLedgerBillPayment(9501, "2026-11-20", "30", "首笔", null);
        jdbc.update("update settle_bill set paid_amount = 30 where id = 9501");
        assertNov();
        payOffInDecember();
        assertDec();
        assertRangeAndHistory();
    }

    private void assertNov() {
        Map<String, Object> a = overviewRow(cookie, "month=2026-11", PROJ_A);
        Map<String, Object> b = overviewRow(cookie, "month=2026-11", PROJ_B);
        assertThat(metricsOf(a, "period")).containsEntry("supplierPaid", "0.00")
                .containsEntry("supplierPayable", "60.00").containsEntry("projectUnsettled", "60.00");
        assertThat(metricsOf(b, "period")).containsEntry("supplierPaid", "0.00")
                .containsEntry("supplierPayable", "40.00").containsEntry("projectUnsettled", "40.00");
        Map<String, Object> sum = summaryOf(cookie, "month=2026-11");
        assertThat(sum).containsEntry("supplierPaidCash", "30.00")
                .containsEntry("supplierActualUnpaid", "70.00");
        assertThat(metricsOf(sum, "period")).containsEntry("supplierPaid", "0.00")
                .containsEntry("supplierPayable", "100.00").containsEntry("projectUnsettled", "100.00");
        Map<String, Object> sup = analysisRow(cookie,
                "view=supplierSpend&dimension=supplier&month=2026-11", "S-9101");
        assertThat(metricsOf(sup, "current")).containsEntry("supplierPaidCash", "30.00")
                .containsEntry("supplierPaid", "0.00").containsEntry("supplierActualUnpaid", "70.00")
                .containsEntry("supplierPayable", "100.00").containsEntry("projectUnsettled", null);
        // 台账供应商实付(项目口径)仍为 0, 项目未付清结算金额 60/40 (不等同实际未付 70)
        assertThat(ledgerRow(cookie, "?month=2026-11", PROJ_A, "2026-11"))
                .containsEntry("supplierPaid", "0.00").containsEntry("projectUnsettled", "60.00");
        assertThat(ledgerRow(cookie, "?month=2026-11", PROJ_B, "2026-11"))
                .containsEntry("supplierPaid", "0.00").containsEntry("projectUnsettled", "40.00");
    }

    private void payOffInDecember() {
        insertLedgerBillPayment(9501, "2026-12-10", "70", "尾款", null);
        jdbc.update("update settle_bill set status = 3, paid_amount = 100, paid_at = now() where id = 9501");
    }

    private void assertDec() {
        Map<String, Object> a = overviewRow(cookie, "month=2026-12", PROJ_A);
        Map<String, Object> b = overviewRow(cookie, "month=2026-12", PROJ_B);
        assertThat(metricsOf(a, "period")).containsEntry("supplierPaid", "60.00")
                .containsEntry("projectUnsettled", "0.00");
        assertThat(metricsOf(b, "period")).containsEntry("supplierPaid", "40.00")
                .containsEntry("projectUnsettled", "0.00");
        Map<String, Object> sum = summaryOf(cookie, "month=2026-12");
        assertThat(sum).containsEntry("supplierPaidCash", "70.00")
                .containsEntry("supplierActualUnpaid", "0.00");
        assertThat(metricsOf(sum, "period")).containsEntry("supplierPaid", "100.00");
        Map<String, Object> sup = analysisRow(cookie,
                "view=supplierSpend&dimension=supplier&month=2026-12", "S-9101");
        assertThat(metricsOf(sup, "current")).containsEntry("supplierPaidCash", "70.00")
                .containsEntry("supplierPaid", "100.00").containsEntry("supplierActualUnpaid", "0.00");
        assertThat(ledgerRow(cookie, "?month=2026-12", PROJ_A, "2026-12"))
                .containsEntry("supplierPaid", "60.00");
        assertThat(ledgerRow(cookie, "?month=2026-12", PROJ_B, "2026-12"))
                .containsEntry("supplierPaid", "40.00");
    }

    private void assertRangeAndHistory() {
        Map<String, Object> range = summaryOf(cookie, "from=2026-11&to=2026-12");
        assertThat(range).containsEntry("supplierPaidCash", "100.00")
                .containsEntry("supplierActualUnpaid", "0.00");
        assertThat(metricsOf(range, "period")).containsEntry("supplierPaid", "100.00");
        List<Map<String, Object>> ledger = ledgerRows(cookie, "?from=2026-11&to=2026-12");
        assertThat(ledger).hasSize(4);
        assertThat(ledger.stream().filter(r -> "2026-11".equals(r.get("month")))
                .map(r -> String.valueOf(r.get("supplierPaid"))))
                .containsOnly("0.00");
        // 回看 11 月历史: 项目口径实付仍 0, 实际未付 70, 项目未付清 60/40
        Map<String, Object> novSummary = summaryOf(cookie, "month=2026-11");
        assertThat(novSummary).containsEntry("supplierPaidCash", "30.00")
                .containsEntry("supplierActualUnpaid", "70.00");
        assertThat(metricsOf(overviewRow(cookie, "month=2026-11", PROJ_A), "period"))
                .containsEntry("supplierPaid", "0.00").containsEntry("projectUnsettled", "60.00");
    }
}
