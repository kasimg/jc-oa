package com.jc.oa;

import com.jc.oa.common.base.OaTime;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 项目月度对账台账核心口径验收 (reconcile ticket 08 T01/T04/T10/T11):
 * 五项指标按各域归月合并、未结算与零元区分、多家供应商/多票/多标签去重、跨月区间发生额累加与月末余额保留。
 */
@SuppressWarnings("unchecked")
class ReconcileLedgerCoreTest extends ReconcileLedgerTestSupport {

    @BeforeEach
    void seedSuppliers() {
        insertSup(9101, "台账供应商甲", "张三", "4402****9101");
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        insertSup(9102, "台账供应商乙", "李四", "4402****9102");
        jdbc.update("update sup_contact set phone = '13800009102' where supplier_id = 9102");
    }

    @Test
    void t01NovSettlementSupplierPayablePaidAttributionAndBackfillMonth() {
        ledgerProject(9101, "PRJ-T01", "T01项目", BIZ_NICK);
        savePeriod(cookie, "PRJ-T01", "2026-11", "2026-11-01", "2026-11-30", lineOf(100));
        insertApply(9301, "SA-2611-T01", 9101, "台账供应商甲", 9101, "2026-11", 5, 1, "镇江嘉创", 3, "80");
        insertLine(9301, "语音转写", "条", "1", "80", "80", "0");
        insertLedgerBill(9501, "SB-2611-T01", 9101, "台账供应商甲", "2026-11", "80", 2, "镇江嘉创", 1);
        insertBillApply(9501, 9301);
        OaTime.pinForTest(LocalDateTime.of(2027, 1, 5, 10, 0));
        assertThat(code(registerPayment(cookie, "SB-2611-T01", "2026-12-10", 80))).isEqualTo("OK");
        OaTime.pinForTest(null);

        Map<String, Object> nov = ledgerRow(cookie, "?month=2026-11", "PRJ-T01", "2026-11");
        assertThat(nov).containsEntry("projectReceivable", "100.00")
                .containsEntry("customerSettled", true)
                .containsEntry("supplierPayable", "80.00").containsEntry("pendingTotal", "0.00")
                .containsEntry("supplierPaid", "0.00").containsEntry("customerSettleMinusPaid", "100.00")
                .containsEntry("receivedMinusPaid", "0.00").containsEntry("dualDiff", "20.00")
                .containsEntry("otherPayable", "0.00").containsEntry("projectPayable", "80.00")
                .containsEntry("projectBalance", "20.00").containsEntry("projectUnsettled", "80.00");
        // 12 月无新客户结算仍列出项目实付 80, 客户状态未结算
        Map<String, Object> dec = ledgerRow(cookie, "?month=2026-12", "PRJ-T01", "2026-12");
        assertThat(dec).containsEntry("customerSettled", false)
                .containsEntry("customerSettlementState", "未结算")
                .containsEntry("projectReceivable", null)
                .containsEntry("supplierPayable", "0.00").containsEntry("supplierPaid", "80.00")
                .containsEntry("pendingTotal", "0.00").containsEntry("projectUnsettled", "0.00");
        // 次月补登的 2027-01 不重复入账
        assertThat(ledgerRows(cookie, "?month=2027-01")).isEmpty();
        // 付清后回看 11 月: 月末历史余额仍 80, 实付仍 0
        Map<String, Object> novAgain = ledgerRow(cookie, "?month=2026-11", "PRJ-T01", "2026-11");
        assertThat(novAgain).containsEntry("supplierPaid", "0.00")
                .containsEntry("projectUnsettled", "80.00");
    }

