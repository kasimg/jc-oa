package com.jc.oa;

import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 02 审计收口: 存量计价项无前期建档记录也保留变更前队列/备注; 供应商首档缺价无原因不拿备注冒充原因.
 */
@SuppressWarnings("unchecked")
@Tag("data-safety")
class PricingChangeHistoryAuditTest extends PricingChangeHistoryTestSupport {

    @Test
    void stockPricingWithoutPriorHistoryStillRecordsPreviousQueueAndRemark() {
        Quote q = createQuote("S", 10, 2.5, "存量队列", "存量备注");
        jdbc.update("delete from pricing_history where project_id = ?", q.pid());
        assertThat(code(updateQuote(q, 10, 2.5, "改后队列", "改后备注", null))).isEqualTo("OK");
        Map<String, Object> customerNew = historyRows(cookie,
                "?entryKind=customer_pricing&project=" + q.projCode()).stream()
                .filter(r -> q.cpId().equals(r.get("customerPricingId"))
                        && "改后备注".equals(r.get("rawNote"))).findFirst().orElseThrow();
        assertThat((Map<String, Object>) customerNew.get("snapshot"))
                .containsEntry("previousQueue", "存量队列").containsEntry("previousRemark", "存量备注");
        Map<String, Object> detailNew = historyRows(cookie,
                "?entryKind=execution_detail&project=" + q.projCode()).stream()
                .filter(r -> q.detailId().equals(r.get("executionDetailId"))
                        && "改后备注".equals(r.get("rawNote"))).findFirst().orElseThrow();
        assertThat((Map<String, Object>) detailNew.get("snapshot"))
                .containsEntry("previousQueue", "存量队列").containsEntry("previousRemark", "存量备注");
    }

    @Test
    void firstSupplierRangeWithoutExistingPriceUsesDefaultReasonNotNote() {
        Quote q = createQuote("E", 10, null, "队列", "备注");
        long supId = insertPortalSupplier("无价供应商" + q.projCode());
        String supCode = "S-" + supId;
        assertThat(code(addSupplier(q, supCode, null))).isEqualTo("OK");
        String added = rangeSave(q, supCode, "1.5", null, "起始价格", null);
        assertThat(code(added)).as(added).isEqualTo("OK");
        Map<String, Object> ref = historyRows(cookie, "?entryKind=supplier_reference&project="
                + q.projCode() + "&side=execution").stream()
                .filter(r -> "1.5".equals(r.get("execRefPrice"))).findFirst().orElseThrow();
        assertThat(ref).containsEntry("priceBasis", "起始价格")
                .containsEntry("changeReason", "新增价格区间");
    }

}
