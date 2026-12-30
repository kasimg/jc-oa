package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 历史结算更正验收 (ticket 07): 金额/录入方式等敏感更正缺原因原子失败, 明细与含税总额可切换且
 * 仅有效方式计入应收; 结算说明变化免原因但留前后值; 创建人/创建时间/说明在更正后保留.
 */
@SuppressWarnings("unchecked")
@Tag("data-safety")
class SettleCustomerCorrectionTest extends SettleCustomerCorrectionTestSupport {

    private static final String CODE = "PRJ-CORR-EDIT";
    private static final String NAME = "更正验收项目";

    @Test
    void modeSwitchAndCorrectionReasonAreAtomicAndOnlyEffectiveModeCounts() {
        oneLineProject(9102, CODE, NAME);
        String biz = bizCookie();
        String saved = saveDetailWithRemark(biz, CODE, "2026-11", "2026-11-01", "2026-11-07",
                lineOf(100), null, null, "原始说明");
        assertThat(code(saved)).as(saved).isEqualTo("OK");
        Map<String, Object> period = periodsOf(dataOf(saved)).get(0);
        Long id = idOf(period);
        Object createdAt = period.get("createdAt");
        assertThat(period).containsEntry("remark", "原始说明")
                .containsEntry("createdByName", BIZ_NICK).containsEntry("mode", "detail");

        assertThat(code(saveDetailWithRemark(biz, CODE, "2026-11", "2026-11-01", "2026-11-07",
                lineOf(999), id, null, null))).isEqualTo("STL-0054");
        assertHeader(id, "detail", 1, "100.00");
        assertThat(activeLineQty(id)).isEqualTo(100);
        assertThat(countCorrectTrails(id)).isZero();
        assertThat(ledgerRow(cookie, CODE, "2026-11")).containsEntry("projectReceivable", "100.00");
        assertSwitchToGross(biz, id, createdAt);
        assertMissingReasonModeSwitchAtomic(biz, id);
        assertSwitchBackToDetail(biz, id, createdAt);
        assertThat(historyOf(periodsOf(monthView(biz, CODE, "2026-11")).get(0))
                .stream().map(h -> String.valueOf(h.get("action"))).toList())
                .containsExactly("CREATE", "CORRECT", "CORRECT");
        assertThat(countCorrectTrails(id)).isEqualTo(2);
    }

    private void assertSwitchToGross(String biz, Long id, Object createdAt) {
        String toGross = postAs(biz, SAVE_URL, grossBody(CODE, "2026-11", "2026-11-01",
                "2026-11-07", "250", lineOf(9), id, "改按客户确认总额"));
        assertThat(code(toGross)).as(toGross).isEqualTo("OK");
        Map<String, Object> grossView = dataOf(toGross);
        assertThat(grossView).containsEntry("total", "250.00");
        assertThat(periodsOf(grossView)).singleElement()
                .satisfies(p -> assertThat(p).containsEntry("mode", "gross")
                        .containsEntry("amount", "250.00").containsEntry("lineCount", 0)
                        .containsEntry("remark", "原始说明").containsEntry("createdByName", BIZ_NICK)
                        .containsEntry("createdAt", createdAt).containsEntry("version", 2));
        assertThat(periodLinesOf(periodsOf(grossView).get(0))).isEmpty();
        assertThat(activeLineQty(id)).isZero();
        assertThat(ledgerRow(cookie, CODE, "2026-11")).containsEntry("projectReceivable", "250.00");
        assertThat(bizSummary(biz, CODE, "2026-11")).containsEntry("receivable", "250.00")
                .containsEntry("customerTotal", "250.00");
    }

    private void assertMissingReasonModeSwitchAtomic(String biz, Long id) {
        assertThat(code(postAs(biz, SAVE_URL, detailBody(CODE, "2026-11", "2026-11-01",
                "2026-11-07", lineOf(30), id, null)))).isEqualTo("STL-0054");
        assertHeader(id, "gross", 2, "250.00");
        assertThat(activeLineQty(id)).isZero();
        assertThat(countCorrectTrails(id)).isEqualTo(1);
    }