    @Test
    void t10MultipleSuppliersInvoicesTagsCountCustomerOnceAndNoSplit() {
        ledgerProject(9101, "PRJ-T10", "T10项目", BIZ_NICK, "1", "[\"长期\",\"重点\"]", "数据标注");
        savePeriod(cookie, "PRJ-T10", "2026-11", "2026-11-01", "2026-11-30", lineOf(120));
        insertApply(9301, "SA-2611-T10A", 9101, "台账供应商甲", 9101, "2026-11", 5, 1, "镇江嘉创", 3, "60");
        insertLineWithStage(9301, "语音转写", "条", "标注", "1", "100", "100", "0", 60);
        insertApply(9302, "SA-2611-T10B", 9102, "台账供应商乙", 9101, "2026-11", 5, 1, "镇江嘉创", 3, "40");
        insertLine(9302, "语音转写", "条", "1", "40", "40", "0");
        insertApply(9303, "SA-2611-T10P", 9101, "台账供应商甲", 9101, "2026-11", 2, 1, "镇江嘉创", 3, "15");
        insertLine(9303, "语音转写", "条", "1", "15", "15", "0");
        insertApply(9304, "SA-2611-T10D", 9101, "台账供应商甲", 9101, "2026-11", 0, 1, "镇江嘉创", 3, "99");
        insertApply(9305, "SA-2611-T10R", 9101, "台账供应商甲", 9101, "2026-11", 6, 1, "镇江嘉创", 3, "88");
        Map<String, Object> invA = launchInvoice(cookie, "PRJ-T10", "INV-T10-A", "2026-11-05",
                "53.00", "50.00", "3.00", "开票主体甲", "TAX-A");
        Map<String, Object> invB = launchInvoice(cookie, "PRJ-T10", "INV-T10-B", "2026-11-20",
                "53.00", "50.00", "3.00", "开票主体丙", "TAX-C");
        assertThat(invA).isNotNull();
        assertThat(invB).isNotNull();

        Map<String, Object> row = ledgerRow(cookie, "?month=2026-11", "PRJ-T10", "2026-11");
        assertThat(row).containsEntry("projectReceivable", "120.00")
                .containsEntry("supplierPayable", "100.00").containsEntry("pendingTotal", "15.00")
                .containsEntry("dualDiff", "20.00").containsEntry("projectPayable", "100.00")
                .containsEntry("projectBalance", "20.00").containsEntry("ourInvoiced", "106.00")
                .containsEntry("projectUnsettled", "100.00");
        assertThat((List<String>) row.get("tags")).containsExactly("长期", "重点");
        assertThat(row).containsEntry("owner", BIZ_NICK).containsEntry("industry", "数据标注");

        // 下钻: 供应商执行明细不拆入客户金额; 明细列表逐条保留来源不重复累计
        Map<String, Object> detail = detail(cookie, "PRJ-T10", "2026-11");
        Map<String, Object> supplier = (Map<String, Object>) detail.get("supplier");
        assertThat(listOf(supplier.get("applies"))).hasSize(3);
        assertThat(detail.get("supplier").toString()).doesNotContain("120.00");
        Map<String, Object> invoices = (Map<String, Object>) detail.get("invoices");
        assertThat(listOf(invoices.get("items"))).hasSize(2);
        assertThat(invoices.toString()).contains("开票主体甲", "开票主体丙");
        Map<String, Object> settlement = (Map<String, Object>) detail.get("settlement");
        assertThat(settlement).containsEntry("total", "120.00");
        assertThat(listOf(settlement.get("periods"))).hasSize(1);
    }

    @Test
    void t04UnsettledAndSavedZeroDistinguishedAndBackfillGoesToAttributionMonth() {
        ledgerProject(9111, "PRJ-T04-A", "T04甲", BIZ_NICK);
        ledgerProject(9112, "PRJ-T04-B", "T04乙", BIZ_NICK);
        insertApply(9301, "SA-2611-T04A", 9101, "台账供应商甲", 9111, "2026-11", 5, 1, "镇江嘉创", 3, "50");
        insertLine(9301, "语音转写", "条", "1", "50", "50", "0");
        insertApply(9302, "SA-2611-T04B", 9101, "台账供应商甲", 9112, "2026-11", 5, 1, "镇江嘉创", 3, "50");
        insertLine(9302, "语音转写", "条", "1", "50", "50", "0");
        savePeriod(cookie, "PRJ-T04-B", "2026-11", "2026-11-01", "2026-11-30", lineOf(0));

        Map<String, Object> a = ledgerRow(cookie, "?month=2026-11", "PRJ-T04-A", "2026-11");
        assertThat(a).containsEntry("customerSettled", false)
                .containsEntry("customerSettlementState", "未结算")
                .containsEntry("projectReceivable", null).containsEntry("dualDiff", null)
                .containsEntry("projectBalance", null).containsEntry("supplierPayable", "50.00");
        Map<String, Object> b = ledgerRow(cookie, "?month=2026-11", "PRJ-T04-B", "2026-11");
        assertThat(b).containsEntry("customerSettled", true)
                .containsEntry("customerSettlementState", "已结算")
                .containsEntry("projectReceivable", "0.00").containsEntry("dualDiff", "-50.00")
                .containsEntry("projectBalance", "-50.00");
        // 补录旧月: 归属月为 2026-10 (起止日期跨 9-10 仍整笔归 10 月)
        savePeriod(cookie, "PRJ-T04-A", "2026-10", "2026-09-21", "2026-10-20", lineOf(30));
        Map<String, Object> oct = ledgerRow(cookie, "?month=2026-10", "PRJ-T04-A", "2026-10");
        assertThat(oct).containsEntry("projectReceivable", "30.00").containsEntry("customerSettled", true);
        assertThat(ledgerRow(cookie, "?month=2026-11", "PRJ-T04-A", "2026-11"))
                .containsEntry("customerSettled", false);
    }

