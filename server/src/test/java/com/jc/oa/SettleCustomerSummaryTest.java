package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 结算聚合读口验收 (§3.1 服务端行): 商务树 (客户环节→执行环节, 供应商有效金额含 coef/bonus,
 * 同项目同月多供应商合并, 草稿/已回退/他月/他项目剔除, 未归类组) 与 PM 同构无客户字段;
 * 未录客户结算时客户金额/差额恒 null、未归类组「未归类」、已录但无行即 0。
 */
@SuppressWarnings("unchecked")
class SettleCustomerSummaryTest extends SettleCustomerTestSupport {

    private static final String CODE = "PRJ-SUM-1218";
    private static final String NAME = "聚合验收项目";
    private static final String BIZ_URL = "/api/settleBizSummary?project=" + CODE + "&month=2026-12";

    private long comboA;
    private long comboB;

    @Test
    void bizSummaryGroupsInStageOrderWithUnclassifiedLast() {
        seedBase();
        String biz = bizCookie();
        saveDec(biz);
        Map<String, Object> view = rowsOf(getAs(biz, BIZ_URL));
        assertThat(view.keySet()).containsExactly("project", "projectName", "month", "supplierTotal",
                "groups", "customerEntered", "customerTotal", "diff", "supplierPayable",
                "pendingTotal", "otherPayable", "payable", "receivable", "dualDiff", "balance");
        assertThat(view).containsEntry("project", CODE).containsEntry("projectName", NAME)
                .containsEntry("supplierTotal", "9.00").containsEntry("customerEntered", true)
                .containsEntry("customerTotal", "20.50").containsEntry("diff", "11.50")
                .containsEntry("supplierPayable", "9.00").containsEntry("pendingTotal", "16.50")
                .containsEntry("otherPayable", "0.00").containsEntry("payable", "9.00")
                .containsEntry("receivable", "20.50").containsEntry("dualDiff", "11.50")
                .containsEntry("balance", "11.50");
        List<Map<String, Object>> groups = (List<Map<String, Object>>) view.get("groups");
        assertThat(groups).hasSize(2);
        assertThat(groups).extracting(g -> g.get("customerStageId") + "|" + g.get("customerStageName")
                + "|" + g.get("supplierAmount") + "|" + g.get("customerAmount") + "|" + g.get("diff")
                + "|" + g.get("pendingAmount"))
                .containsExactly("9201|标注+质检|9.00|20.50|11.50|11.50", "|未归类|0.00|0.00|0.00|5.00");
        assertThat(groups.get(0).keySet()).containsExactly("customerStageId", "customerStageName",
                "supplierAmount", "customerAmount", "diff", "stages", "pendingAmount");
        assertThat(groupStages(groups, 0)).extracting(s -> s.get("stage")).containsExactly("标注", "质检");
    }

    @Test
    void supplierSideMergesApplicationsAndAppliesCoefAndBonus() {
        seedBase();
        String biz = bizCookie();
        saveDec(biz);
        List<Map<String, Object>> groups = (List<Map<String, Object>>) rowsOf(getAs(biz, BIZ_URL)).get("groups");
        Map<String, Object> stage = groupStages(groups, 0).get(0);
        assertThat(stage.keySet()).containsExactly("stage", "supplierAmount", "customerAmount", "diff",
                "supplierLines", "customerLines", "pendingAmount", "sourceId", "sourceLabel");
        assertThat(stage).containsEntry("stage", "标注").containsEntry("supplierAmount", "7.00")
                .containsEntry("customerAmount", "20.00").containsEntry("diff", "13.00")
                .containsEntry("pendingAmount", "11.50");
        List<Map<String, Object>> lines = (List<Map<String, Object>>) stage.get("supplierLines");
        assertThat(lines).hasSize(1);
        assertThat(lines.get(0).keySet()).containsExactly("sup", "supplierName", "applyCode", "type",
                "unit", "qty", "price", "amount");
        assertThat(lines.get(0)).containsEntry("sup", "S-9198").containsEntry("supplierName", "客户结算供应商甲")
                .containsEntry("applyCode", "SA-2612-001").containsEntry("type", "内容审核")
                .containsEntry("unit", "条").containsEntry("qty", "10").containsEntry("price", "1")
                .containsEntry("amount", "7.00");
        Map<String, Object> loose = groups.get(1);
        assertThat(loose).containsEntry("customerStageId", "").containsEntry("customerStageName", "未归类")
                .containsEntry("supplierAmount", "0.00").containsEntry("customerAmount", "0.00")
                .containsEntry("diff", "0.00").containsEntry("pendingAmount", "5.00");
        List<Map<String, Object>> looseStages = (List<Map<String, Object>>) loose.get("stages");
        assertThat(looseStages).extracting(s -> s.get("stage")).containsExactly("外呼");
        assertThat((List<Object>) looseStages.get(0).get("customerLines")).isEmpty();
        assertThat((List<Map<String, Object>>) looseStages.get(0).get("supplierLines")).isEmpty();
        assertThat(looseStages.get(0)).containsEntry("pendingAmount", "5.00");
    }

