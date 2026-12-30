package com.jc.oa;

import com.jc.oa.common.base.OaTime;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 拆批与成单存量坏行集成测试: 逐张申请按各自付款方式拆月中/月末后汇总 (混合写法);
 * 单一方式 (月中/月末/各半 × 15 号前后) 不回归; 金额合计不大于 0 的已结算申请成单前点名拒。
 */
class SettleSplitAndBadRowTest extends SettleChainSupport {

    @BeforeEach
    void seedFixtures() {
        insertSup(9101, "拆批供应商", "张三", "4402****9101");
        insertProject(9101, "PRJ-SP", "拆批项目");
    }

    @Test
    void mixedWaysSumPerApplyAndMixedNote() {
        OaTime.pinForTest(LocalDateTime.of(2026, 12, 10, 12, 0));
        apply(9301, "SA-2612-S01", "100", 1, "2026-12");
        apply(9302, "SA-2612-S02", "200", 2, "2026-12");
        apply(9303, "SA-2612-S03", "300", 3, "2026-12");
        String out = post("/api/settle/bill-generate", Map.of("sup", "S-9101", "acct", "4402****9101"));
        assertThat(code(out)).isEqualTo("OK");
        Map<String, Object> bill = created(out, "2026-12");
        assertThat(bill).containsEntry("amount", "600.00").containsEntry("mid", "250.00").containsEntry("end", "350.00")
                .containsEntry("batchNote", "月中 250 · 月末 350（按各申请付款方式拆批）");
        assertThat(new java.math.BigDecimal(String.valueOf(bill.get("mid")))
                .add(new java.math.BigDecimal(String.valueOf(bill.get("end")))))
                .isEqualByComparingTo(String.valueOf(bill.get("amount")));
    }

    @Test
    void oddCentHalfGoesToMidBatch() {
        OaTime.pinForTest(LocalDateTime.of(2026, 12, 10, 12, 0));
        apply(9301, "SA-2612-H01", "100.01", 3, "2027-03");
        String out = post("/api/settle/bill-generate", Map.of("sup", "S-9101", "acct", "4402****9101"));
        assertThat(code(out)).isEqualTo("OK");
        assertThat(created(out, "2027-03")).containsEntry("amount", "100.01")
                .containsEntry("mid", "50.01").containsEntry("end", "50.00");
    }

    @Test
    void singleWayBefore15KeepsExistingNotes() {
        OaTime.pinForTest(LocalDateTime.of(2026, 12, 10, 12, 0));
        apply(9301, "SA-2612-S11", "100", 1, "2027-01");
        apply(9302, "SA-2612-S12", "200", 2, "2027-02");
        apply(9303, "SA-2612-S13", "300", 3, "2027-03");
        String out = post("/api/settle/bill-generate", Map.of("sup", "S-9101", "acct", "4402****9101"));
        assertThat(code(out)).isEqualTo("OK");
        assertThat(created(out, "2027-01")).containsEntry("mid", "100.00").containsEntry("end", "0.00")
                .containsEntry("batchNote", "月中全付（2027-01-15）");
        assertThat(created(out, "2027-02")).containsEntry("mid", "0.00").containsEntry("end", "200.00")
                .containsEntry("batchNote", "月末全付（2027-02-28）");
        assertThat(created(out, "2027-03")).containsEntry("mid", "150.00").containsEntry("end", "150.00")
                .containsEntry("batchNote", "月中月末各半 · 月中批 2027-03-15 · 月末批 2027-03-31");
    }