    private void assertSwitchBackToDetail(String biz, Long id, Object createdAt) {
        String toDetail = postAs(biz, SAVE_URL, detailBody(CODE, "2026-11", "2026-11-01",
                "2026-11-07", lineOf(30), id, "改回按明细确认"));
        assertThat(code(toDetail)).as(toDetail).isEqualTo("OK");
        Map<String, Object> detailView = dataOf(toDetail);
        assertThat(detailView).containsEntry("total", "30.00");
        assertThat(periodsOf(detailView)).singleElement()
                .satisfies(p -> assertThat(p).containsEntry("mode", "detail")
                        .containsEntry("amount", "30.00").containsEntry("remark", "原始说明")
                        .containsEntry("createdAt", createdAt).containsEntry("version", 3));
        assertThat(periodLinesOf(periodsOf(detailView).get(0))).singleElement()
                .satisfies(l -> assertThat(l).containsEntry("qty", "30"));
        assertThat(activeLineQty(id)).isEqualTo(30);
        assertThat(ledgerRow(cookie, CODE, "2026-11")).containsEntry("projectReceivable", "30.00");
        assertThat(bizSummary(biz, CODE, "2026-11")).containsEntry("receivable", "30.00")
                .containsEntry("customerTotal", "30.00");
    }

    @Test
    void remarkOnlyChangeNeedsNoReasonAndKeepsCreatorCreatedTimeAndHistory() {
        oneLineProject(9102, CODE, NAME);
        String biz = bizCookie();
        String saved = saveDetailWithRemark(biz, CODE, "2026-11", "2026-11-01", "2026-11-07",
                lineOf(100), null, null, "旧说明");
        assertThat(code(saved)).as(saved).isEqualTo("OK");
        Map<String, Object> first = periodsOf(dataOf(saved)).get(0);
        Long id = idOf(first);
        Object createdAt = first.get("createdAt");
        String preserved = saveDetailWithRemark(biz, CODE, "2026-11", "2026-11-01", "2026-11-07",
                lineOf(100), id, null, null);
        assertThat(code(preserved)).as(preserved).isEqualTo("OK");
        assertHeader(id, "detail", 1, "100.00");
        assertThat(periodsOf(dataOf(preserved)).get(0)).containsEntry("remark", "旧说明");
        assertRemarkHistory(biz, id, createdAt);
    }

    private void assertRemarkHistory(String biz, Long id, Object createdAt) {
        String renamed = saveDetailWithRemark(biz, CODE, "2026-11", "2026-11-01", "2026-11-07",
                lineOf(100), id, null, "新说明");
        assertThat(code(renamed)).as(renamed).isEqualTo("OK");
        Map<String, Object> second = periodsOf(dataOf(renamed)).get(0);
        assertThat(second).containsEntry("remark", "新说明").containsEntry("version", 2)
                .containsEntry("createdByName", BIZ_NICK).containsEntry("createdAt", createdAt);
        Map<String, Object> correct = historyEntry(historyOf(second), "CORRECT");
        assertThat(correct).containsEntry("actorName", BIZ_NICK).containsEntry("reason", "");
        assertThat(String.valueOf(correct.get("operatedAt"))).isNotBlank();
        assertThat(changeOf(correct, "remark")).containsEntry("label", "结算说明")
                .containsEntry("before", "旧说明").containsEntry("after", "新说明");
        assertThat(ledgerRow(cookie, CODE, "2026-11")).containsEntry("projectReceivable", "100.00");
        assertRemarkCleared(biz, id, createdAt);
    }

    private void assertRemarkCleared(String biz, Long id, Object createdAt) {
        String cleared = saveDetailWithRemark(biz, CODE, "2026-11", "2026-11-01", "2026-11-07",
                lineOf(100), id, null, "");
        assertThat(code(cleared)).as(cleared).isEqualTo("OK");
        Map<String, Object> third = periodsOf(dataOf(cleared)).get(0);
        assertThat(third).containsEntry("remark", "").containsEntry("version", 3)
                .containsEntry("createdByName", BIZ_NICK).containsEntry("createdAt", createdAt);
        List<Map<String, Object>> history = historyOf(third);
        assertThat(history).hasSize(3);
        assertThat(changeOf(history.get(2), "remark"))
                .containsEntry("before", "新说明").containsEntry("after", "");
    }

    private void assertHeader(Long id, String mode, int version, String amount) {
        assertThat(jdbc.queryForObject("select settlement_mode || '|' || version || '|' || amount_total::text "
                + "from settle_customer where id = ?", String.class, id))
                .isEqualTo(mode + "|" + version + "|" + amount);
    }

    private int activeLineQty(Long id) {
        Integer qty = jdbc.queryForObject("select coalesce(sum(qty), 0)::int from settle_customer_line "
                + "where customer_id = ? and deleted = false", Integer.class, id);
        return qty == null ? 0 : qty;
    }

    private int countCorrectTrails(Long id) {
        Integer n = jdbc.queryForObject("select count(*) from biz_trail_record where doc_type = "
                + "'customer_settlement' and doc_id = ? and action = 'CORRECT'", Integer.class, id);
        return n == null ? 0 : n;
    }
}