    @Test
    void customerSideLinesAndAmountsZeroWhenEnteredButNoLine() {
        seedBase();
        String biz = bizCookie();
        saveDec(biz);
        List<Map<String, Object>> groups = (List<Map<String, Object>>) rowsOf(getAs(biz, BIZ_URL)).get("groups");
        List<Map<String, Object>> stages = groupStages(groups, 0);
        assertThat(stages.get(1)).containsEntry("stage", "质检").containsEntry("supplierAmount", "2.00")
                .containsEntry("customerAmount", "0.50").containsEntry("diff", "-1.50");
        List<Map<String, Object>> qcLines = (List<Map<String, Object>>) stages.get(1).get("customerLines");
        assertThat(qcLines).hasSize(1);
        assertThat(qcLines.get(0).keySet()).containsExactly("type", "unit", "qty", "ar", "amount", "remark");
        assertThat(qcLines.get(0)).containsEntry("type", "内容审核").containsEntry("unit", "条")
                .containsEntry("qty", "1").containsEntry("ar", "0.5").containsEntry("amount", "0.50")
                .containsEntry("remark", "");
        List<Map<String, Object>> aLines = (List<Map<String, Object>>) stages.get(0).get("customerLines");
        assertThat(aLines.get(0)).containsEntry("qty", "10").containsEntry("ar", "2")
                .containsEntry("amount", "20.00").containsEntry("remark", "客户备注");
        Map<String, Object> looseStage = groupStages(groups, 1).get(0);
        assertThat(looseStage).containsEntry("stage", "外呼").containsEntry("supplierAmount", "0.00")
                .containsEntry("customerAmount", "0.00").containsEntry("diff", "0.00")
                .containsEntry("pendingAmount", "5.00");
        assertThat((List<Object>) looseStage.get("customerLines")).isEmpty();
    }

    @Test
    void pmSummaryOmitsCustomerFieldsAndMatchesSupplierTree() {
        seedBase();
        String biz = bizCookie();
        saveDec(biz);
        String body = getAs(pmCookie(), "/api/settleProjectSummary?project=" + CODE + "&month=2026-12");
        assertThat(code(body)).isEqualTo("OK");
        assertThat(body).doesNotContain("customerEntered", "customerTotal", "customerAmount", "diff",
                "customerLines");
        Map<String, Object> pm = rowsOf(body);
        assertThat(pm.keySet()).containsExactly("project", "projectName", "month", "supplierTotal", "groups",
                "supplierPayable", "pendingTotal", "otherPayable", "payable");
        assertThat(pm).containsEntry("supplierTotal", "9.00").containsEntry("supplierPayable", "9.00")
                .containsEntry("pendingTotal", "16.50").containsEntry("otherPayable", "0.00")
                .containsEntry("payable", "9.00");
        List<Map<String, Object>> pmGroups = (List<Map<String, Object>>) pm.get("groups");
        List<Map<String, Object>> bizGroups =
                (List<Map<String, Object>>) rowsOf(getAs(biz, BIZ_URL)).get("groups");
        assertSameSupplierTree(pmGroups, bizGroups);
    }

