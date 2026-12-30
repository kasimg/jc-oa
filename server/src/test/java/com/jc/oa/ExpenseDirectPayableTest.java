package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 财务直接登记项目专项费用 (ticket 05):
 * 确认项目+费用归属月+金额后立即计入该项目的其他应付, 项目应付与项目结余同步更新;
 * 非财务/无成本维护点角色不能登记; 待归属/公共费用不入项目台账。
 */
@SuppressWarnings("unchecked")
class ExpenseDirectPayableTest extends ExpenseTestSupport {

    private static final String PROJECT = "PRJ-EXP";
    private static final String NAME = "直接费用项目";

    @BeforeEach
    void seedLedgerBase() {
        insertSup(9101, "费用供应商甲", "张三", "4402****9101");
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        ledgerProject(9111, PROJECT, NAME, BIZ_NICK);
        assertOk(savePeriod(cookie, PROJECT, "2026-11", "2026-11-01", "2026-11-30",
                lineOf(1000000)));
        insertApply(9301, "SA-2611-EXP", 9101, "费用供应商甲", 9111, "2026-11", 5, 1,
                "镇江嘉创", 3, "600000");
        insertLine(9301, "语音转写", "条", "1", "600000", "600000", "0");
    }

    @Test
    void financeRegistersProjectExpenseAndCountsImmediatelyInOtherPayable() {
        String fin = financeSession("exp_fin_01");
        String id = createExpense(fin, Map.of(
                "kind", "project", "project", PROJECT, "attributionMonth", "2026-11",
                "occurredOn", "2026-11-15", "amount", "50000", "category", "设备采购",
                "payee", "设备供应商", "remark", "采购标注服务器"));
        assertThat(id).startsWith("FY");

        Map<String, Object> row = expenseRow(fin, id);
        assertThat(row).containsEntry("kind", "项目专项费用")
                .containsEntry("kindCode", "project")
                .containsEntry("project", PROJECT)
                .containsEntry("attributionMonth", "2026-11")
                .containsEntry("occurredOn", "2026-11-15")
                .containsEntry("amount", "50000.00")
                .containsEntry("category", "设备采购")
                .containsEntry("payee", "设备供应商")
                .containsEntry("remark", "采购标注服务器")
                .containsEntry("version", 1);
        List<Map<String, Object>> logs = (List<Map<String, Object>>) row.get("logs");
        assertThat(logs).hasSize(1);
        assertThat(logs.get(0)).containsEntry("action", "CREATE");

        assertNov(50000);
        assertSummaries(50000);
    }

    @Test
    void nonFinanceCannotRegisterAndBadInputIsRejected() {
        String fin = financeSession("exp_fin_02");
        String pm = baseSession("exp_pm_02", PM_NICK, "pm", "[]", 5);
        assertThat(postStatus(pm, SAVE, Map.of(
                "kind", "project", "project", PROJECT, "attributionMonth", "2026-11",
                "occurredOn", "2026-11-15", "amount", "100"))).isEqualTo(403);
        assertThat(expenseRows(fin, "")).isEmpty();
        assertNov(0);

        String missingProject = postAs(fin, SAVE, Map.of(
                "kind", "project", "attributionMonth", "2026-11", "amount", "100"));
        assertThat(code(missingProject)).isEqualTo("EXP-0018");
        String zeroAmount = postAs(fin, SAVE, Map.of(
                "kind", "project", "project", PROJECT, "attributionMonth", "2026-11",
                "amount", "0"));
        assertThat(code(zeroAmount)).isEqualTo("EXP-0018");
        assertThat(expenseRows(fin, "")).isEmpty();
    }

    /** 11 月台账: 应收 100 万 / 供应商应付 60 万, 其他应付随参数变; 两侧差额恒 40 万, 结余扣其他应付 */
    private void assertNov(int other) {
        String otherText = money(other);
        String payableText = money(600000L + other);
        String balanceText = money(400000L - other);
        Map<String, Object> nov = ledgerRow(cookie, "?month=2026-11", PROJECT, "2026-11");
        assertThat(nov).containsEntry("projectReceivable", "1000000.00")
                .containsEntry("supplierPayable", "600000.00")
                .containsEntry("otherPayable", otherText).containsEntry("projectPayable", payableText)
                .containsEntry("dualDiff", "400000.00").containsEntry("projectBalance", balanceText);
    }

    private void assertSummaries(int other) {
        String otherText = money(other);
        String payableText = money(600000L + other);
        String balanceText = money(400000L - other);
        Map<String, Object> biz = rowsOf(getAs(cookie,
                "/api/settleBizSummary?project=" + PROJECT + "&month=2026-11"));
        assertThat(biz).containsEntry("receivable", "1000000.00")
                .containsEntry("supplierPayable", "600000.00")
                .containsEntry("otherPayable", otherText).containsEntry("payable", payableText)
                .containsEntry("dualDiff", "400000.00").containsEntry("balance", balanceText);
        Map<String, Object> pm = rowsOf(getAs(cookie,
                "/api/settleProjectSummary?project=" + PROJECT + "&month=2026-11"));
        assertThat(pm).containsEntry("supplierPayable", "600000.00")
                .containsEntry("otherPayable", otherText).containsEntry("payable", payableText);
    }

    private static String money(long value) {
        return java.math.BigDecimal.valueOf(value).setScale(2).toPlainString();
    }
}
