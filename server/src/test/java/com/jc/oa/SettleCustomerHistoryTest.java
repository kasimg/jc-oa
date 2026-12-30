package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 客户结算历史归属验收 (reconcile ticket 03 T04/T18): 未录入 vs 已保存零元、补录往期、
 * 业务发生时主档快照不随主档/负责人调整回写、存量仅月份记录沿用归属月并标待核实。
 */
@SuppressWarnings("unchecked")
class SettleCustomerHistoryTest extends SettleCustomerPeriodTestSupport {

    private static final String CODE = "PRJ-HIST-03";
    private static final String NAME = "历史归属项目";

    @Test
    void savedZeroDistinguishedFromUnenteredAndBackfillKeepsPricingDetail() {
        fixtureProject(9102, CODE, NAME);
        insertCustomerCombo(9102, "内容审核", "条", "标注", "2", "Q-01", "");
        String biz = bizCookie();
        String zero = savePeriod(biz, CODE, "2026-10", "2026-10-01", "2026-10-31",
                List.of(Map.of("pricingKey", pricingKey("9201", "内容审核", "条", "Q-01", ""), "qty", 0)));
        assertThat(code(zero)).isEqualTo("OK");
        Map<String, Object> zeroView = dataOf(zero);
        assertThat(zeroView).containsEntry("exists", true).containsEntry("entered", true)
                .containsEntry("total", "0.00");
        assertThat(periodsOf(zeroView)).hasSize(1);
        assertThat(periodsOf(zeroView).get(0)).containsEntry("amount", "0.00");
        Map<String, Object> never = monthView(biz, CODE, "2026-09");
        assertThat(never).containsEntry("exists", false).containsEntry("entered", false)
                .containsEntry("total", "0.00");
        assertThat(periodsOf(never)).isEmpty();
        Map<String, Object> zeroMonth = monthRow(biz, CODE, "2026-10");
        assertThat(zeroMonth).containsEntry("exists", true).containsEntry("entered", true)
                .containsEntry("total", "0.00").containsEntry("periodCount", 1);
        Map<String, Object> neverMonth = monthRow(biz, CODE, "2026-09");
        assertThat(neverMonth).containsEntry("exists", false).containsEntry("total", "0.00")
                .containsEntry("periodCount", 0);
        // 补录往期: 正确计入归属月, 既有客户计价行与计算依据可追溯
        String backfill = savePeriod(biz, CODE, "2026-08", "2026-08-01", "2026-08-31",
                List.of(Map.of("pricingKey", pricingKey("9201", "内容审核", "条", "Q-01", ""), "qty", 10)));
        assertThat(code(backfill)).isEqualTo("OK");
        Map<String, Object> aug = monthView(biz, CODE, "2026-08");
        assertThat(aug).containsEntry("exists", true).containsEntry("total", "20.00");
        Map<String, Object> period = periodsOf(aug).get(0);
        Map<String, Object> line = periodLinesOf(period).get(0);
        assertThat(line).containsEntry("type", "内容审核").containsEntry("unit", "条")
                .containsEntry("qty", "10").containsEntry("ar", "2").containsEntry("amount", "20.00");
        assertThat((Map<String, Object>) line.get("calc")).containsEntry("finalAmount", "20.00");
        assertThat(monthRow(biz, CODE, "2026-08")).containsEntry("exists", true)
                .containsEntry("total", "20.00");
    }

    @Test
    void legacyLineWithoutArPriceHasZeroRawProductInCalcBasis() {
        fixtureProject(9102, CODE, NAME);
        Long headerId = jdbc.queryForObject("insert into settle_customer "
                + "(project_id, period, amount_total, source) values (9102, '2026-09', 0, 'LEGACY') returning id",
                Long.class);
        jdbc.update("insert into settle_customer_line (customer_id, combination_row_id, qty, ar_price, "
                + "amount, final_amount) values (?, 991, 5, null, 0, 0)", headerId);
        Map<String, Object> view = monthView(bizCookie(), CODE, "2026-09");
        Map<String, Object> line = ((List<Map<String, Object>>) view.get("lines")).get(0);
        assertThat((Map<String, Object>) line.get("calc")).containsEntry("rawProduct", "0");
        Map<String, Object> periodLine = periodLinesOf(periodsOf(view).get(0)).get(0);
        assertThat((Map<String, Object>) periodLine.get("calc")).containsEntry("rawProduct", "0");
    }

