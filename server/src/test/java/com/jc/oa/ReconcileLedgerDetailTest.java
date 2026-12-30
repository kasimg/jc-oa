package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 项目月度对账台账下钻与历史归属验收 (reconcile ticket 08): 从台账任一数字可追溯到客户结算期/发票与开票主体/
 * 应收回款/供应商执行明细/结算单付款流水/统一业务时间线; 改月后原月与新月同步; 负责人快照与存量待核实标注。
 */
@SuppressWarnings("unchecked")
class ReconcileLedgerDetailTest extends ReconcileLedgerTestSupport {

    private long drillPeriodId;
    private String drillApplyCode;
    private String drillArId;

    @BeforeEach
    void seedSuppliers() {
        insertSup(9101, "台账供应商甲", "张三", "4402****9101");
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        bizCookie();
    }

    @Test
    void drilldownCoversEveryMetricSourcesCalcBasisAndTimelineAndSyncsAfterMonthMove() {
        seedDrilldown();
        Map<String, Object> row = ledgerRow(cookie, "?month=2026-11", "PRJ-DTL", "2026-11");
        assertThat(row).containsEntry("projectReceivable", "100.00")
                .containsEntry("ourInvoiced", "106.00").containsEntry("customerReceived", "106.00")
                .containsEntry("supplierPayable", "80.00").containsEntry("supplierPaid", "0.00")
                .containsEntry("customerSettleMinusPaid", "100.00").containsEntry("receivedMinusPaid", "106.00")
                .containsEntry("dualDiff", "20.00").containsEntry("otherPayable", "0.00")
                .containsEntry("projectPayable", "80.00").containsEntry("projectBalance", "20.00")
                .containsEntry("projectUnsettled", "80.00").containsEntry("customerSettled", true)
                .containsEntry("customerSettlementState", "已结算").containsEntry("customerName", "下钻客户")
                .containsEntry("customerShort", "下钻").containsEntry("industry", "数据标注")
                .containsEntry("owner", BIZ_NICK).containsEntry("metadataSource", "SNAPSHOT")
                .containsEntry("needsVerify", false);
        assertThat((List<String>) row.get("tags")).containsExactly("长期", "重点");
        assertDetailAndTimeline();
        assertMonthMove();
    }

    private void seedDrilldown() {
        ledgerProject(9101, "PRJ-DTL", "下钻项目", BIZ_NICK, "1", "[\"长期\",\"重点\"]", "数据标注");
        jdbc.update("update cus_customer set name = '下钻客户', short_name = '下钻', industry = '数据标注' "
                + "where id = 91880001");
        insertSupItem(9101, 9101, "语音转写", "条", "");
        savePeriod(cookie, "PRJ-DTL", "2026-11", "2026-11-21", "2026-12-20", lineOf(100));
        drillPeriodId = settlePeriodId(cookie, "PRJ-DTL", "2026-11", "2026-11-21");
        Map<String, Object> launched = launchInvoice(cookie, "PRJ-DTL", "INV-DTL-A", "2026-11-15",
                "106.00", "100.00", "6.00", "开票主体甲", "TAX-甲");
        Map<String, Object> inv = (Map<String, Object>) launched.get("inv");
        Map<String, Object> ar = (Map<String, Object>) launched.get("ar");
        drillArId = String.valueOf(ar.get("id"));
        linkInvoice(cookie, String.valueOf(inv.get("id")), List.of(String.valueOf(drillPeriodId)));
        confirmPay(cookie, drillArId, "2026-11-20");
        Map<String, Object> apply = createAndSettleApply(cookie, "PRJ-DTL", "S-9101", "2026-11",
                applyLine("语音转写", 1, 150, 50, 5));
        drillApplyCode = String.valueOf(apply.get("id"));
        insertLedgerBill(9501, "SB-2611-DTL", 9101, "台账供应商甲", "2026-11", "80", 2, "镇江嘉创", 1);
        insertBillApply(9501, applyIdOf(drillApplyCode));
        assertThat(code(registerPayment(cookie, "SB-2611-DTL", "2026-11-25", 30))).isEqualTo("OK");
    }

    private void assertDetailAndTimeline() {
        Map<String, Object> detail = detail(cookie, "PRJ-DTL", "2026-11");
        assertThat(detail).containsEntry("customerVisible", true).containsEntry("proj", "PRJ-DTL");
        assertSettlementSection(detail);
        assertInvoiceSection(detail, drillArId);
        assertReceivableAndReceiptSections(detail, drillArId);
        assertSupplierSection(detail, drillApplyCode);
        List<Map<String, Object>> timeline = listOf(detail.get("timeline"));
        assertThat(timeline).isNotEmpty();
        assertThat(timeline).extracting(r -> r.get("docType"))
                .contains("customer_settlement", "sales_invoice", "receipt");
        Map<String, Object> event = timeline.stream()
                .filter(r -> "sales_invoice".equals(r.get("docType"))
                        && "2026-11-15".equals(r.get("occurredOn")))
                .findFirst().orElseThrow();
        assertThat(event).containsEntry("docCode", "INV-DTL-A");
        assertThat(event.get("operatedAt")).isNotNull();
    }

