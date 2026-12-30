package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 客户结算执行侧与审批行验收 (docs/任务计划-客户对账改版-2026-12-22.md §3.1 S5/S6/S7):
 * GET /api/settleCustomer 的 apply/supplierTotal/supplierLines 三键: 多供应商同批、有效金额、
 * 含已回退/已结算、仅草稿空态、多批取最新不混批。
 */
@SuppressWarnings("unchecked")
class SettleCustomerSupplierTest extends SettleCustomerTestSupport {

    private static final String CODE = "PRJ-CSUP-1222";
    private static final String NAME = "执行侧验收项目";
    private static final String URL = "/api/settleCustomer?project=" + CODE + "&month=2026-12";

    @Test
    void applyAndSupplierLinesAssembleForMultiSupplierBatch() {
        seedTwoSuppliers();
        seedTwoSupplierBatch();
        Map<String, Object> view = rowsOf(getAs(bizCookie(), URL));
        assertThat(view.keySet()).containsExactly("project", "projectName", "month", "exists", "entered",
                "total", "lines", "apply", "supplierTotal", "supplierLines", "pendingTotal",
                "customerCycle", "periods", "needsVerify", "pricingOptions");
        Map<String, Object> apply = (Map<String, Object>) view.get("apply");
        assertThat(apply.keySet()).containsExactly("key", "state", "supplierCount", "rows");
        assertThat(apply).containsEntry("key", "BT-2612-001").containsEntry("state", "已结算")
                .containsEntry("supplierCount", 2);
        List<Map<String, Object>> rows = (List<Map<String, Object>>) apply.get("rows");
        assertThat(rows).extracting(r -> r.get("id")).containsExactly("SA-2612-001", "SA-2612-002");
        assertThat(rows.get(0)).containsEntry("state", "已结算")
                .containsEntry("batch", "BT-2612-001")
                .containsKeys("at", "pm", "sup", "supplierName", "proj", "month", "payMonth",
                        "payer", "way", "ver", "note", "steps", "lines", "supAccount",
                        "attachments", "supplierConfirmed");
        assertThat((List<Map<String, Object>>) rows.get(0).get("lines")).hasSize(2);
        assertThat(view).containsEntry("supplierTotal", "25.50").containsEntry("pendingTotal", "0.00");
        assertSupplierLines(view);
    }

    private void seedTwoSupplierBatch() {
        applyWithBatch(9301, "SA-2612-001", 9198, "客户结算供应商甲", 5, "BT-2612-001", "7");
        insertApplyLineMeta(9301, "内容审核", "条", "标注", "10", "1", "10", "2", 50, "Q-01", "含返工");
        insertApplyLineMeta(9301, "内容审核", "条", "质检", "4", "0.5", "2", "0", 100, "Q-01", "含返工");
        applyWithBatch(9302, "SA-2612-002", 9199, "客户结算供应商乙", 5, "BT-2612-001", "11.5");
        insertApplyLineMeta(9302, "语音采集", "条", "标注", "5", "2", "10", "1.5", 100, "Q-02", "夜间");
        insertApplyLineMeta(9302, "外呼", "条", "外呼", "1", "5", "5", "0", 100, null, null);
        insertApplyLineMeta(9302, "内容审核", "条", "标注", "1", null, "0", "0", 100, "Q-01", "含返工");
        applyWithBatch(9303, "SA-2612-009", 9198, "客户结算供应商甲", 0, "BT-2612-009", "999");
        insertApplyLineMeta(9303, "内容审核", "条", "标注", "999", "1", "999", "0", 100, null, null);
    }

