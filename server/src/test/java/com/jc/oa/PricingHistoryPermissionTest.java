package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 历史计价台账权限隔离与导出 (ticket 06): 项目经理只读执行侧且有权限项目记录,
 * 承接单价/客户结算价/客户全称按字段权限隐藏; 列表/导出同范围同脱敏; 员工/人事/供应商整键不发;
 * 原单可追溯.
 */
@SuppressWarnings("unchecked")
@Tag("data-safety")
class PricingHistoryPermissionTest extends PricingHistoryChainTestSupport {

    private static final String OTHER_PM = "历史其他PM";

    @Test
    void projectManagerSeesOnlyExecutionRowsInScopeAndHiddenPricesNeverLeak() {
        String sfx = Long.toString(System.nanoTime(), 36);
        long custId = insertPricingCustomer("PH-P-" + sfx, "甲方单位" + sfx, "数据标注");
        ensureUser("ph_pm", PH_PM_NICK, PW);
        ensureUser("ph_other_pm", OTHER_PM, PW);
        String biz = businessCookie();
        String stageName = "权限环节" + sfx;
        String stageId = createStage(stageName, List.of("标注"));
        ProjectSeed a = seedProject("台账工程A" + sfx, custId, stageId, PH_PM_NICK, "0.0055", "0.335");
        ProjectSeed b = seedProject("台账工程B" + sfx, custId, stageId, OTHER_PM, "99", "0.77");
        long supId = insertPortalSupplier("甲方供应商");
        String supCode = "S-" + supId;
        mountSupplier(a, supCode, "0.335");
        String inquiryCode = createLinkedInquiry(biz, custId, a.projCode());
        String periodId = saveDetail(biz, a);
        String applyCode = createApply(a, supCode, "0.335");
        assertBusinessSeesBothSides(biz, a, b, inquiryCode, periodId, applyCode);
        assertPmIsolation(pmMineCookie(), a, b);
        assertDeniedRoles();
        assertTraceToOriginalDocs(biz, a, inquiryCode, periodId, applyCode);
        assertExports(a, b);
    }

    private record ProjectSeed(String projCode, String cpId, String detailId) {
    }

    private ProjectSeed seedProject(String name, long custId, String stageId, String pmNick,
            String ar, String ap) {
        String created = createFlatProjectAs(name, custId, List.of(stageId),
                List.of(detailRow(stageId, "内容审核", "分钟", "Q-C", ar, 1000, 2, "客户备注", "标注",
                        List.of(detail("语音转写", "条", "Q-S", "执行备注", ap, 0)))), pmNick, PH_BIZ_NICK);
        assertThat(code(created)).as(created).isEqualTo("OK");
        return new ProjectSeed(read(created, "$.data.id", String.class),
                read(created, "$.data.pricingRows[0].id", String.class),
                read(created, "$.data.pricingRows[0].stages[0].details[0].id", String.class));
    }

    private void mountSupplier(ProjectSeed seed, String supCode, String ap) {
        String mounted = post("/api/project/party-add", Map.of("id", seed.projCode(), "sup", supCode,
                "items", List.of(Map.of("comboId", seed.detailId(), "type", "语音转写", "unit", "条",
                        "stage", "标注", "ap", ap))));
        assertThat(code(mounted)).as(mounted).isEqualTo("OK");
    }

    private String createLinkedInquiry(String biz, long custId, String projCode) {
        String inquiry = postAs(biz, "/api/inquiry/save", inquiryBody(custId, null, null));
        String id = String.valueOf(dataOf(inquiry).get("id"));
        String linked = postAs(biz, "/api/inquiry/link", Map.of("id", id, "projectCode", projCode));
        assertThat(code(linked)).isEqualTo("OK");
        return "INQ-" + id;
    }

    private String saveDetail(String biz, ProjectSeed seed) {
        com.jc.oa.common.base.OaTime.pinForTest(java.time.LocalDateTime.of(2026, 12, 5, 10, 0));
        Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("project", seed.projCode());
        body.put("month", "2026-12");
        body.put("startOn", "2026-12-01");
        body.put("endOn", "2026-12-07");
        body.put("lines", List.of(customerLine(seed.cpId(), 1000, null)));
        String response = saveCustomerPeriod(biz, body);
        return periodIdOf(response);
    }