    @Test
    void unenteredMonthKeepsCustomerAmountsAndDiffNull() {
        seedBase();
        String biz = bizCookie();
        Map<String, Object> view = rowsOf(
                getAs(biz, "/api/settleBizSummary?project=" + CODE + "&month=2026-11"));
        assertThat(view).containsEntry("supplierTotal", "0.00").containsEntry("customerEntered", false)
                .containsEntry("pendingTotal", "100.00").containsEntry("supplierPayable", "0.00")
                .containsEntry("otherPayable", "0.00").containsEntry("payable", "0.00")
                .containsEntry("receivable", null).containsEntry("dualDiff", null)
                .containsEntry("balance", null);
        assertThat(view.get("customerTotal")).isNull();
        assertThat(view.get("diff")).isNull();
        List<Map<String, Object>> groups = (List<Map<String, Object>>) view.get("groups");
        assertThat(groups).hasSize(1);
        Map<String, Object> group = groups.get(0);
        assertThat(group).containsEntry("customerStageId", "9201").containsEntry("supplierAmount", "0.00")
                .containsEntry("pendingAmount", "100.00");
        assertThat(group.get("customerAmount")).isNull();
        assertThat(group.get("diff")).isNull();
        Map<String, Object> stage = groupStages(groups, 0).get(0);
        assertThat(stage).containsEntry("stage", "标注").containsEntry("supplierAmount", "0.00")
                .containsEntry("pendingAmount", "100.00");
        assertThat(stage.get("customerAmount")).isNull();
        assertThat(stage.get("diff")).isNull();
        assertThat((List<Object>) stage.get("customerLines")).isEmpty();
    }

    @Test
    void pmSummaryMatchesBizTreeEvenForCustomerOnlyStage() {
        seedBase();
        insertCustomerCombo(9102, "语音采集", "小时", "采集", "2", null, "夜间");
        String biz = bizCookie();
        assertThat(code(postAs(biz, "/api/settle/customer-save", Map.of("project", CODE,
                "month", "2026-12", "startOn", "2026-12-01", "endOn", "2026-12-07", "lines", List.of(
                        Map.of("pricingKey", pricingKey("9201", "内容审核", "条", "Q-01", "含返工"),
                                "ar", 2, "qty", 10),
                        Map.of("pricingKey", pricingKey("9202", "语音采集", "小时", "", "夜间"),
                                "qty", 0)))))).isEqualTo("OK");
        List<Map<String, Object>> bizGroups =
                (List<Map<String, Object>>) rowsOf(getAs(biz, BIZ_URL)).get("groups");
        List<Map<String, Object>> pmGroups = (List<Map<String, Object>>) rowsOf(
                getAs(pmCookie(), "/api/settleProjectSummary?project=" + CODE + "&month=2026-12")).get("groups");
        assertThat(bizGroups).hasSize(3);
        assertSameSupplierTree(pmGroups, bizGroups);
        assertThat(pmGroups.get(1)).containsEntry("customerStageId", "9202")
                .containsEntry("customerStageName", "采集").containsEntry("supplierAmount", "0.00");
    }

    // ---------- 夹具与断言帮手 ----------

    private void seedBase() {
        insertSup(9198, "客户结算供应商甲", "联系人甲", "4402****9198");
        insertSecondSup(9199, "客户结算供应商乙", "联系人乙", "4402****9199");
        fixtureProject(9102, CODE, NAME);
        comboA = insertCustomerCombo(9102, "内容审核", "条", "标注", "1.5", "Q-01", "含返工");
        comboB = insertCustomerCombo(9102, "内容审核", "条", "质检", null, null, null);
        seedApplies();
    }