    private void assertSupplierLines(Map<String, Object> view) {
        List<Map<String, Object>> lines = (List<Map<String, Object>>) view.get("supplierLines");
        assertThat(lines).hasSize(5);
        assertThat(lines.get(0).keySet()).containsExactly("pricingKey", "customerStageId", "stage",
                "sup", "supplierName", "applyCode", "type", "unit", "queue", "pricingRemark",
                "qty", "price", "coef", "bonus", "amount", "customerPricingId", "detailId");
        String p1 = pricingKey("9201", "内容审核", "条", "Q-01", "含返工");
        assertThat(lines.get(0)).containsEntry("pricingKey", p1).containsEntry("customerStageId", "9201")
                .containsEntry("stage", "标注").containsEntry("sup", "S-9198")
                .containsEntry("supplierName", "客户结算供应商甲")
                .containsEntry("applyCode", "SA-2612-001").containsEntry("type", "内容审核")
                .containsEntry("unit", "条").containsEntry("queue", "Q-01")
                .containsEntry("pricingRemark", "含返工").containsEntry("qty", "10")
                .containsEntry("price", "1").containsEntry("coef", 50)
                .containsEntry("bonus", "2.00").containsEntry("amount", "7.00");
        assertThat(lines.get(1)).containsEntry("pricingKey", p1).containsEntry("stage", "质检")
                .containsEntry("applyCode", "SA-2612-001").containsEntry("price", "0.5")
                .containsEntry("amount", "2.00");
        assertThat(lines.get(2))
                .containsEntry("pricingKey", pricingKey("9201", "语音采集", "条", "Q-02", "夜间"))
                .containsEntry("customerStageId", "9201").containsEntry("stage", "标注")
                .containsEntry("sup", "S-9199").containsEntry("supplierName", "客户结算供应商乙")
                .containsEntry("applyCode", "SA-2612-002").containsEntry("type", "语音采集")
                .containsEntry("unit", "条").containsEntry("queue", "Q-02")
                .containsEntry("pricingRemark", "夜间").containsEntry("qty", "5")
                .containsEntry("price", "2").containsEntry("amount", "11.50");
        assertThat(lines.get(3)).containsEntry("pricingKey", pricingKey("", "外呼", "条", "", ""))
                .containsEntry("customerStageId", "").containsEntry("stage", "外呼")
                .containsEntry("applyCode", "SA-2612-002").containsEntry("queue", "")
                .containsEntry("pricingRemark", "").containsEntry("qty", "1")
                .containsEntry("price", "5").containsEntry("amount", "5.00");
        assertThat(lines.get(4)).containsEntry("pricingKey", p1).containsEntry("price", "")
                .containsEntry("applyCode", "SA-2612-002").containsEntry("qty", "1");
    }

    @Test
    void returnedAndSettledAppliesAreIncluded() {
        seedTwoSuppliers();
        insertApply(9301, "SA-2612-001", 9198, "客户结算供应商甲", 9102, "2026-12", 6, 1,
                "镇江嘉创", 3, "30");
        insertApplyLineMeta(9301, "内容审核", "条", "标注", "3", "10", "30", "0", 100, null, null);
        insertApply(9302, "SA-2611-002", 9198, "客户结算供应商甲", 9102, "2026-11", 5, 1,
                "镇江嘉创", 3, "40");
        insertApplyLineMeta(9302, "内容审核", "条", "标注", "4", "10", "40", "0", 100, null, null);
        String biz = bizCookie();
        Map<String, Object> dec = rowsOf(getAs(biz, URL));
        assertThat((Map<String, Object>) dec.get("apply"))
                .containsEntry("key", "SA-2612-001").containsEntry("state", "已回退")
                .containsEntry("supplierCount", 1);
        assertThat(dec).containsEntry("supplierTotal", "0.00").containsEntry("pendingTotal", "0.00");
        assertThat((List<Map<String, Object>>) dec.get("supplierLines")).isEmpty();
        Map<String, Object> nov = rowsOf(
                getAs(biz, "/api/settleCustomer?project=" + CODE + "&month=2026-11"));
        assertThat((Map<String, Object>) nov.get("apply")).containsEntry("state", "已结算");
        assertThat(nov).containsEntry("supplierTotal", "40.00").containsEntry("pendingTotal", "0.00");
    }