    private String createApply(ProjectSeed seed, String supCode, String price) {
        return applyIdOf(post("/api/settle/create", settleApplyBody(seed.projCode(), supCode, "2026-12",
                List.of(settleLine(seed.detailId(), "语音转写", "条", "标注", 3, price, price, 50, 0,
                        "", false, "执行行备注")))));
    }

    private void assertBusinessSeesBothSides(String biz, ProjectSeed a, ProjectSeed b, String inquiryCode,
            String periodId, String applyCode) {
        Map<String, Object> data = historyData(biz, "");
        List<Map<String, Object>> rows = (List<Map<String, Object>>) data.get("rows");
        assertThat(rows).isNotEmpty();
        Map<String, List<String>> hidden = (Map<String, List<String>>) data.get("hiddenColumns");
        assertThat(hidden).isEmpty();
        assertThat(rows).extracting(r -> r.get("side")).contains("customer", "execution");
        assertThat(rows).anySatisfy(r -> assertThat(r).containsEntry("arPrice", "0.0055"));
        assertThat(rows).anySatisfy(r -> assertThat(String.valueOf(r.get("customerName")))
                .startsWith("甲方单位"));
        assertThat(rows.stream().anyMatch(r -> inquiryCode.equals(r.get("sourceDocCode"))
                && "customer".equals(r.get("side")))).isTrue();
        assertThat(rows.stream().anyMatch(r -> ("CS-" + periodId).equals(r.get("sourceDocCode"))
                && "customer_settlement".equals(r.get("entryKind")))).isTrue();
        assertThat(rows.stream().anyMatch(r -> applyCode.equals(r.get("sourceDocCode"))
                && "execution_settlement".equals(r.get("entryKind")))).isTrue();
        assertThat(rows.stream().anyMatch(r -> b.projCode().equals(r.get("projectCode")))).isTrue();
    }

    private void assertPmIsolation(String pm, ProjectSeed a, ProjectSeed b) {
        Map<String, Object> data = historyData(pm, "");
        List<Map<String, Object>> rows = (List<Map<String, Object>>) data.get("rows");
        assertThat(rows).isNotNull().isNotEmpty();
        assertThat(rows).allSatisfy(r -> {
            assertThat(r.get("side")).isEqualTo("execution");
            assertThat(r.get("projectCode")).isEqualTo(a.projCode());
            assertThat(r).doesNotContainKeys("arPrice", "customerAmount", "customerName");
        });
        assertThat(rows.stream().anyMatch(r -> b.projCode().equals(r.get("projectCode")))).isFalse();
        assertThat(rows.stream().noneMatch(r -> "0.0055".equals(r.get("execRefPrice"))
                || "5.50".equals(r.get("finalAmount")))).isTrue();
        Map<String, List<String>> hidden = (Map<String, List<String>>) data.get("hiddenColumns");
        assertThat(hidden.get("pricingHistory")).containsExactlyInAnyOrder("arPrice", "customerAmount",
                "customerName");
        assertThat(rows).anySatisfy(r -> assertThat(r).containsEntry("entryKind", "execution_settlement")
                .containsEntry("finalAmount", "0.50").containsEntry("execRefPrice", "0.335"));
        ResponseEntity<String> raw = rawGet(pm, "/api/pricingHistory");
        assertThat(raw.getBody()).doesNotContain("0.0055").doesNotContain("5.50")
                .doesNotContain("甲方单位");
    }

    private ResponseEntity<String> rawGet(String session, String path) {
        return rest.exchange(path, org.springframework.http.HttpMethod.GET,
                new org.springframework.http.HttpEntity<>(cookieHeader(session)), String.class);
    }

    private void assertDeniedRoles() {
        assertThat(historyData(supplierPricingCookie(), "").get("rows")).as("供应商整键不发").isNull();
        for (String session : List.of(employeePricingCookie(), hrPricingCookie())) {
            assertThat(historyRows(session, "")).as("旧 denyBases 基线: base=employee/hr 整键不发").isNull();
        }
    }