    private void assertMonthMove() {
        String moved = savePeriod(cookie, "PRJ-DTL", "2026-12", "2026-11-21", "2026-12-20",
                lineOf(100), drillPeriodId, null, "双方确认改归 12 月");
        assertThat(code(moved)).isEqualTo("OK");
        Map<String, Object> nov = ledgerRow(cookie, "?month=2026-11", "PRJ-DTL", "2026-11");
        assertThat(nov).containsEntry("customerSettled", false)
                .containsEntry("customerSettlementState", "未结算")
                .containsEntry("projectReceivable", null).containsEntry("dualDiff", null);
        Map<String, Object> dec = ledgerRow(cookie, "?month=2026-12", "PRJ-DTL", "2026-12");
        assertThat(dec).containsEntry("projectReceivable", "100.00").containsEntry("customerSettled", true);
        Map<String, Object> decDetail = detail(cookie, "PRJ-DTL", "2026-12");
        Map<String, Object> settlement = (Map<String, Object>) decDetail.get("settlement");
        assertThat(settlement).containsEntry("settled", true).containsEntry("total", "100.00");
        assertThat(listOf(settlement.get("periods")).get(0))
                .containsEntry("attributionMonth", "2026-12").containsEntry("amount", "100.00");
        Map<String, Object> novDetail = detail(cookie, "PRJ-DTL", "2026-11");
        Map<String, Object> novSettlement = (Map<String, Object>) novDetail.get("settlement");
        assertThat(novSettlement).containsEntry("settled", false)
                .containsEntry("state", "未结算").containsEntry("total", "0.00");
        assertThat(listOf(novSettlement.get("periods"))).isEmpty();
    }

    private void assertSettlementSection(Map<String, Object> detail) {
        Map<String, Object> settlement = (Map<String, Object>) detail.get("settlement");
        assertThat(settlement).containsEntry("settled", true).containsEntry("needsVerify", false)
                .containsEntry("total", "100.00");
        List<Map<String, Object>> periods = listOf(settlement.get("periods"));
        assertThat(periods).hasSize(1);
        Map<String, Object> period = periods.get(0);
        assertThat(period).containsEntry("attributionMonth", "2026-11")
                .containsEntry("startOn", "2026-11-21").containsEntry("endOn", "2026-12-20")
                .containsEntry("amount", "100.00");
        Map<String, Object> snapshot = (Map<String, Object>) period.get("snapshot");
        assertThat(snapshot).containsEntry("customerName", "下钻客户")
                .containsEntry("customerShort", "下钻").containsEntry("industry", "数据标注")
                .containsEntry("owner", BIZ_NICK);
        List<Map<String, Object>> lines = listOf(period.get("lines"));
        Map<String, Object> calc = (Map<String, Object>) lines.get(0).get("calc");
        assertThat(calc).containsEntry("ruleVersion", "MONEY_RULE_V1")
                .containsEntry("roundedAmount", "100.00").containsEntry("finalAmount", "100.00");
    }

    private void assertInvoiceSection(Map<String, Object> detail, String arCode) {
        Map<String, Object> invoices = (Map<String, Object>) detail.get("invoices");
        assertThat(invoices).containsEntry("count", 1).containsEntry("total", "106.00")
                .containsEntry("invoicingEntityCount", "1");
        Map<String, Object> item = listOf(invoices.get("items")).get(0);
        assertThat(item).containsEntry("no", "INV-DTL-A").containsEntry("issuedOn", "2026-11-15")
                .containsEntry("amountIncl", "106.00").containsEntry("amountExcl", "100.00")
                .containsEntry("taxAmount", "6.00").containsEntry("taxRate", "6%")
                .containsEntry("sellerName", "开票主体甲").containsEntry("sellerTaxId", "TAX-甲")
                .containsEntry("buyerName", "台账客户").containsEntry("linkStatus", "已关联")
                .containsEntry("linkedAmount", "100.00").containsEntry("receivableCode", arCode)
                .containsEntry("receivableState", "已回款").containsEntry("receivableAmount", "106.00")
                .containsEntry("receivedOn", "2026-11-20");
        Map<String, Object> link = listOf(item.get("links")).get(0);
        assertThat(link).containsEntry("attributionMonth", "2026-11")
                .containsEntry("linkAmount", "100.00").containsEntry("settleAmount", "100.00");
        Map<String, Object> source = (Map<String, Object>) item.get("source");
        assertThat(source).isNotNull();
        assertThat(listOf(source.get("attachments")).get(0))
                .containsEntry("name", "发票原件.jpg");
    }

