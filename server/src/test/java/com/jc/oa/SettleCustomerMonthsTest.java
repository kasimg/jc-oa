package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.settle.mapping.SettleCustomerPeriodMapping;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 客户结算月份列表读口验收 (docs/任务计划-客户对账改版-2026-12-22.md §3.1 S4/S8 +
 * docs/任务计划-客户结算申请状态列-2026-12-22.md §3.1 S1–S8):
 * GET /api/settleCustomerMonths?project=code 倒序月份/exists/total/updatedAt/applyState;
 * 权限闸与供应商会话。
 */
@SuppressWarnings("unchecked")
class SettleCustomerMonthsTest extends SettleCustomerTestSupport {

    private static final String CODE = "PRJ-CMON-1222";
    private static final String NAME = "月份列表项目";
    private static final String PK1 = pricingKey("9201", "内容审核", "条", "Q-01", "含返工");

    @Test
    void monthsListDescendingWithExistsTotalUpdatedAt() {
        fixtureProject(9102, CODE, NAME);
        LocalDate first = OaTime.today().withDayOfMonth(1);
        jdbc.update("update prj_project set start_on = ?::date where id = ?",
                first.minusMonths(2).toString(), 9102);
        insertCustomerCombo(9102, "内容审核", "条", "标注", "1.5", "Q-01", "含返工");
        String biz = bizCookie();
        saveMonth(biz, month(first, 1), PK1, 1.5, 2);
        Map<String, Object> view = rowsOf(getAs(biz, "/api/settleCustomerMonths?project=" + CODE));
        assertThat(view.keySet()).containsExactly("project", "projectName", "customerTotal",
                "supplierPayable", "pendingTotal", "diff", "customerCycle", "months");
        assertThat(view).containsEntry("project", CODE).containsEntry("projectName", NAME)
                .containsEntry("customerTotal", "3.00").containsEntry("supplierPayable", "0.00")
                .containsEntry("pendingTotal", "0.00").containsEntry("diff", "3.00");
        List<Map<String, Object>> months = (List<Map<String, Object>>) view.get("months");
        assertThat(months).extracting(m -> m.get("month"))
                .containsExactly(month(first, 0), month(first, 1), month(first, 2));
        assertThat(months.get(0).keySet()).containsExactly("month", "exists", "entered", "total",
                "updatedAt", "applyState", "periodCount", "needsVerify", "startOn", "endOn",
                "supplierPayable", "pendingTotal", "diff");
        assertThat(months.get(0)).containsEntry("exists", false).containsEntry("entered", false)
                .containsEntry("total", "0.00").containsEntry("updatedAt", "").containsEntry("applyState", null)
                .containsEntry("periodCount", 0).containsEntry("needsVerify", false)
                .containsEntry("startOn", month(first, 0) + "-01")
                .containsEntry("endOn", YearMonth.parse(month(first, 0)).atEndOfMonth().toString())
                .containsEntry("supplierPayable", "0.00").containsEntry("diff", null);
        assertThat(months.get(1)).containsEntry("exists", true).containsEntry("entered", true)
                .containsEntry("total", "3.00").containsEntry("periodCount", 1)
                .containsEntry("startOn", month(first, 1) + "-01")
                .containsEntry("endOn", month(first, 1) + "-07")
                .containsEntry("supplierPayable", "0.00").containsEntry("diff", "3.00");
        assertThat((String) months.get(1).get("updatedAt"))
                .matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}");
        assertThat(months.get(2)).containsEntry("exists", false).containsEntry("entered", false)
                .containsEntry("total", "0.00").containsEntry("periodCount", 0);
    }

    @Test
    void monthsExposePayableDiffCumulativeAndCyclePreview() {
        seedMonthsProject();
        insertCustomerCombo(9102, "内容审核", "条", "标注", "2", "Q-01", "含返工");
        String biz = bizCookie();
        String m1 = month(OaTime.today().withDayOfMonth(1), 1);
        saveMonth(biz, m1, PK1, 2, 10);
        seedPayableApplies();
        Map<String, Object> view = monthsView(biz);
        assertThat(view).containsEntry("project", CODE).containsEntry("projectName", NAME)
                .containsEntry("customerTotal", "20.00").containsEntry("supplierPayable", "9.00")
                .containsEntry("pendingTotal", "50.00").containsEntry("diff", "11.00");
        assertThat((Map<String, Object>) view.get("customerCycle"))
                .containsEntry("type", "monthly").containsEntry("label", "自然月结")
                .containsEntry("startDay", null);
        List<Map<String, Object>> months = monthsOf(view);
        assertThat(months.get(0)).containsEntry("exists", false).containsEntry("diff", null)
                .containsEntry("supplierPayable", "0.00").containsEntry("pendingTotal", "50.00")
                .containsEntry("applyState", "待商务审批");
        assertThat(months.get(1)).containsEntry("exists", true).containsEntry("total", "20.00")
                .containsEntry("startOn", m1 + "-01").containsEntry("endOn", m1 + "-07")
                .containsEntry("supplierPayable", "9.00").containsEntry("diff", "11.00");
        assertThat(months.get(2)).containsEntry("exists", false).containsEntry("diff", null)
                .containsEntry("supplierPayable", "0.00");
    }

    @Test
    void monthsPeriodFollowsProjectCycleAndKeepsSavedActualDates() {
        seedMonthsProject();
        insertCustomerCombo(9102, "内容审核", "条", "标注", "2", "Q-01", "含返工");
        String biz = bizCookie();
        String m0 = month(OaTime.today().withDayOfMonth(1), 0);
        String m1 = month(OaTime.today().withDayOfMonth(1), 1);
        saveMonth(biz, m1, PK1, 2, 10);
        String saved = postAs(biz, "/api/settle/customer-cycle-save",
                Map.of("project", CODE, "type", "custom", "startDay", 21, "endDay", 20));
        assertThat(code(saved)).isEqualTo("OK");
        Map<String, Object> custom = monthsView(biz);
        assertThat((Map<String, Object>) custom.get("customerCycle"))
                .containsEntry("type", "custom").containsEntry("startDay", 21).containsEntry("endDay", 20);
        List<Map<String, Object>> customMonths = monthsOf(custom);
        String[] preview = SettleCustomerPeriodMapping.cyclePeriod("custom", 21, 20, m0);
        assertThat(customMonths.get(0)).containsEntry("startOn", preview[0]).containsEntry("endOn", preview[1]);
        assertThat(customMonths.get(1)).containsEntry("startOn", m1 + "-01").containsEntry("endOn", m1 + "-07");
        assertThat(code(postAs(biz, "/api/settle/customer-cycle-save",
                Map.of("project", CODE, "type", "manual")))).isEqualTo("OK");
        List<Map<String, Object>> manualMonths = monthsOf(monthsView(biz));
        assertThat(manualMonths.get(0)).containsEntry("startOn", "").containsEntry("endOn", "");
    }

    @Test
    void cyclePeriodPreviewCoversCrossYearLeapMonthAndManual() {
        assertThat(SettleCustomerPeriodMapping.cyclePeriod("custom", 21, 20, "2027-01"))
                .containsExactly("2026-12-21", "2027-01-20");
        assertThat(SettleCustomerPeriodMapping.cyclePeriod("monthly", null, null, "2028-02"))
                .containsExactly("2028-02-01", "2028-02-29");
        assertThat(SettleCustomerPeriodMapping.cyclePeriod("monthly", null, null, "2027-02"))
                .containsExactly("2027-02-01", "2027-02-28");
        assertThat(SettleCustomerPeriodMapping.cyclePeriod("manual", null, null, "2027-01")).isNull();
    }

    private void seedPayableApplies() {
        LocalDate first = OaTime.today().withDayOfMonth(1);
        String m0 = month(first, 0);
        String m1 = month(first, 1);
        String m2 = month(first, 2);
        long settled = insertApply(9311, "SA-2699-101", 9198, "客户结算供应商甲", 9102, m1, 5, 1,
                "镇江嘉创", 3, "99");
        insertLineWithStage(settled, "内容审核", "条", "标注", "10", "1", "10", "1", 80);
        insertApply(9312, "SA-2699-102", 9198, "客户结算供应商甲", 9102, m0, 1, 1,
                "镇江嘉创", 3, "50");
        insertApply(9313, "SA-2699-103", 9198, "客户结算供应商甲", 9102, m2, 0, 1,
                "镇江嘉创", 3, "30");
        long returned = insertApply(9314, "SA-2699-104", 9198, "客户结算供应商甲", 9102, m1, 6, 1,
                "镇江嘉创", 3, "30");
        insertLineWithStage(returned, "内容审核", "条", "标注", "30", "1", "30", "0", 100);
    }

    private Map<String, Object> monthsView(String session) {
        return rowsOf(getAs(session, "/api/settleCustomerMonths?project=" + CODE));
    }

    private static List<Map<String, Object>> monthsOf(Map<String, Object> view) {
        return (List<Map<String, Object>>) view.get("months");
    }

    @Test
    void applyStateFollowsLatestNonDraftBatchByMonth() {
        seedMonthsProject();
        LocalDate first = OaTime.today().withDayOfMonth(1);
        // 当月: 批 A (单号小, 已回退) 与批 B (单号大, 待财务审批) → 取批 B
        insertApply(9311, "SA-2699-001", 9198, "客户结算供应商甲", 9102, month(first, 0), 6, 1,
                "镇江嘉创", 3, "10");
        setBatch(9311, "BT-2699-001");
        insertApply(9312, "SA-2699-009", 9198, "客户结算供应商甲", 9102, month(first, 0), 4, 1,
                "镇江嘉创", 3, "20");
        setBatch(9312, "BT-2699-002");
        insertApply(9313, "SA-2699-010", 9199, "客户结算供应商乙", 9102, month(first, 0), 4, 1,
                "镇江嘉创", 3, "30");
        setBatch(9313, "BT-2699-002");
        // 上月已结算; 上上月待商务审批 (跨月独立)
        insertApply(9314, "SA-2699-003", 9198, "客户结算供应商甲", 9102, month(first, 1), 5, 1,
                "镇江嘉创", 3, "40");
        insertApply(9315, "SA-2699-004", 9198, "客户结算供应商甲", 9102, month(first, 2), 1, 1,
                "镇江嘉创", 3, "50");
        Map<String, Object> view = rowsOf(getAs(bizCookie(),
                "/api/settleCustomerMonths?project=" + CODE));
        List<Map<String, Object>> months = (List<Map<String, Object>>) view.get("months");
        assertThat(months).extracting(m -> m.get("applyState"))
                .containsExactly("待财务审批", "已结算", "待商务审批");
    }

    @Test
    void applyStateNullForDraftOnlyAndEmptyForInconsistentBatch() {
        seedMonthsProject();
        LocalDate first = OaTime.today().withDayOfMonth(1);
        // 当月仅草稿 → null
        insertApply(9311, "SA-2699-001", 9198, "客户结算供应商甲", 9102, month(first, 0), 0, 1,
                "镇江嘉创", 3, "10");
        setBatch(9311, "BT-2699-001");
        // 上月历史分叉批两行状态不一致 → ""
        insertApply(9312, "SA-2699-002", 9198, "客户结算供应商甲", 9102, month(first, 1), 1, 1,
                "镇江嘉创", 3, "20");
        setBatch(9312, "BT-2699-002");
        insertApply(9313, "SA-2699-003", 9199, "客户结算供应商乙", 9102, month(first, 1), 3, 1,
                "镇江嘉创", 3, "30");
        setBatch(9313, "BT-2699-002");
        Map<String, Object> view = rowsOf(getAs(bizCookie(),
                "/api/settleCustomerMonths?project=" + CODE));
        List<Map<String, Object>> months = (List<Map<String, Object>>) view.get("months");
        assertThat(months).extracting(m -> m.get("applyState")).containsExactly(null, "", null);
        assertThat(months.get(0)).containsEntry("applyState", null);
        assertThat(months.get(1)).containsEntry("applyState", "");
    }

    /** 项目桩: start_on = 当月前 2 月 1 日 (3 个月范围) + 两供应商 */
    private void seedMonthsProject() {
        insertSup(9198, "客户结算供应商甲", "联系人甲", "4402****9198");
        insertSecondSup(9199, "客户结算供应商乙", "联系人乙", "4402****9199");
        fixtureProject(9102, CODE, NAME);
        LocalDate first = OaTime.today().withDayOfMonth(1);
        jdbc.update("update prj_project set start_on = ?::date where id = ?",
                first.minusMonths(2).toString(), 9102);
    }

    @Test
    void storedMonthBeforeStartMonthIsIncluded() {
        fixtureProject(9102, CODE, NAME);
        LocalDate first = OaTime.today().withDayOfMonth(1);
        jdbc.update("update prj_project set start_on = ?::date where id = ?",
                first.minusMonths(1).toString(), 9102);
        insertCustomerCombo(9102, "内容审核", "条", "标注", "2", "Q-01", "含返工");
        String biz = bizCookie();
        saveMonth(biz, month(first, 2), PK1, 2, 1);
        Map<String, Object> view = rowsOf(getAs(biz, "/api/settleCustomerMonths?project=" + CODE));
        List<Map<String, Object>> months = (List<Map<String, Object>>) view.get("months");
        assertThat(months).extracting(m -> m.get("month"))
                .containsExactly(month(first, 0), month(first, 1), month(first, 2));
        assertThat(months.get(0)).containsEntry("exists", false);
        assertThat(months.get(1)).containsEntry("exists", false);
        assertThat(months.get(2)).containsEntry("exists", true).containsEntry("total", "2.00");
    }

    @Test
    void monthsReadRequiresBizViewerAndSupplierGetsNoRows() {
        insertSup(9198, "客户结算供应商甲", "联系人甲", "4402****9198");
        fixtureProject(9102, CODE, NAME);
        String path = "/api/settleCustomerMonths?project=" + CODE;
        String biz = bizCookie();
        assertThat(code(getAs(cookie, path))).isEqualTo("OK");
        assertThat(code(getAs(biz, path))).isEqualTo("OK");
        assertThat(code(getAs(pmCookie(), path))).isEqualTo("STL-0041");
        assertThat(code(getAs(employeeCookie(), path))).isEqualTo("STL-0041");
        String supplier = supplierCookie(9198);
        String body = getAs(supplier, path);
        assertThat(code(body)).isEqualTo("OK");
        assertThat(JsonPath.parse(body).read("$.data.rows", Object.class)).isNull();
    }

    private static String month(LocalDate first, int minusMonths) {
        return first.minusMonths(minusMonths).format(OaTime.MONTH);
    }

    private void saveMonth(String biz, String month, String pricingKey, double ar, double qty) {
        String body = postAs(biz, "/api/settle/customer-save", Map.of("project", CODE,
                "month", month, "startOn", month + "-01", "endOn", month + "-07",
                "lines", List.of(Map.of("pricingKey", pricingKey, "ar", ar, "qty", qty))));
        assertThat(code(body)).isEqualTo("OK");
    }
}
