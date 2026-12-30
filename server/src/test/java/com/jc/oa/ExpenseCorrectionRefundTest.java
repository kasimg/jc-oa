package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 费用退款与金额/归属更正 (ticket 05):
 * 退款/更正关联原费用记录, 保留原记录值、变更原因与前后结果; 有效版本只计一次;
 * 同步更新受影响项目与月份的其他应付和项目结余; 归属月/项目变化时原月与目标项目各自重算。
 */
@SuppressWarnings("unchecked")
class ExpenseCorrectionRefundTest extends ExpenseTestSupport {

    private static final String PROJECT = "PRJ-EXP-CR";
    private static final String NAME = "更正退款项目";
    private static final String PROJECT_B = "PRJ-EXP-CR-B";
    private static final String NAME_B = "转入项目";

    @BeforeEach
    void seedLedgerBase() {
        insertSup(9101, "费用供应商甲", "张三", "4402****9101");
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        ledgerProject(9111, PROJECT, NAME, BIZ_NICK);
        assertOk(savePeriod(cookie, PROJECT, "2026-11", "2026-11-01", "2026-11-30",
                lineOf(1000000)));
        insertApply(9301, "SA-2611-CR", 9101, "费用供应商甲", 9111, "2026-11", 5, 1,
                "镇江嘉创", 3, "600000");
        insertLine(9301, "语音转写", "条", "1", "600000", "600000", "0");
    }

    @Test
    void correctionAndRefundKeepHistoryAndUpdateOtherPayableAndBalance() {
        String fin = financeSession("exp_fin_cr1");
        String id = createExpense(fin, Map.of(
                "kind", "project", "project", PROJECT, "attributionMonth", "2026-11",
                "occurredOn", "2026-11-15", "amount", "50000", "category", "设备采购",
                "remark", "采购服务器"));
        assertNov(50000);
        assertCorrectAndRefund(fin, id);
        assertMonthMoved(fin, id);
    }

    private void assertCorrectAndRefund(String fin, String id) {
        assertOk(postAs(fin, CORRECT, Map.of("id", id, "amount", "45000",
                "reason", "发票金额更正")));
        Map<String, Object> afterCorrect = expenseRow(fin, id);
        assertThat(afterCorrect).containsEntry("amount", "45000.00").containsEntry("version", 2);
        assertNov(45000);
        Map<String, Object> correctLog = ((List<Map<String, Object>>) afterCorrect.get("logs")).get(1);
        assertThat(correctLog).containsEntry("action", "CORRECT").containsEntry("reason", "发票金额更正");
        assertThat((Map<String, Object>) correctLog.get("before")).containsEntry("amount", "50000.00");
        assertThat((Map<String, Object>) correctLog.get("after")).containsEntry("amount", "45000.00");

        assertOk(postAs(fin, REFUND, Map.of("id", id, "amount", "5000",
                "refundDate", "2026-11-28", "reason", "供应商部分退款")));
        Map<String, Object> afterRefund = expenseRow(fin, id);
        assertThat(afterRefund).containsEntry("amount", "40000.00").containsEntry("version", 3);
        assertNov(40000);
        List<Map<String, Object>> logs = (List<Map<String, Object>>) afterRefund.get("logs");
        assertThat(logs).hasSize(3);
        Map<String, Object> refundLog = logs.get(2);
        assertThat(refundLog).containsEntry("action", "REFUND")
                .containsEntry("reason", "供应商部分退款");
        assertThat((Map<String, Object>) refundLog.get("before")).containsEntry("amount", "45000.00");
        assertThat((Map<String, Object>) refundLog.get("after")).containsEntry("amount", "40000.00")
                .containsEntry("refundAmount", "5000.00").containsEntry("refundDate", "2026-11-28");
    }