    private void assertReceivableAndReceiptSections(Map<String, Object> detail, String arCode) {
        Map<String, Object> recv = (Map<String, Object>) detail.get("receivables");
        Map<String, Object> ar = listOf(recv.get("items")).stream()
                .filter(r -> arCode.equals(r.get("code"))).findFirst().orElseThrow();
        assertThat(ar).containsEntry("amount", "106.00").containsEntry("state", "已回款")
                .containsEntry("dueOn", "").containsEntry("receivedOn", "2026-11-20")
                .containsEntry("invoiceNo", "INV-DTL-A");
        Map<String, Object> receipt = listOf(recv.get("receipts")).get(0);
        assertThat(receipt).containsEntry("receivableCode", arCode).containsEntry("amount", "106.00")
                .containsEntry("receivedOn", "2026-11-20").containsEntry("receivedMonth", "2026-11")
                .containsEntry("source", "SINGLE").containsEntry("legacy", false)
                .containsEntry("verifyStatus", "已核实");
    }

    private void assertSupplierSection(Map<String, Object> detail, String applyCode) {
        Map<String, Object> supplier = (Map<String, Object>) detail.get("supplier");
        Map<String, Object> apply = listOf(supplier.get("applies")).get(0);
        assertThat(apply).containsEntry("id", applyCode).containsEntry("sup", "S-9101")
                .containsEntry("supplierName", "台账供应商甲").containsEntry("payer", "镇江嘉创")
                .containsEntry("state", "已结算").containsEntry("amount", "80.00");
        Map<String, Object> line = listOf(apply.get("lines")).get(0);
        assertThat(line).containsEntry("coef", 50).containsEntry("bonus", "5.00")
                .containsEntry("finalAmount", "80.00");
        Map<String, Object> calc = (Map<String, Object>) line.get("calc");
        assertThat(calc).containsEntry("ruleVersion", "MONEY_RULE_V1")
                .containsEntry("rawProduct", "150").containsEntry("scaledPreRound", "75")
                .containsEntry("roundedAmount", "75.00").containsEntry("finalAmount", "80.00")
                .containsEntry("manualAdjustment", "5.00");
        Map<String, Object> unsettled = listOf(supplier.get("unsettledDetails")).get(0);
        assertThat(unsettled).containsEntry("apply", applyCode).containsEntry("amount", "80.00")
                .containsEntry("bill", "SB-2611-DTL").containsEntry("billState", "支付中");
        Map<String, Object> bill = listOf(supplier.get("bills")).get(0);
        assertThat(bill).containsEntry("id", "SB-2611-DTL").containsEntry("amount", "80.00")
                .containsEntry("paidAsOf", "30.00").containsEntry("unpaidBalance", "50.00")
                .containsEntry("payer", "镇江嘉创");
        Map<String, Object> pay = listOf(bill.get("payments")).get(0);
        assertThat(pay).containsEntry("date", "2026-11-25").containsEntry("amount", "30.00");
    }

    @Test
    void ownerSnapshotRetainedAndLegacyFactsMarkedPendingVerify() {
        ledgerProject(9101, "PRJ-HIST-08", "历史归属项目", "旧商务", "1", "[\"长期\",\"重点\"]", "数据标注");
        jdbc.update("update cus_customer set name = '历史客户甲', short_name = '历史甲', industry = '数据标注' "
                + "where id = 91880001");
        savePeriod(cookie, "PRJ-HIST-08", "2026-11", "2026-11-01", "2026-11-07", lineOf(30));
        jdbc.update("update cus_customer set name = '新客户名', short_name = '新简称', industry = '新行业' "
                + "where id = 91880001");
        jdbc.update("update prj_project set biz_owners = '[\"新商务\"]'::jsonb, biz_owner = '新商务', "
                + "tags = '[\"新标签\"]'::jsonb, pm = '新PM', pms = '[\"新PM\"]'::jsonb where id = 9101");
        Map<String, Object> old = ledgerRow(cookie, "?month=2026-11", "PRJ-HIST-08", "2026-11");
        assertThat(old).containsEntry("owner", "旧商务").containsEntry("customerName", "历史客户甲")
                .containsEntry("customerShort", "历史甲").containsEntry("industry", "数据标注")
                .containsEntry("metadataSource", "SNAPSHOT").containsEntry("needsVerify", false);
        assertThat((List<String>) old.get("tags")).containsExactly("长期", "重点");
        assertThat((List<String>) old.get("owners")).containsExactly("旧商务");
        assertLegacyAndSnapshot(old);
        assertLegacyReceipts();
        assertLegacyStatus3Bill();
    }

