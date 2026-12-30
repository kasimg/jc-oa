package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 独立询报价记录行为链 (ticket 03): 无项目先记录询价/报价, 编辑保留前后价格依据;
 * 未成交长期保留且不影响经营金额; 成交立项后按项目编号关联并双向追溯.
 */
@SuppressWarnings("unchecked")
class InquiryQuoteFlowTest extends InquiryTestSupport {

    @Test
    void standaloneCreateEditViewWithoutProject() {
        long custId = insertCustomer("INQ-C1", "询价测试客户");
        String biz = businessCookie();
        String created = postAs(biz, "/api/inquiry/save", inquiryBody(custId, null, null));
        assertThat(code(created)).isEqualTo("OK");
        Map<String, Object> view = dataOf(created);
        String id = String.valueOf(view.get("id"));
        assertCreatedView(view, custId);
        assertListed(biz, id);

        String edited = postAs(biz, "/api/inquiry/save",
                inquiryBody(custId, null, Map.of("id", id, "quotePrice", "13.00", "reason", "客户追加要求")));
        assertThat(code(edited)).isEqualTo("OK");
        assertThat(dataOf(edited)).containsEntry("id", id).containsEntry("quotePrice", "13")
                .containsEntry("version", 2).containsEntry("status", 0);
        assertPriceTrail(biz, id);
        assertProspect(biz);
    }

    private static void assertCreatedView(Map<String, Object> view, long custId) {
        assertThat(view)
                .containsEntry("customerId", String.valueOf(custId))
                .containsEntry("customerName", "询价测试客户")
                .containsEntry("bizDate", "2026-12-01")
                .containsEntry("stage", "标注")
                .containsEntry("dataType", "语音转写")
                .containsEntry("unit", "小时")
                .containsEntry("queue", "Q-01")
                .containsEntry("quotePrice", "12.5")
                .containsEntry("quoteAmount", "1250.00")
                .containsEntry("rawNote", "客户原话：需支持方言")
                .containsEntry("source", "客户询价单")
                .containsEntry("status", 0)
                .containsEntry("statusText", "跟进中")
                .containsEntry("projectId", "")
                .containsEntry("projectCode", "")
                .containsEntry("lostReason", "")
                .containsEntry("createdBy", BIZ_NICK)
                .containsEntry("version", 1);
        List<Map<String, Object>> conditions = (List<Map<String, Object>>) view.get("conditions");
        assertThat(conditions).extracting(c -> c.get("name") + "=" + c.get("value"))
                .containsExactly("人员资质=3年以上经验", "采集环境=安静室内");
        List<Map<String, Object>> attachments = (List<Map<String, Object>>) view.get("attachments");
        assertThat(attachments).hasSize(1);
        assertThat(attachments.get(0)).containsEntry("name", "报价单.pdf")
                .containsEntry("path", "inquiry/202612/abcdef123456_报价单.pdf");
    }

    private void assertListed(String biz, String id) {
        List<Map<String, Object>> rows = listOfRows(getAs(biz, "/api/inquiries"));
        Map<String, Object> listed = rows.stream()
                .filter(r -> id.equals(String.valueOf(r.get("id")))).findFirst().orElseThrow();
        assertThat(listed).containsEntry("quotePrice", "12.5").containsEntry("quoteAmount", "1250.00")
                .containsEntry("statusText", "跟进中");
        assertThat((List<Map<String, Object>>) listed.get("conditions")).hasSize(2);
    }

    private void assertPriceTrail(String biz, String id) {
        List<Map<String, Object>> timeline = listOfRows(getAs(biz,
                "/api/bizTimeline?docType=inquiry_quote&doc=INQ-" + id));
        Map<String, Object> changeRow = timeline.stream()
                .filter(r -> id.equals(String.valueOf(r.get("docId")))
                        && "FIELD_CHANGE".equals(r.get("kind")))
                .findFirst().orElseThrow();
        assertThat(changeRow).containsEntry("docVersion", 2).containsEntry("actorName", BIZ_NICK)
                .containsEntry("reason", "客户追加要求");
        List<Map<String, Object>> changes = (List<Map<String, Object>>) changeRow.get("changes");
        Map<String, Object> priceChange = changes.stream()
                .filter(c -> "quotePrice".equals(c.get("field"))).findFirst().orElseThrow();
        assertThat(priceChange).containsEntry("before", "12.5").containsEntry("after", "13");
    }

    private void assertProspect(String biz) {
        String prospect = postAs(biz, "/api/inquiry/save", inquiryBody(null, "潜在客户A", null));
        assertThat(code(prospect)).isEqualTo("OK");
        assertThat(dataOf(prospect)).containsEntry("customerId", "")
                .containsEntry("customerName", "潜在客户A");
    }