    private void assertMonthMoved(String fin, String id) {
        assertOk(postAs(fin, ATTRIBUTE, Map.of("id", id, "kind", "project",
                "project", PROJECT, "attributionMonth", "2026-12", "reason", "费用归属月更正")));
        Map<String, Object> dec = ledgerRow(cookie, "?month=2026-12", PROJECT, "2026-12");
        assertThat(dec).containsEntry("otherPayable", "40000.00")
                .containsEntry("projectPayable", "40000.00").containsEntry("supplierPayable", "0.00");
        assertThat(ledgerValue("2026-11", PROJECT, "otherPayable")).isEqualTo("0.00");
        assertThat(ledgerValue("2026-11", PROJECT, "projectBalance")).isEqualTo("400000.00");
        Map<String, Object> afterMove = expenseRow(fin, id);
        assertThat(afterMove).containsEntry("attributionMonth", "2026-12").containsEntry("version", 4);
        Map<String, Object> moveLog =
                ((List<Map<String, Object>>) afterMove.get("logs")).get(3);
        assertThat(moveLog).containsEntry("action", "ATTRIBUTE").containsEntry("reason", "费用归属月更正");
        assertThat((Map<String, Object>) moveLog.get("before"))
                .containsEntry("attributionMonth", "2026-11");
        assertThat((Map<String, Object>) moveLog.get("after"))
                .containsEntry("attributionMonth", "2026-12");
    }

    @Test
    void attributionCorrectionToAnotherProjectUpdatesBothProjects() {
        ledgerProject(9112, PROJECT_B, NAME_B, BIZ_NICK);
        assertOk(savePeriod(cookie, PROJECT_B, "2026-11", "2026-11-01", "2026-11-30",
                lineOf(200000)));
        String fin = financeSession("exp_fin_cr2");
        String id = createExpense(fin, Map.of(
                "kind", "project", "project", PROJECT, "attributionMonth", "2026-11",
                "occurredOn", "2026-11-15", "amount", "30000", "remark", "待改归属项目费用"));
        assertNov(30000);
        assertThat(ledgerValue("2026-11", PROJECT_B, "otherPayable")).isEqualTo("0.00");

        assertOk(postAs(fin, ATTRIBUTE, Map.of("id", id, "kind", "project",
                "project", PROJECT_B, "attributionMonth", "2026-11", "reason", "项目归属更正")));
        assertThat(ledgerValue("2026-11", PROJECT, "otherPayable")).isEqualTo("0.00");
        assertThat(ledgerValue("2026-11", PROJECT, "projectBalance")).isEqualTo("400000.00");
        assertThat(ledgerValue("2026-11", PROJECT_B, "otherPayable")).isEqualTo("30000.00");
        assertThat(ledgerValue("2026-11", PROJECT_B, "projectPayable")).isEqualTo("30000.00");
        assertThat(ledgerValue("2026-11", PROJECT_B, "projectBalance")).isEqualTo("170000.00");
        Map<String, Object> row = expenseRow(fin, id);
        assertThat(row).containsEntry("project", PROJECT_B);
        Map<String, Object> moveLog =
                ((List<Map<String, Object>>) row.get("logs")).get(1);
        assertThat((Map<String, Object>) moveLog.get("before")).containsEntry("project", PROJECT);
        assertThat((Map<String, Object>) moveLog.get("after")).containsEntry("project", PROJECT_B);
    }

    @Test
    void correctionRefundValidationErrors() {
        String fin = financeSession("exp_fin_cr3");
        String id = createExpense(fin, Map.of(
                "kind", "project", "project", PROJECT, "attributionMonth", "2026-11",
                "occurredOn", "2026-11-15", "amount", "10000"));
        assertThat(code(postAs(fin, CORRECT, Map.of("id", id, "amount", "9000"))))
                .isEqualTo("EXP-0019");
        assertThat(code(postAs(fin, REFUND, Map.of("id", id, "amount", "10001",
                "reason", "超额退款")))).isEqualTo("EXP-0020");
        assertThat(code(postAs(fin, REFUND, Map.of("id", id, "amount", "0",
                "reason", "零额退款")))).isEqualTo("EXP-0018");
        assertThat(code(postAs(fin, ATTRIBUTE, Map.of("id", id, "kind", "project",
                "project", PROJECT, "attributionMonth", "2026-13")))).isEqualTo("EXP-0018");
        assertThat(expenseRow(fin, id)).containsEntry("amount", "10000.00")
                .containsEntry("version", 1);
        assertNov(10000);
    }

    private void assertNov(int other) {
        assertThat(ledgerValue("2026-11", PROJECT, "otherPayable")).isEqualTo(money(other));
        assertThat(ledgerValue("2026-11", PROJECT, "projectPayable"))
                .isEqualTo(money(600000L + other));
        assertThat(ledgerValue("2026-11", PROJECT, "projectBalance"))
                .isEqualTo(money(400000L - other));
    }

    private static String money(long value) {
        return BigDecimal.valueOf(value).setScale(2).toPlainString();
    }
}
