package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 项目全期预估与经营核算权限/字段脱敏验收 (ticket 07):
 * 项目经理按项目并集裁行且看不到客户收入预估/隐藏利润 (收入侧字段整键不发), 支出侧沿用对账台账
 * 执行侧可见口径; 财务/商务见全量; 供应商整键不发; 无 projectForecast.edit 点不能写;
 * 业务时间线对非金额角色裁掉 project_accounting 变更历史.
 */
@SuppressWarnings("unchecked")
@Tag("data-safety")
class ProjectForecastPermissionTest extends ProjectForecastTestSupport {

    private static final String PROJECT_A = "PRJ-FC-PERM-A";
    private static final String PROJECT_B = "PRJ-FC-PERM-B";

    @BeforeEach
    void seedBase() {
        insertSup(9101, "核算权限供应商", "张三", "4402****9101");
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        ledgerProjectAs(9111, PROJECT_A, "核算权限项目甲", PM_NICK, BIZ_NICK, "1", null, null);
        ledgerProjectAs(9112, PROJECT_B, "核算权限项目乙", "别家PM", "别人商务", "1", null, null);
    }

    @Test
    void pmMaskedToCostSideAndScopedWhileFinanceSeesRevenueAndSupplierDenied() {
        seedFacts();
        String pm = baseSession("fc_perm_pm", PM_NICK, "pm", "[\"act:project.tab.pm\"]", 5);
        String fin = baseSession("fc_perm_fin", "核算权限财务", "finance", "[\"act:project.tab.all\"]", 1);
        String biz = bizCookie();
        String sup = supplierCookie(9101);
        assertPmMaskedAndScoped(pm);
        assertFinanceAndBizFull(pm, fin, biz);
        String supRaw = forecastRaw(sup, "?project=" + PROJECT_A);
        assertThat(supRaw).contains("\"code\":\"OK\"").contains("\"rows\":null")
                .doesNotContain("13700.00", PROJECT_A);
    }

    private void assertPmMaskedAndScoped(String pm) {
        String pmRaw = forecastRaw(pm, "");
        List<Map<String, Object>> pmRows = JsonPathRows.of(pmRaw);
        assertThat(pmRows).extracting(r -> r.get("project")).containsExactly(PROJECT_A);
        Map<String, Object> pmRow = pmRows.get(0);
        assertThat(pmRow.keySet()).doesNotContain("revenueOriginalAmount", "revenueOriginalBasis",
                "revenueConfirmedAmount", "revenueRemainingAmount", "revenueRemainingBasis",
                "revenueLatestAmount", "revenueDeviationAmount", "revenueAdjustments",
                "expectedBalanceAmount", "confirmedBalanceAmount", "resultState", "resultStateText");
        assertThat(pmRow).containsEntry("accountingState", "running")
                .containsEntry("accountingStateText", "执行中")
                .containsEntry("supplierCostAmount", "6100.00")
                .containsEntry("expenseConfirmedAmount", "6100.00")
                .containsEntry("expenseOriginalAmount", "50000.00")
                .containsEntry("expenseRemainingAmount", "15000.00")
                .containsEntry("expenseLatestAmount", "21100.00")
                .containsEntry("expenseDeviationAmount", "-28900.00")
                .containsEntry("supplierCostConfirmed", true);
        assertThat(pmRaw).doesNotContain("13700.00", "100000.00", "35000.00", "48700.00",
                "-51300.00", "27600.00");
        List<String> pmHidden = com.jayway.jsonpath.JsonPath.parse(pmRaw)
                .read("$.data.hiddenColumns.projectForecast");
        assertThat(pmHidden).contains("revenueOriginalAmount", "revenueConfirmedAmount",
                "revenueRemainingAmount", "revenueLatestAmount", "revenueDeviationAmount",
                "revenueAdjustments", "expectedBalanceAmount", "confirmedBalanceAmount",
                "resultState", "resultStateText");
        assertThat(forecastRowsOf(pm, "?project=" + PROJECT_B)).isEmpty();
    }

    private void assertFinanceAndBizFull(String pm, String fin, String biz) {
        for (String session : List.of(fin, biz)) {
            Map<String, Object> row = forecastRow(session, PROJECT_A);
            assertThat(row).containsEntry("revenueOriginalAmount", "100000.00")
                    .containsEntry("revenueConfirmedAmount", "13700.00")
                    .containsEntry("revenueRemainingAmount", "35000.00")
                    .containsEntry("revenueLatestAmount", "48700.00")
                    .containsEntry("revenueDeviationAmount", "-51300.00")
                    .containsEntry("expectedBalanceAmount", "27600.00")
                    .containsEntry("resultState", "pending")
                    .containsEntry("expenseConfirmedComplete", false);
        }
    }

    @Test
    void writerNeedsPointAndTimelineHidesAccountingFromNonMoneyRole() {
        seedFacts();
        assertOk(setOriginal(PROJECT_B, "revenue", "200000", "第二个项目预算"));
        String pm = baseSession("fc_perm_pm2", PM_NICK, "pm", "[\"act:project.tab.pm\"]", 5);
        String nopoint = baseSession("fc_perm_fin_nop", "无点财务", "finance", "[]", 1);
        assertThat(postStatus(nopoint, ORIGINAL, Map.of("project", PROJECT_B, "kind", "expense",
                "amount", "100", "basis", "无点尝试"))).isEqualTo(403);
        assertThat(forecastRow(editorSession(), PROJECT_B)).containsEntry("expenseOriginalKnown", false);

        // 时间线: 非金额角色 PM 看不到 project_accounting 敏感侧; 财务/管理员可见
        String adminTimeline = getAs(cookie, "/api/bizTimeline?project=" + PROJECT_A
                + "&docType=project_accounting");
        assertThat(adminTimeline).contains("project_accounting", "原始预估收入");
        String pmTimeline = getAs(pm, "/api/bizTimeline?project=" + PROJECT_A
                + "&docType=project_accounting");
        assertThat(code(pmTimeline)).isEqualTo("OK");
        assertThat(pmTimeline).doesNotContain("project_accounting", "100000.00", "13700.00");
    }

    private void seedFacts() {
        assertOk(savePeriod(bizCookie(), PROJECT_A, "2026-11", "2026-11-01", "2026-11-30",
                lineOf(13700)));
        insertApply(9301, "SA-2611-PERM", 9101, "核算权限供应商", 9111, "2026-11", 5, 1,
                "镇江嘉创", 3, "6100");
        insertLine(9301, "语音转写", "条", "1", "6100", "6100", "0");
        assertOk(setOriginal(PROJECT_A, "revenue", "100000", "合同预算"));
        assertOk(setOriginal(PROJECT_A, "expense", "50000", "成本测算"));
        assertOk(adjustRemaining(PROJECT_A, "revenue", "35000", "剩余预计"));
        assertOk(adjustRemaining(PROJECT_A, "expense", "15000", "剩余成本"));
    }

    /** JsonPath rows 读取 (空值安全) */
    private static final class JsonPathRows {
        private JsonPathRows() {
        }

        static List<Map<String, Object>> of(String body) {
            Object rows = com.jayway.jsonpath.JsonPath.parse(body).read("$.data.rows");
            return rows == null ? List.of() : (List<Map<String, Object>>) rows;
        }
    }
}