    @Test
    void snapshotKeepsBusinessTimeCustomerProjectIndustryTagsAndOwner() {
        fixtureProject(9102, CODE, NAME);
        insertCustomerCombo(9102, "内容审核", "条", "标注", "1", "Q-01", "");
        jdbc.update("update cus_customer set name = '历史客户甲', short_name = '历史甲', industry = '数据标注' "
                + "where id = 91880001");
        jdbc.update("update prj_project set name = '历史项目甲', tags = '[\"长期\",\"重点\"]'::jsonb, "
                + "biz_owners = '[\"历史商务\"]'::jsonb, biz_owner = '历史商务', pm = '历史PM', "
                + "pms = '[\"历史PM\"]'::jsonb where id = 9102");
        String saved = savePeriod(cookie, CODE, "2026-11", "2026-11-01", "2026-11-07", lineOf(30));
        assertThat(code(saved)).isEqualTo("OK");
        Long id = idOf(periodsOf(dataOf(saved)).get(0));
        Map<String, Object> snap = (Map<String, Object>) periodsOf(dataOf(saved)).get(0).get("snapshot");
        assertThat(snap).containsEntry("customerId", "91880001").containsEntry("customerName", "历史客户甲")
                .containsEntry("customerShort", "历史甲").containsEntry("projectCode", CODE)
                .containsEntry("projectName", "历史项目甲").containsEntry("industry", "数据标注")
                .containsEntry("owner", "历史商务").containsEntry("pm", "历史PM");
        assertThat((List<String>) snap.get("tags")).containsExactly("长期", "重点");
        assertThat((List<String>) snap.get("owners")).containsExactly("历史商务");
        // 主档/负责人调整不回写历史
        jdbc.update("update cus_customer set name = '新客户名', short_name = '新简称', industry = '新行业' "
                + "where id = 91880001");
        jdbc.update("update prj_project set name = '新项目名', tags = '[\"新标签\"]'::jsonb, "
                + "biz_owners = '[\"新商务\"]'::jsonb, biz_owner = '新商务', pm = '新PM', "
                + "pms = '[\"新PM\"]'::jsonb where id = 9102");
        Map<String, Object> old = monthView(cookie, CODE, "2026-11");
        Map<String, Object> oldPeriod = periodsOf(old).get(0);
        assertThat(idOf(oldPeriod)).isEqualTo(id);
        Map<String, Object> oldSnap = (Map<String, Object>) oldPeriod.get("snapshot");
        assertThat(oldSnap).containsEntry("customerName", "历史客户甲").containsEntry("industry", "数据标注")
                .containsEntry("projectName", "历史项目甲").containsEntry("owner", "历史商务")
                .containsEntry("pm", "历史PM");
        assertThat((List<String>) oldSnap.get("tags")).containsExactly("长期", "重点");
        // 更正保留原快照 (不采当前主档)
        String corrected = savePeriod(cookie, CODE, "2026-11", "2026-11-01", "2026-11-07", lineOf(35),
                id, null, "金额更正");
        assertThat(code(corrected)).isEqualTo("OK");
        Map<String, Object> correctedPeriod = periodsOf(dataOf(corrected)).get(0);
        assertThat((Map<String, Object>) correctedPeriod.get("snapshot"))
                .containsEntry("customerName", "历史客户甲").containsEntry("owner", "历史商务");
    }

    @Test
    void legacyMonthOnlyRecordKeepsAttributionMonthAndMarksPendingVerify() {
        fixtureProject(9102, CODE, NAME);
        insertCustomerCombo(9102, "内容审核", "条", "标注", "1", "Q-01", "");
        Long legacyId = jdbc.queryForObject("insert into settle_customer "
                + "(project_id, period, amount_total, source) values (9102, '2026-10', 50, 'LEGACY') "
                + "returning id", Long.class);
        Map<String, Object> view = monthView(bizCookie(), CODE, "2026-10");
        assertThat(view).containsEntry("exists", true).containsEntry("total", "50.00")
                .containsEntry("needsVerify", true);
        Map<String, Object> period = periodsOf(view).get(0);
        assertThat(idOf(period)).isEqualTo(legacyId);
        assertThat(period).containsEntry("attributionMonth", "2026-10").containsEntry("startOn", "")
                .containsEntry("endOn", "").containsEntry("legacy", true).containsEntry("needsVerify", true);
        List<String> pending = (List<String>) period.get("pendingVerify");
        assertThat(pending).contains("startOn", "endOn", "owner", "customer");
        Map<String, Object> snap = (Map<String, Object>) period.get("snapshot");
        assertThat(snap).containsEntry("customerName", "").containsEntry("owner", "")
                .containsEntry("projectName", "");
        assertThat((List<String>) snap.get("owners")).isEmpty();
        Map<String, Object> month = monthRow(bizCookie(), CODE, "2026-10");
        assertThat(month).containsEntry("exists", true).containsEntry("total", "50.00")
                .containsEntry("periodCount", 1).containsEntry("needsVerify", true);
        // 已有存量记录的月份禁止再新增独立记录: 指向原记录, 数据不变
        String body = savePeriod(bizCookie(), CODE, "2026-10", "2026-10-01", "2026-10-07", lineOf(5));
        assertThat(code(body)).isEqualTo("STL-0063");
        assertThat(message(body)).contains("#" + legacyId).contains("2026-10");
        Map<String, Object> after = monthView(bizCookie(), CODE, "2026-10");
        assertThat(after).containsEntry("total", "50.00");
        assertThat(periodsOf(after)).hasSize(1);
    }