    private void seedApplies() {
        insertApply(9301, "SA-2612-001", 9198, "客户结算供应商甲", 9102, "2026-12", 5, 1, "镇江嘉创", 3, "22");
        insertLineWithStage(9301, "内容审核", "条", "标注", "10", "1", "10", "2", 50);
        insertLineWithStage(9301, "内容审核", "条", "质检", "4", "0.5", "2", "0", 100);
        insertApply(9302, "SA-2612-002", 9199, "客户结算供应商乙", 9102, "2026-12", 1, 1, "镇江嘉创", 3, "26.5");
        insertLineWithStage(9302, "语音", "条", "标注", "5", "2", "10", "1.5", null);
        insertLineWithStage(9302, "外呼", "条", "外呼", "1", "5", "5", "0", null);
        insertApply(9303, "SA-2612-003", 9198, "客户结算供应商甲", 9102, "2026-12", 0, 1, "镇江嘉创", 3, "100");
        insertLineWithStage(9303, "内容审核", "条", "标注", "1", "100", "100", "0", null);
        insertApply(9304, "SA-2612-004", 9198, "客户结算供应商甲", 9102, "2026-12", 6, 1, "镇江嘉创", 3, "200");
        insertLineWithStage(9304, "内容审核", "条", "标注", "1", "200", "200", "0", null);
        insertApply(9305, "SA-2611-005", 9198, "客户结算供应商甲", 9102, "2026-11", 1, 1, "镇江嘉创", 3, "100");
        insertLineWithStage(9305, "内容审核", "条", "标注", "1", "100", "100", "0", null);
        insertApply(9306, "SA-2612-006", 9198, "客户结算供应商甲", 9103, "2026-12", 1, 1, "镇江嘉创", 3, "200");
        insertLineWithStage(9306, "内容审核", "条", "标注", "1", "200", "200", "0", null);
    }

    private void saveDec(String biz) {
        String body = postAs(biz, "/api/settle/customer-save", Map.of("project", CODE, "month", "2026-12",
                "startOn", "2026-12-01", "endOn", "2026-12-07", "lines", List.of(
                        Map.of("pricingKey", pricingKey("9201", "内容审核", "条", "Q-01", "含返工"),
                                "ar", 2, "qty", 10, "remark", "客户备注"),
                        Map.of("pricingKey", pricingKey("9201", "内容审核", "条", "", ""),
                                "ar", 0.5, "qty", 1))));
        assertThat(code(body)).isEqualTo("OK");
    }

    private static List<Map<String, Object>> groupStages(List<Map<String, Object>> groups, int idx) {
        return (List<Map<String, Object>>) groups.get(idx).get("stages");
    }

    private static void assertSameSupplierTree(List<Map<String, Object>> pmGroups,
            List<Map<String, Object>> bizGroups) {
        assertThat(pmGroups).hasSameSizeAs(bizGroups);
        for (int i = 0; i < pmGroups.size(); i++) {
            Map<String, Object> pm = pmGroups.get(i);
            Map<String, Object> biz = bizGroups.get(i);
            assertThat(pm.keySet()).containsExactly("customerStageId", "customerStageName",
                    "supplierAmount", "stages", "pendingAmount");
            assertThat(pm.get("customerStageId")).isEqualTo(biz.get("customerStageId"));
            assertThat(pm.get("customerStageName")).isEqualTo(biz.get("customerStageName"));
            assertThat(pm.get("supplierAmount")).isEqualTo(biz.get("supplierAmount"));
            List<Map<String, Object>> pmStages = (List<Map<String, Object>>) pm.get("stages");
            List<Map<String, Object>> bizStages = (List<Map<String, Object>>) biz.get("stages");
            assertThat(pmStages).hasSameSizeAs(bizStages);
            for (int j = 0; j < pmStages.size(); j++) {
                assertThat(pmStages.get(j).keySet()).containsExactly("stage", "supplierAmount",
                        "supplierLines", "pendingAmount", "sourceId", "sourceLabel");
                assertThat(pmStages.get(j).get("stage")).isEqualTo(bizStages.get(j).get("stage"));
                assertThat(pmStages.get(j).get("supplierAmount")).isEqualTo(bizStages.get(j).get("supplierAmount"));
                assertThat(pmStages.get(j).get("supplierLines")).isEqualTo(bizStages.get(j).get("supplierLines"));
            }
        }
    }
}
