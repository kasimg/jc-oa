package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 待归属费用与公司公共费用 (ticket 05):
 * 待归属先独立列示, 确认承担方后转入指定项目仅影响该项目其他应付/结余, 或转为公司公共费用不进任何项目;
 * 公司公共费用独立列示、不分摊; 实际收付按真实日期进入现金流 (无单据挂载)。
 */
@SuppressWarnings("unchecked")
class ExpensePendingPublicTest extends ExpenseTestSupport {

    private static final String PROJECT = "PRJ-EXP-PP";
    private static final String NAME = "待归属公共项目";

    @BeforeEach
    void seedLedgerBase() {
        insertSup(9101, "费用供应商甲", "张三", "4402****9101");
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        ledgerProject(9111, PROJECT, NAME, BIZ_NICK);
        assertOk(savePeriod(cookie, PROJECT, "2026-11", "2026-11-01", "2026-11-30",
                lineOf(1000000)));
        insertApply(9301, "SA-2611-PP", 9101, "费用供应商甲", 9111, "2026-11", 5, 1,
                "镇江嘉创", 3, "600000");
        insertLine(9301, "语音转写", "条", "1", "600000", "600000", "0");
    }

    @Test
    void pendingExpenseMovesToProjectAffectsOnlyTargetProjectAndKeepsFlow() {
        String fin = financeSession("exp_fin_pp1");
        String pendingId = createExpense(fin, Map.of(
                "kind", "pending", "attributionMonth", "2026-11", "occurredOn", "2026-11-20",
                "amount", "8000", "category", "差旅", "remark", "归属待确认差旅费"));
        assertThat(expenseRow(fin, pendingId)).containsEntry("kind", "待归属费用")
                .containsEntry("kindCode", "pending").containsEntry("project", "");
        assertThat(ledgerValue("2026-11", PROJECT, "otherPayable")).isEqualTo("0.00");
        // 待归属费用按 kind 独立列示
        assertThat(expenseRows(fin, "?kind=pending")).extracting(r -> r.get("id"))
                .containsExactly(pendingId);

        String moved = postAs(fin, ATTRIBUTE, Map.of("id", pendingId, "kind", "project",
                "project", PROJECT, "attributionMonth", "2026-11", "reason", "确认由本项目承担"));
        assertOk(moved);
        Map<String, Object> row = expenseRow(fin, pendingId);
        assertThat(row).containsEntry("kind", "项目专项费用").containsEntry("kindCode", "project")
                .containsEntry("project", PROJECT).containsEntry("attributionMonth", "2026-11");
        assertThat(ledgerValue("2026-11", PROJECT, "otherPayable")).isEqualTo("8000.00");
        assertThat(ledgerValue("2026-11", PROJECT, "projectPayable")).isEqualTo("608000.00");
        assertThat(ledgerValue("2026-11", PROJECT, "projectBalance")).isEqualTo("392000.00");
        List<Map<String, Object>> logs = (List<Map<String, Object>>) row.get("logs");
        assertThat(logs).hasSize(2);
        Map<String, Object> moveLog = logs.get(1);
        assertThat(moveLog).containsEntry("action", "ATTRIBUTE")
                .containsEntry("reason", "确认由本项目承担");
        assertThat((Map<String, Object>) moveLog.get("before"))
                .containsEntry("kind", "pending").containsEntry("project", "");
        assertThat((Map<String, Object>) moveLog.get("after"))
                .containsEntry("kind", "project").containsEntry("project", PROJECT);
    }

    @Test
    void pendingExpenseConvertedToPublicStaysOutOfProjectsAndKeepsFlow() {
        String fin = financeSession("exp_fin_pp3");
        String toPublic = createExpense(fin, Map.of(
                "kind", "pending", "attributionMonth", "2026-11", "occurredOn", "2026-11-21",
                "amount", "3000", "remark", "总部行政采购"));
        assertOk(postAs(fin, ATTRIBUTE, Map.of("id", toPublic, "kind", "public",
                "reason", "核实为总部公共支出")));
        Map<String, Object> pubRow = expenseRow(fin, toPublic);
        assertThat(pubRow).containsEntry("kind", "公司公共费用").containsEntry("kindCode", "public")
                .containsEntry("project", "");
        assertThat(ledgerValue("2026-11", PROJECT, "otherPayable")).isEqualTo("0.00");
        List<Map<String, Object>> pubLogs = (List<Map<String, Object>>) pubRow.get("logs");
        assertThat(pubLogs).hasSize(2);
        assertThat((Map<String, Object>) pubLogs.get(1).get("after"))
                .containsEntry("kind", "public").containsEntry("project", "");
    }

    @Test
    void publicExpenseIsIndependentAndActualPaymentHitsCashOnRealDate() {
        String fin = financeSession("exp_fin_pp2");
        String pubId = createExpense(fin, Map.of(
                "kind", "public", "attributionMonth", "2026-12", "occurredOn", "2026-12-03",
                "amount", "2000", "category", "行政办公", "remark", "总部办公用品",
                "paidOn", "2026-12-05", "paidAmount", "2000"));
        assertThat(expenseRow(fin, pubId)).containsEntry("kind", "公司公共费用")
                .containsEntry("project", "").containsEntry("paidOn", "2026-12-05")
                .containsEntry("paidAmount", "2000.00");
        // 公司公共费用独立列示, 不进项目其他应付
        assertThat(expenseRows(fin, "?kind=public")).extracting(r -> r.get("id")).contains(pubId);
        assertThat(ledgerValue("2026-11", PROJECT, "otherPayable")).isEqualTo("0.00");

        // 实际收付按真实日期进入现金流 (非项目行, proj 为空)
        List<Map<String, Object>> cash = cashRows(fin);
        assertThat(cash).anySatisfy(r -> assertThat(r).containsEntry("date", "2026-12-05")
                .containsEntry("amount", 2000).containsEntry("proj", "").containsEntry("src", "单据挂载"));

        // 待归属费用确有现金流时保留实际收付记录; 之后补记收付日期同样落真实日期
        String pendingId = createExpense(fin, Map.of(
                "kind", "pending", "attributionMonth", "2026-12", "occurredOn", "2026-12-04",
                "amount", "1500", "remark", "归属未定押金"));
        assertOk(postAs(fin, PAY, Map.of("id", pendingId, "paidOn", "2026-12-09",
                "paidAmount", "1500", "reason", "实际付款")));
        assertThat(expenseRow(fin, pendingId)).containsEntry("paidOn", "2026-12-09")
                .containsEntry("paidAmount", "1500.00");
        assertThat(cashRows(fin)).anySatisfy(r -> assertThat(r).containsEntry("date", "2026-12-09")
                .containsEntry("amount", 1500).containsEntry("proj", "").containsEntry("src", "单据挂载"));
    }
}