    private void assertLegacyAndSnapshot(Map<String, Object> old) {
        // 存量仅月份结算 (LEGACY): 沿用归属月、缺失归属不按当前主档填, 标待核实
        ledgerProject(9102, "PRJ-LEGACY-08", "存量历史项目", "当前商务");
        jdbc.update("insert into settle_customer (project_id, period, amount_total, source) "
                + "values (9102, '2026-10', 50, 'LEGACY')");
        Map<String, Object> legacy = ledgerRow(cookie, "?month=2026-10", "PRJ-LEGACY-08", "2026-10");
        assertThat(legacy).containsEntry("projectReceivable", "50.00").containsEntry("owner", "")
                .containsEntry("customerName", "").containsEntry("customerShort", "")
                .containsEntry("industry", "").containsEntry("needsVerify", true);
        assertThat((List<String>) legacy.get("pendingVerify"))
                .contains("startOn", "endOn", "owner", "customer", "project", "industry", "tags");
        assertThat((List<String>) legacy.get("tags")).isEmpty();
    }

    private void assertLegacyReceipts() {
        // ticket 05 存量已回款应收无 receipt 行: 按真实 received_on 补入并标待核实; 缺到账日不虚构月份
        insertLegacyReceivable(9301, "AR-2611-LEG", 9101, "70.00", 2, "2026-11-18");
        insertLegacyReceivable(9302, "AR-2611-LEG2", 9101, "20.00", 2, null);
        Map<String, Object> withLegacy = ledgerRow(cookie, "?month=2026-11", "PRJ-HIST-08", "2026-11");
        assertThat(withLegacy).containsEntry("customerReceived", "70.00").containsEntry("needsVerify", true);
        assertThat((List<String>) withLegacy.get("pendingVerify")).contains("receipt");
        Map<String, Object> detail = detail(cookie, "PRJ-HIST-08", "2026-11");
        Map<String, Object> recv = (Map<String, Object>) detail.get("receivables");
        Map<String, Object> legacyReceipt = listOf(recv.get("receipts")).stream()
                .filter(r -> "AR-2611-LEG".equals(r.get("receivableCode"))).findFirst().orElseThrow();
        assertThat(legacyReceipt).containsEntry("amount", "70.00").containsEntry("source", "LEGACY")
                .containsEntry("legacy", true).containsEntry("verifyStatus", "待核实")
                .containsEntry("receivedOn", "2026-11-18");
        Map<String, Object> unattributed = listOf(recv.get("unattributedReceipts")).get(0);
        assertThat(unattributed).containsEntry("receivableCode", "AR-2611-LEG2")
                .containsEntry("receivedOn", "").containsEntry("amount", "20.00")
                .containsEntry("verifyStatus", "待核实");
        // 2026-12 月不因缺日期旧单凭空多出回款
        assertThat(ledgerRows(cookie, "?month=2026-12")).isEmpty();
    }

    private void assertLegacyStatus3Bill() {
        // ticket 06 存量 status=3 结算单 (无付款流水): 保持未付清可见并标待核实
        ledgerProject(9112, "PRJ-LEG-BILL", "存单项目", BIZ_NICK);
        insertApply(9311, "SA-2611-LEGB", 9101, "台账供应商甲", 9112, "2026-11", 5, 1, "镇江嘉创", 3, "60");
        insertLine(9311, "语音转写", "条", "1", "60", "60", "0");
        insertLedgerBill(9511, "SB-2611-LEGB", 9101, "台账供应商甲", "2026-11", "60", 3, "镇江嘉创", 1);
        insertBillApply(9511, 9311);
        Map<String, Object> billRow = ledgerRow(cookie, "?month=2026-11", "PRJ-LEG-BILL", "2026-11");
        assertThat(billRow).containsEntry("supplierPaid", "0.00").containsEntry("projectUnsettled", "60.00");
        Map<String, Object> billDetail = detail(cookie, "PRJ-LEG-BILL", "2026-11");
        Map<String, Object> supplier = (Map<String, Object>) billDetail.get("supplier");
        Map<String, Object> unsettled = listOf(supplier.get("unsettledDetails")).get(0);
        assertThat(unsettled).containsEntry("bill", "SB-2611-LEGB")
                .containsEntry("paidDateStatus", "待核实");
        assertThat(listOf(supplier.get("bills")).get(0))
                .containsEntry("paidDateStatus", "待核实").containsEntry("paidDate", "");
    }
}