    @Test
    void singleWayAfter15MergesMidIntoEnd() {
        OaTime.pinForTest(LocalDateTime.of(2026, 12, 20, 12, 0));
        apply(9301, "SA-2612-S21", "100", 1, "2026-12");
        apply(9302, "SA-2612-S22", "200", 3, "2026-12");
        // 两家分组: 改第二张付款公司 id/name 使同月拆成两张单 (分组键 = 付款月×打款公司)
        jdbc.update("update settle_apply set payer_id = 2, payer_name = '毕节嘉创' where id = 9302");
        String out = post("/api/settle/bill-generate", Map.of("sup", "S-9101", "acct", "4402****9101"));
        assertThat(code(out)).isEqualTo("OK");
        List<Map<String, Object>> bills = createdList(out);
        assertThat(bills).hasSize(2);
        Map<String, Object> midAll = bills.stream().filter(b -> "镇江嘉创".equals(b.get("payer")))
                .findFirst().orElseThrow();
        assertThat(midAll).containsEntry("mid", "0.00").containsEntry("end", "100.00")
                .containsEntry("batchNote", "月中全付，但付款月 2026-12 的 15 号已过，并入月末批（2026-12-31）");
        Map<String, Object> half = bills.stream().filter(b -> "毕节嘉创".equals(b.get("payer")))
                .findFirst().orElseThrow();
        assertThat(half).containsEntry("mid", "0.00").containsEntry("end", "200.00")
                .containsEntry("batchNote", "月中月末各半，但付款月 2026-12 的 15 号已过，月中那一半并入月末批（2026-12-31）");
    }

    @Test
    void earlierPayMonthTreatsMidBatchAsGone() {
        OaTime.pinForTest(LocalDateTime.of(2026, 12, 10, 12, 0));
        apply(9301, "SA-2612-E01", "100", 1, "2026-11");
        apply(9302, "SA-2612-E02", "200", 3, "2026-11");
        jdbc.update("update settle_apply set payer_id = 2, payer_name = '毕节嘉创' where id = 9302");
        String out = post("/api/settle/bill-generate", Map.of("sup", "S-9101", "acct", "4402****9101"));
        assertThat(code(out)).isEqualTo("OK");
        List<Map<String, Object>> bills = createdList(out);
        Map<String, Object> midAll = bills.stream().filter(b -> "镇江嘉创".equals(b.get("payer")))
                .findFirst().orElseThrow();
        assertThat(midAll).containsEntry("mid", "0.00").containsEntry("end", "100.00")
                .containsEntry("batchNote", "月中全付，但付款月 2026-11 的 15 号已过，并入月末批（2026-11-30）");
        Map<String, Object> half = bills.stream().filter(b -> "毕节嘉创".equals(b.get("payer")))
                .findFirst().orElseThrow();
        assertThat(half).containsEntry("mid", "0.00").containsEntry("end", "200.00")
                .containsEntry("batchNote", "月中月末各半，但付款月 2026-11 的 15 号已过，月中那一半并入月末批（2026-11-30）");
    }

    @Test
    void badSettledApplyNamesCodeAndRejectsWholeGeneration() {
        apply(9301, "SA-2612-S31", "0", 1, "2026-12");
        apply(9302, "SA-2612-S32", "100", 1, "2026-12");
        String out = post("/api/settle/bill-generate", Map.of("sup", "S-9101", "acct", "4402****9101"));
        assertThat(code(out)).isEqualTo("STL-0046");
        assertThat(message(out)).isEqualTo("结算申请 SA-2612-S31 金额合计不大于 0，无法成单，请先驳回该申请");
        assertThat(jdbc.queryForObject("select count(*) from settle_bill", Integer.class)).isZero();
    }

    private void apply(long id, String code, String amount, int payWay, String payMonth) {
        insertApply(id, code, 9101, "拆批供应商", 9101, "2026-11", 5, 1, "镇江嘉创", payWay, amount);
        jdbc.update("update settle_apply set pay_month = ? where id = ?", payMonth, id);
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> createdList(String out) {
        return com.jayway.jsonpath.JsonPath.parse(out).read("$.data.created");
    }

    private Map<String, Object> created(String out, String payMonth) {
        return createdList(out).stream().filter(b -> payMonth.equals(b.get("payMonth")))
                .findFirst().orElseThrow();
    }
}