    private void assertTraceToOriginalDocs(String biz, ProjectSeed a, String inquiryCode, String periodId,
            String applyCode) {
        Map<String, Object> inq = findOne(historyRows(biz, "?entryKind=inquiry_quote&project=" + a.projCode()),
                "sourceDocCode", inquiryCode);
        assertThat(inq).containsEntry("sourceDocKind", "inquiry_quote").containsEntry("projectCode", a.projCode());
        String inqId = String.valueOf(inq.get("sourceDocId"));
        assertThat(getAs(biz, "/api/inquiries?id=" + inqId)).contains(inquiryCode);
        Map<String, Object> settled = findOne(historyRows(biz,
                "?entryKind=customer_settlement&project=" + a.projCode()), "sourceDocCode", "CS-" + periodId);
        assertThat(settled).containsEntry("sourceDocKind", "customer_settlement")
                .containsEntry("sourceDocId", periodId);
        assertThat(getAs(biz, "/api/settleCustomer?project=" + a.projCode() + "&month=2026-12"))
                .contains("\"id\":\"" + periodId + "\"");
        Map<String, Object> exec = findOne(historyRows(biz,
                "?entryKind=execution_settlement&project=" + a.projCode()), "sourceDocCode", applyCode);
        assertThat(exec).containsEntry("sourceDocKind", "settle_apply").containsEntry("sourceDocCode", applyCode);
        assertThat(getAs(cookie, "/api/settleApplies")).contains(applyCode);
    }

    private void assertExports(ProjectSeed a, ProjectSeed b) {
        String bizExport = scopedRoleSession("ph_biz_exp", BIZ_NICK, "ph_biz_exp_rl", "business", 1,
                "[\"menu:pricingHistory\",\"page:pricingHistory\",\"act:pricingHistory.export\",\"act:pricingHistory.all\"]");
        ResponseEntity<byte[]> bizResp = exportHistory(bizExport, Map.of("project", a.projCode()));
        assertThat(bizResp.getStatusCode().value()).isEqualTo(200);
        assertThat(bizResp.getBody()).isNotNull();
        String bizHeader = PricingHistoryXlsxUtil.headerLine(bizResp.getBody());
        assertThat(bizHeader).contains("客户侧单价", "客户侧金额", "客户");
        String bizText = PricingHistoryXlsxUtil.bytesText(bizResp.getBody());
        assertThat(bizText).contains("0.0055", "5.50", "甲方单位").doesNotContain(b.projCode());
        String pmExport = scopedRoleSession("ph_pm_exp", PH_PM_NICK, "ph_pm_exp_rl", "pm", 5,
                "[\"menu:pricingHistory\",\"page:pricingHistory\",\"act:pricingHistory.export\",\"act:project.tab.pm\"]");
        ResponseEntity<byte[]> pmResp = exportHistory(pmExport, Map.of());
        assertThat(pmResp.getStatusCode().value()).isEqualTo(200);
        String pmHeader = PricingHistoryXlsxUtil.headerLine(pmResp.getBody());
        assertThat(pmHeader).doesNotContain("客户侧单价", "客户侧金额").doesNotContain("|客户|");
        String pmText = PricingHistoryXlsxUtil.bytesText(pmResp.getBody());
        assertThat(pmText).doesNotContain("0.0055", "5.50", "甲方单位", b.projCode());
        assertThat(pmText).contains("0.50", "0.335", a.projCode());
        ResponseEntity<byte[]> denied = exportHistory(pmMineCookie(), Map.of());
        assertThat(denied.getStatusCode().value()).isEqualTo(403);
    }

    private static Map<String, Object> findOne(List<Map<String, Object>> rows, String field, Object value) {
        return rows.stream().filter(r -> String.valueOf(value).equals(String.valueOf(r.get(field))))
                .findFirst().orElseThrow(() -> new AssertionError("缺行 " + field + "=" + value + " rows=" + rows));
    }
}