    @Test
    void markLostRetainedWithOptionalReasonAndNoBusinessAmountEffect() {
        long custId = insertCustomer("INQ-C2", "未成交测试客户");
        String biz = businessCookie();
        int customerSettle = countRows("settle_customer");
        int settleApply = countRows("settle_apply");
        int customerPricing = countRows("prj_customer_pricing");
        int projectPricing = countRows("prj_pricing");

        String created = postAs(biz, "/api/inquiry/save", inquiryBody(custId, null, null));
        String id = String.valueOf(dataOf(created).get("id"));
        String lost = postAs(biz, "/api/inquiry/lost",
                Map.of("id", id, "reason", "客户预算不足，暂缓立项"));
        assertThat(code(lost)).isEqualTo("OK");
        assertThat(dataOf(lost)).containsEntry("status", 2).containsEntry("statusText", "未成交")
                .containsEntry("lostReason", "客户预算不足，暂缓立项")
                .containsEntry("version", 2);

        // 原因可选: 不填原因也可标记未成交, 记录长期可查
        String createdB = postAs(biz, "/api/inquiry/save",
                inquiryBody(null, "潜在客户B", null));
        String idB = String.valueOf(dataOf(createdB).get("id"));
        String lostB = postAs(biz, "/api/inquiry/lost", Map.of("id", idB));
        assertThat(code(lostB)).isEqualTo("OK");
        assertThat(dataOf(lostB)).containsEntry("status", 2)
                .containsEntry("customerName", "潜在客户B")
                .containsEntry("lostReason", "");

        List<Map<String, Object>> rows = listOfRows(getAs(biz, "/api/inquiries?status=2"));
        assertThat(rows).extracting(r -> String.valueOf(r.get("id"))).contains(id, idB);
        assertThat(rows).allSatisfy(r -> assertThat(r).containsEntry("statusText", "未成交"));

        assertThat(countRows("settle_customer")).isEqualTo(customerSettle);
        assertThat(countRows("settle_apply")).isEqualTo(settleApply);
        assertThat(countRows("prj_customer_pricing")).isEqualTo(customerPricing);
        assertThat(countRows("prj_pricing")).isEqualTo(projectPricing);

        assertThat(code(postAs(biz, "/api/inquiry/lost", Map.of("id", "999999"))))
                .isEqualTo("INQ-0001");
    }

    @Test
    void linkByProjectCodeTracesBidirectionally() {
        long custId = insertCustomer("INQ-C3", "关联项目测试客户");
        String projectCode = "INQ-PRJ-1";
        insertProject(projectCode, "询价关联项目", 1, custId);
        Long projectId = jdbc.queryForObject("select id from prj_project where code = ?",
                Long.class, projectCode);
        String biz = businessCookie();
        int customerSettle = countRows("settle_customer");
        int settleApply = countRows("settle_apply");
        String id = String.valueOf(dataOf(postAs(biz, "/api/inquiry/save",
                inquiryBody(custId, null, null))).get("id"));

        String badLink = postAs(biz, "/api/inquiry/link",
                Map.of("id", id, "projectCode", "NO-SUCH-PROJECT"));
        assertThat(code(badLink)).isEqualTo("INQ-0004");
        assertThat(listOfRows(getAs(biz, "/api/inquiries?id=" + id)).get(0))
                .containsEntry("status", 0);

        String linked = postAs(biz, "/api/inquiry/link",
                Map.of("id", id, "projectCode", projectCode));
        assertThat(code(linked)).isEqualTo("OK");
        assertThat(dataOf(linked)).containsEntry("status", 1).containsEntry("statusText", "已成交")
                .containsEntry("projectId", String.valueOf(projectId))
                .containsEntry("projectCode", projectCode)
                .containsEntry("projectName", "询价关联项目")
                .containsEntry("version", 2);
        assertTraced(biz, id, projectCode);
        assertHrefGuards(biz, id, projectCode, custId);
        assertThat(countRows("settle_customer")).isEqualTo(customerSettle);
        assertThat(countRows("settle_apply")).isEqualTo(settleApply);
    }

    private void assertTraced(String biz, String id, String projectCode) {
        // 项目侧按项目编号回溯最初询价与报价条件
        List<Map<String, Object>> traced = listOfRows(getAs(biz,
                "/api/inquiries?project=" + projectCode));
        assertThat(traced).hasSize(1);
        Map<String, Object> tracedRow = traced.get(0);
        assertThat(tracedRow).containsEntry("id", id).containsEntry("quotePrice", "12.5")
                .containsEntry("quoteAmount", "1250.00")
                .containsEntry("rawNote", "客户原话：需支持方言")
                .containsEntry("projectCode", projectCode);
        assertThat((List<Map<String, Object>>) tracedRow.get("conditions")).hasSize(2);
        assertThat((List<Map<String, Object>>) tracedRow.get("attachments")).hasSize(1);
        // 询报价列表侧同样带项目编号/名称可跳项目详情
        List<Map<String, Object>> all = listOfRows(getAs(biz, "/api/inquiries"));
        assertThat(all.stream().filter(r -> id.equals(String.valueOf(r.get("id")))).findFirst()
                .orElseThrow()).containsEntry("projectCode", projectCode);
        assertThat(listOfRows(getAs(biz, "/api/inquiries?project=NO-SUCH-PROJECT"))).isEmpty();
    }

    private void assertHrefGuards(String biz, String id, String projectCode, long custId) {
        // 已成交记录不可再标记未成交或重复关联; 未成交记录不可关联项目
        assertThat(code(postAs(biz, "/api/inquiry/lost", Map.of("id", id))))
                .isEqualTo("INQ-0005");
        assertThat(code(postAs(biz, "/api/inquiry/link",
                Map.of("id", id, "projectCode", projectCode)))).isEqualTo("INQ-0005");
        String lostInquiry = postAs(biz, "/api/inquiry/save", inquiryBody(custId, null, null));
        String lostId = String.valueOf(dataOf(lostInquiry).get("id"));
        postAs(biz, "/api/inquiry/lost", Map.of("id", lostId, "reason", "未成交"));
        assertThat(code(postAs(biz, "/api/inquiry/link",
                Map.of("id", lostId, "projectCode", projectCode)))).isEqualTo("INQ-0005");
    }
}