    @Test
    void draftOnlyYieldsEmptyExecutionSide() {
        seedTwoSuppliers();
        insertCommercialCombo();
        applyWithBatch(9301, "SA-2612-001", 9198, "客户结算供应商甲", 0, "BT-2612-001", "10");
        insertApplyLineMeta(9301, "内容审核", "条", "标注", "10", "1", "10", "0", 100, "Q-01", "含返工");
        String biz = bizCookie();
        Map<String, Object> view = rowsOf(getAs(biz, URL));
        assertEmptyExecutionSide(view);
        String save = postAs(biz, "/api/settle/customer-save", Map.of("project", CODE,
                "month", "2026-12", "startOn", "2026-12-01", "endOn", "2026-12-07", "lines", List.of(Map.of("pricingKey",
                        pricingKey("9201", "内容审核", "条", "Q-01", "含返工"), "ar", 1.5, "qty", 2))));
        assertThat(code(save)).isEqualTo("OK");
        assertEmptyExecutionSide(dataOf(save));
        assertEmptyExecutionSide(rowsOf(
                getAs(biz, "/api/settleCustomer?project=" + CODE + "&month=2026-11")));
    }

    private void assertEmptyExecutionSide(Map<String, Object> view) {
        assertThat(view.keySet()).contains("apply", "supplierTotal", "supplierLines", "pendingTotal");
        assertThat(view.get("apply")).isNull();
        assertThat(view).containsEntry("supplierTotal", "0.00").containsEntry("pendingTotal", "0.00");
        assertThat((List<Object>) view.get("supplierLines")).isEmpty();
    }

    @Test
    void multipleBatchesPickLatestByCode() {
        seedTwoSuppliers();
        applyWithBatch(9301, "SA-2612-001", 9198, "客户结算供应商甲", 5, "BT-2612-001", "100");
        insertApplyLineMeta(9301, "内容审核", "条", "标注", "100", "1", "100", "0", 100, null, null);
        applyWithBatch(9302, "SA-2612-002", 9199, "客户结算供应商乙", 5, "BT-2612-001", "200");
        insertApplyLineMeta(9302, "内容审核", "条", "标注", "200", "1", "200", "0", 100, null, null);
        applyWithBatch(9303, "SA-2612-005", 9198, "客户结算供应商甲", 5, "BT-2612-002", "50");
        insertApplyLineMeta(9303, "内容审核", "条", "标注", "50", "1", "50", "0", 100, null, null);
        applyWithBatch(9304, "SA-2612-006", 9199, "客户结算供应商乙", 5, "BT-2612-002", "25");
        insertApplyLineMeta(9304, "内容审核", "条", "标注", "25", "1", "25", "0", 100, null, null);
        Map<String, Object> view = rowsOf(getAs(bizCookie(), URL));
        Map<String, Object> apply = (Map<String, Object>) view.get("apply");
        assertThat(apply).containsEntry("key", "BT-2612-002").containsEntry("state", "已结算")
                .containsEntry("supplierCount", 2);
        assertThat((List<Map<String, Object>>) apply.get("rows")).extracting(r -> r.get("id"))
                .containsExactly("SA-2612-005", "SA-2612-006");
        assertThat(view).containsEntry("supplierTotal", "375.00").containsEntry("pendingTotal", "0.00");
        List<Map<String, Object>> lines = (List<Map<String, Object>>) view.get("supplierLines");
        assertThat(lines).extracting(l -> l.get("applyCode"))
                .containsExactly("SA-2612-001", "SA-2612-002", "SA-2612-005", "SA-2612-006");
        assertThat(lines).extracting(l -> l.get("amount")).containsExactly("100.00", "200.00", "50.00", "25.00");
    }

    private void seedTwoSuppliers() {
        insertSup(9198, "客户结算供应商甲", "联系人甲", "4402****9198");
        insertSecondSup(9199, "客户结算供应商乙", "联系人乙", "4402****9199");
        fixtureProject(9102, CODE, NAME);
    }

    private void insertCommercialCombo() {
        insertCustomerCombo(9102, "内容审核", "条", "标注", "1.5", "Q-01", "含返工");
    }

    private void applyWithBatch(long id, String code, long supId, String supName, int status,
            String batch, String amount) {
        insertApply(id, code, supId, supName, 9102, "2026-12", status, 1, "镇江嘉创", 3, amount);
        setBatch(id, batch);
    }
}