    private static final String PK1 = pricingKey("9201", "内容审核", "条", "Q-01", "含返工");
    private static final String PK2 = pricingKey("9202", "语音采集", "小时", "", "夜间");

    @Test
    void legacyLinesMergeByFiveTuple() {
        Long headerId = seedLegacyHeaderWithLines();
        assertThat(headerId).isPositive();
        Map<String, Object> view = rowsOf(getAs(bizCookie(),
                "/api/settleCustomer?project=" + CODE + "&month=2026-12"));
        assertThat(view).containsEntry("exists", true).containsEntry("total", "41.00")
                .containsEntry("needsVerify", true);
        List<Map<String, Object>> lines = linesOf(view);
        assertThat(lines).extracting(l -> l.get("pricingKey")).containsExactly(PK1, PK2);
        assertThat(lines.get(0)).containsEntry("customerStageId", "9201").containsEntry("stage", "标注")
                .containsEntry("ar", "1.5").containsEntry("qty", "6").containsEntry("amount", "39.00")
                .containsEntry("remark", "首行");
        assertThat(lines.get(1)).containsEntry("customerStageId", "9202").containsEntry("ar", "2")
                .containsEntry("qty", "1").containsEntry("amount", "2.00").containsEntry("remark", "");
        List<Map<String, Object>> periods = periodsOf(view);
        assertThat(periods).hasSize(1);
        assertThat(periods.get(0)).containsEntry("legacy", true).containsEntry("needsVerify", true)
                .containsEntry("startOn", "");
    }

    @Test
    void legacyRecordCorrectionFillsDatesAndNormalizesLinesWithReason() {
        Long headerId = seedLegacyHeaderWithLines();
        String biz = bizCookie();
        List<Map<String, Object>> lines = List.of(
                Map.of("pricingKey", PK1, "ar", 1.5, "qty", 3),
                Map.of("pricingKey", PK2, "ar", 2, "qty", 1));
        String noReason = postAs(biz, SAVE_URL, Map.of("project", CODE, "month", "2026-12",
                "startOn", "2026-12-01", "endOn", "2026-12-07", "recordId", headerId,
                "version", customerVersion(headerId), "lines", lines));
        assertThat(code(noReason)).isEqualTo("STL-0054");
        String save = postAs(biz, SAVE_URL, Map.of("project", CODE, "month", "2026-12",
                "startOn", "2026-12-01", "endOn", "2026-12-07", "recordId", headerId,
                "version", customerVersion(headerId),
                "reason", "补录起止日期并规范化明细", "lines", lines));
        assertThat(code(save)).isEqualTo("OK");
        assertThat(linesOf(dataOf(save))).extracting(l -> l.get("pricingKey")).containsExactly(PK1, PK2);
        assertThat(jdbc.queryForObject("select count(*) from settle_customer where deleted = false",
                Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from settle_customer_line where deleted = false",
                Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select count(*) from settle_customer_line where deleted = false "
                + "and pricing_key is null", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select amount_total::text from settle_customer where deleted = false",
                String.class)).isEqualTo("6.50");
    }

    private Long seedLegacyHeaderWithLines() {
        fixtureProject(9102, CODE, NAME);
        long a = insertCustomerCombo(9102, "内容审核", "条", "标注", "1.5", "Q-01", "含返工");
        long b = insertCustomerCombo(9102, "内容审核", "条", "质检", "9.5", "Q-01", "含返工");
        long c = insertCustomerCombo(9102, "语音采集", "小时", "采集", "2", null, "夜间");
        Long headerId = jdbc.queryForObject("insert into settle_customer "
                + "(project_id, period, amount_total, source) values (9102, '2026-12', 41, 'LEGACY') "
                + "returning id", Long.class);
        insertLegacyLine(headerId, a, "9201", "标注+质检", "标注", "内容审核", "条", "Q-01", "含返工",
                "1.5", "2", "3", "首行", 0);
        insertLegacyLine(headerId, b, "9201", "标注+质检", "质检", "内容审核", "条", "Q-01", "含返工",
                "9", "4", "36", "次行", 1);
        insertLegacyLine(headerId, c, "9202", "采集", "采集", "语音采集", "小时", null, "夜间",
                "2", "1", "2", null, 2);
        return headerId;
    }

    private void insertLegacyLine(Long headerId, long comboId, String csId, String csName, String stage,
            String type, String unit, String queue, String remark, String ar, String qty,
            String amount, String lineRemark, int sortNo) {
        jdbc.update("""
                insert into settle_customer_line (customer_id, combination_row_id, customer_stage_id,
                    customer_stage_name, stage, data_type, unit, queue, pricing_remark, ar_price,
                    qty, amount, remark, sort_no)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?::numeric, ?::numeric, ?::numeric, ?, ?)
                """, headerId, comboId, csId, csName, stage, type, unit, queue, remark, ar, qty,
                amount, lineRemark, sortNo);
    }


}