    @Test
    void t11CrossMonthPartialThenPaidOffKeepsHistoricalMonthEndBalance() {
        ledgerProject(9111, "PRJ-T11-A", "T11甲", BIZ_NICK);
        ledgerProject(9112, "PRJ-T11-B", "T11乙", BIZ_NICK);
        insertApply(9301, "SA-2611-T11A", 9101, "台账供应商甲", 9111, "2026-11", 5, 1, "镇江嘉创", 3, "60");
        insertLine(9301, "语音转写", "条", "1", "60", "60", "0");
        insertApply(9302, "SA-2611-T11B", 9101, "台账供应商甲", 9112, "2026-11", 5, 1, "镇江嘉创", 3, "40");
        insertLine(9302, "语音转写", "条", "1", "40", "40", "0");
        insertLedgerBill(9501, "SB-2611-T11", 9101, "台账供应商甲", "2026-11", "100", 2, "镇江嘉创", 1);
        insertBillApply(9501, 9301);
        insertBillApply(9501, 9302);
        assertThat(code(registerPayment(cookie, "SB-2611-T11", "2026-11-28", 30))).isEqualTo("OK");
        OaTime.pinForTest(LocalDateTime.of(2027, 1, 5, 10, 0));
        assertThat(code(registerPayment(cookie, "SB-2611-T11", "2026-12-10", 70))).isEqualTo("OK");
        OaTime.pinForTest(null);

        List<Map<String, Object>> rows = ledgerRows(cookie, "?from=2026-11&to=2026-12");
        Map<String, Object> aNov = ledgerRow(cookie, "?from=2026-11&to=2026-12", "PRJ-T11-A", "2026-11");
        Map<String, Object> bNov = ledgerRow(cookie, "?from=2026-11&to=2026-12", "PRJ-T11-B", "2026-11");
        assertThat(aNov).containsEntry("supplierPayable", "60.00").containsEntry("supplierPaid", "0.00")
                .containsEntry("projectUnsettled", "60.00");
        assertThat(bNov).containsEntry("supplierPayable", "40.00").containsEntry("supplierPaid", "0.00")
                .containsEntry("projectUnsettled", "40.00");
        assertThat(ledgerRow(cookie, "?from=2026-11&to=2026-12", "PRJ-T11-A", "2026-12"))
                .containsEntry("supplierPayable", "0.00").containsEntry("supplierPaid", "60.00")
                .containsEntry("projectUnsettled", "0.00");
        assertThat(ledgerRow(cookie, "?from=2026-11&to=2026-12", "PRJ-T11-B", "2026-12"))
                .containsEntry("supplierPaid", "40.00").containsEntry("projectUnsettled", "0.00");
        // 区间发生额按月累加 = 100; 之后付清不回写 11 月末余额
        java.math.BigDecimal paidSum = rows.stream()
                .map(r -> new java.math.BigDecimal(String.valueOf(r.get("supplierPaid"))))
                .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
        assertThat(paidSum).isEqualByComparingTo("100");
        assertThat(ledgerRow(cookie, "?month=2026-11", "PRJ-T11-A", "2026-11"))
                .containsEntry("projectUnsettled", "60.00").containsEntry("supplierPaid", "0.00");
    }
}
