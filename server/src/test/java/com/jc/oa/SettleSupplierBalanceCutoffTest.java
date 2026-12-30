package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 供应商实际未付余额期末截止验收 (reconcile review fix):
 * 取消计划付款月过滤, 改按截至期末实际成单 (created_at 自然日) 或期末前实际打款判断在用结算单;
 * 期间实际打款仍按流水实际打款日汇总, 挂单申请去重与结算单侧同一口径。
 */
class SettleSupplierBalanceCutoffTest extends SettleChainSupport {

    @BeforeEach
    void seedSupplier() {
        insertSup(9101, "余额供应商", "张三", "4402****9101");
        insertProject(9101, "PRJ-BAL", "余额项目");
    }

    @Test
    @SuppressWarnings("unchecked")
    void periodEndUsesActualPaymentAndFormedDateNotPlannedPayMonth() {
        insertApply(9320, "SA-2612-ADV", 9101, "余额供应商", 9101, "2026-11", 5, 1,
                "镇江嘉创", 3, "100");
        insertLine(9320, "语音转写", "条", "1", "100", "100", "0");
        insertBill(9520, "SB-2612-ADV", 9101, "余额供应商", "2026-12", "100", "100", "0", 2,
                null, null);
        setBillCreatedOn(9520, "2026-11-20");
        insertPayment(9520, "2026-11-25", "30", "提前付款", SMOKE_NAME);
        jdbc.update("update settle_bill set paid_amount = 30 where id = 9520");
        insertBillApply(9520, 9320);
        insertApply(9321, "SA-2612-WAIT", 9101, "余额供应商", 9101, "2026-11", 5, 1,
                "镇江嘉创", 3, "50");
        insertLine(9321, "语音转写", "条", "1", "50", "50", "0");
        insertBill(9521, "SB-2611-WAIT", 9101, "余额供应商", "2026-11", "50", "50", "0", 2,
                null, null);
        setBillCreatedOn(9521, "2026-12-05");
        insertBillApply(9521, 9321);

        Map<String, Object> nov = balance("?month=2026-11");
        assertThat(nov).containsEntry("settledTotal", "150.00")
                .containsEntry("paidInPeriod", "30.00").containsEntry("billUnpaidBalance", "70.00")
                .containsEntry("unbilledSettled", "50.00").containsEntry("formedUnpaid", "0.00")
                .containsEntry("partialRemaining", "70.00").containsEntry("actualUnpaidBalance", "120.00");
        List<Map<String, Object>> novBills = (List<Map<String, Object>>) nov.get("bills");
        assertThat(novBills).extracting(b -> b.get("id")).containsExactly("SB-2612-ADV");
        assertThat(billView(nov, "SB-2612-ADV")).containsEntry("unpaidBalance", "70.00")
                .containsEntry("active", true);

        Map<String, Object> dec = balance("?month=2026-12");
        assertThat(dec).containsEntry("settledTotal", "150.00")
                .containsEntry("paidInPeriod", "0.00").containsEntry("billUnpaidBalance", "120.00")
                .containsEntry("unbilledSettled", "0.00").containsEntry("formedUnpaid", "50.00")
                .containsEntry("partialRemaining", "70.00").containsEntry("actualUnpaidBalance", "120.00");
        List<Map<String, Object>> decBills = (List<Map<String, Object>>) dec.get("bills");
        assertThat(decBills).extracting(b -> b.get("id"))
                .containsExactly("SB-2612-ADV", "SB-2611-WAIT");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> billView(Map<String, Object> balance, String billId) {
        List<Map<String, Object>> bills = (List<Map<String, Object>>) balance.get("bills");
        return bills.stream().filter(b -> billId.equals(b.get("id"))).findFirst()
                .orElseThrow(() -> new AssertionError("缺结算单 " + billId));
    }
}
