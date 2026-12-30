package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 客户侧结算系数与奖惩 错误与边界实测套件 (test-plan.md C-xx)。
 * 只读/独立临时库, 不改生产业务代码; 发现缺陷以明确断言记录实际行为。
 */
@SuppressWarnings("unchecked")
class SettleCustomerCoefBonusAuditTest extends SettleNegativeAuditSupport {

    @Test
    @DisplayName("C-01..C-04/C-10 coef 非法值、类型混淆与 DoS")
    void customerCoefInvalidAndTypes() {
        fixtureProject(9102, "PRJ-CNEG-01", "系数负例项目");
        insertCustomerCombo(9102, "内容审核", "条", "标注", "10", "Q-01", "首采");
        String biz = bizCookie();

        for (Object badCoef : List.of(101, 1000, "9999999999999999999999999", -1, -100, 50.5, 0.1, "99.99", "1e-5", "1e1000000")) {
            String out = postAs(biz, SAVE_URL, detailBody("PRJ-CNEG-01", "2026-12-01", "2026-12-07",
                    List.of(line(PK1, 1, badCoef, 0))));
            assertThat(code(out)).as("coef=%s", badCoef).isEqualTo("STL-0011");
        }
        for (Object badCoef : List.of("abc", true, false, List.of(), Map.of("a", 1))) {
            String out = postAs(biz, SAVE_URL, detailBody("PRJ-CNEG-01", "2026-12-01", "2026-12-07",
                    List.of(line(PK1, 1, badCoef, 0))));
            assertThat(code(out)).as("coef=%s", badCoef).isEqualTo("STL-0005");
        }
    }

    @Test
    @DisplayName("C-05..C-09 bonus 类型混淆、等价/空白 coef 归一与溢出")
    void customerBonusValidationAndCoefNormalization() {
        fixtureProject(9102, "PRJ-CNEG-01", "系数负例项目");
        insertCustomerCombo(9102, "内容审核", "条", "标注", "10", "Q-01", "首采");
        String biz = bizCookie();

        for (Object badBonus : List.of("abc", true, false, List.of(), Map.of("a", 1))) {
            String out = postAs(biz, SAVE_URL, detailBody("PRJ-CNEG-01", "2026-12-01", "2026-12-07",
                    List.of(line(PK1, 1, 100, badBonus))));
            assertThat(code(out)).as("bonus=%s", badBonus).isEqualTo("STL-0005");
        }
        for (Object[] tc : new Object[][] {
                {"2026-12-01", "2026-12-01", "100.00", 100},
                {"2026-11-02", "2026-11-02", "0.0", 0},
                {"2026-10-03", "2026-10-03", "5e1", 50},
                {"2026-09-04", "2026-09-04", "   ", 100},
                {"2026-08-05", "2026-08-05", "", 100},
        }) {
            String out = postAs(biz, SAVE_URL, detailBody("PRJ-CNEG-01", (String) tc[0], (String) tc[1],
                    List.of(line(PK1, 1, tc[2], 0))));
            assertThat(code(out)).as("coef=%s", tc[2]).isEqualTo("OK");
            Map<String, Object> p = periodByStart(periodsOf(dataOf(out)), (String) tc[0]);
            assertThat(periodLinesOf(p).get(0)).containsEntry("coef", tc[3]);
        }
        // C-09 bonus 溢出 NUMERIC(16,2)
        String overflow = postAs(biz, SAVE_URL, detailBody("PRJ-CNEG-01", "2026-12-09", "2026-12-09",
                List.of(line(PK1, 1, 100, "99999999999999999.99"))));
        assertThat(code(overflow)).as("C-09 bonus溢出应返回业务错误码而非500").isNotEqualTo("SYS-500");
    }

    @Test
    @DisplayName("C-14..C-17 舍入边界与负合计拦截")
    void customerRoundingEdges() {
        fixtureProject(9102, "PRJ-CNEG-02", "舍入边界项目");
        insertCustomerCombo(9102, "内容审核", "条", "标注", "10", "Q-01", "首采");
        String biz = bizCookie();

        // C-14 bonus=-10.005 HALF_UP → -10.01 → total=-0.01 → STL-0062
        assertThat(code(postAs(biz, SAVE_URL, detailBody("PRJ-CNEG-02", "2026-12-01", "2026-12-01",
                List.of(line(PK1, 1, 100, "-10.005")))))).isEqualTo("STL-0062");
        // C-15 bonus=-10.004 HALF_UP → -10.00 → total=0.00 → OK
        String edgeZero = postAs(biz, SAVE_URL, detailBody("PRJ-CNEG-02", "2026-12-01", "2026-12-01",
                List.of(line(PK1, 1, 100, "-10.004"))));
        assertThat(code(edgeZero)).isEqualTo("OK");
        assertThat(periodLinesOf(periodByStart(periodsOf(dataOf(edgeZero)), "2026-12-01")).get(0))
                .containsEntry("bonus", "-10.00").containsEntry("finalAmount", "0.00");

        // C-16 qty=1, ar=10.01, coef=50 → scaled=5.005→5.01
        Map<String, Object> l16 = line(PK1, 1, 50, 0);
        l16.put("ar", "10.01");
        String halfUp = postAs(biz, SAVE_URL, detailBody("PRJ-CNEG-02", "2026-11-02", "2026-11-02", List.of(l16)));
        assertThat(code(halfUp)).isEqualTo("OK");
        assertThat(periodLinesOf(periodByStart(periodsOf(dataOf(halfUp)), "2026-11-02")).get(0))
                .containsEntry("finalAmount", "5.01");

        // C-17 qty=1, ar=1.005, coef=50 → 单次舍入 scaled=0.5025→0.50 (不再先舍入行金额)
        Map<String, Object> l17 = line(PK1, 1, 50, 0);
        l17.put("ar", "1.005");
        String singleRound = postAs(biz, SAVE_URL, detailBody("PRJ-CNEG-02", "2026-10-03", "2026-10-03", List.of(l17)));
        assertThat(code(singleRound)).isEqualTo("OK");
        assertThat(periodLinesOf(periodByStart(periodsOf(dataOf(singleRound)), "2026-10-03")).get(0))
                .containsEntry("amount", "1.005").containsEntry("finalAmount", "0.50");
    }

    @Test
    @DisplayName("C-20..C-26 负参数拦截顺序与单行负金额合法")
    void customerNegativeLineAndOrderChecks() {
        fixtureProject(9102, "PRJ-CNEG-02", "舍入边界项目");
        insertCustomerCombo(9102, "内容审核", "条", "标注", "10", "Q-01", "首采");
        insertCustomerCombo(9102, "语音采集", "小时", "采集", "1", null, "二采");
        String biz = bizCookie();

        // C-20 coef=0 + bonus=-0.01 → STL-0062
        assertThat(code(postAs(biz, SAVE_URL, detailBody("PRJ-CNEG-02", "2026-12-04", "2026-12-04",
                List.of(line(PK1, 10, 0, "-0.01")))))).isEqualTo("STL-0062");
        // C-24 负 qty + 正 bonus 抵消 → 仍先拒 STL-0023
        assertThat(code(postAs(biz, SAVE_URL, detailBody("PRJ-CNEG-02", "2026-12-04", "2026-12-04",
                List.of(line(PK1, -10, 100, 200)))))).isEqualTo("STL-0023");
        // C-25 负 ar + 正 bonus 抵消 → 仍先拒 STL-0005
        Map<String, Object> negAr = line(PK1, 10, 100, 200);
        negAr.put("ar", -1);
        assertThat(code(postAs(biz, SAVE_URL, detailBody("PRJ-CNEG-02", "2026-12-04", "2026-12-04",
                List.of(negAr))))).isEqualTo("STL-0005");

        // C-22 单行负 finalAmount 但整单 >= 0 (行1: 10-50=-40; 行2: 100) → 60.00 合法
        String negLineOk = postAs(biz, SAVE_URL, detailBody("PRJ-CNEG-02", "2026-12-05", "2026-12-05",
                List.of(line(PK1, 1, 100, -50), line(PK2, 100, 100, 0))));
        assertThat(code(negLineOk)).isEqualTo("OK");
        Map<String, Object> p22 = periodByStart(periodsOf(dataOf(negLineOk)), "2026-12-05");
        assertThat(p22).containsEntry("amount", "60.00");
        assertThat(periodLinesOf(p22).get(0)).containsEntry("finalAmount", "-40.00");
        // 检查调价历史是否顺利写入负 final_amount
        assertThat(jdbc.queryForObject("select count(*) from pricing_history where final_amount::text = '-40.00'",
                Integer.class)).isEqualTo(1);
    }

    @Test
    @DisplayName("C-27..C-34 敏感变更校验、幂等、明细备注须原因、非法更正不损旧行")
    void customerCorrectionSensitivityAndHistory() {
        fixtureProject(9102, "PRJ-CNEG-03", "更正负例项目");
        insertCustomerCombo(9102, "内容审核", "条", "标注", "10", "Q-01", "首采");
        String biz = bizCookie();

        String s0 = savePeriod(biz, "PRJ-CNEG-03", "2026-12", "2026-12-01", "2026-12-07",
                List.of(line(PK1, 0, 100, 0)));
        assertThat(code(s0)).isEqualTo("OK");
        Long id = idOf(periodsOf(dataOf(s0)).get(0));

        // C-29 金额 0，只把 coef 100 → 50，无原因 → STL-0054
        assertThat(code(savePeriod(biz, "PRJ-CNEG-03", "2026-12", "2026-12-01", "2026-12-07",
                List.of(line(PK1, 0, 50, 0)), id, null, null))).isEqualTo("STL-0054");

        // C-28 只改 bonus，无原因 → STL-0054
        assertThat(code(savePeriod(biz, "PRJ-CNEG-03", "2026-12", "2026-12-01", "2026-12-07",
                List.of(line(PK1, 0, 100, 5)), id, null, null))).isEqualTo("STL-0054");

        // C-30 未改直接重存 → OK, version 仍为 1
        String noop = savePeriod(biz, "PRJ-CNEG-03", "2026-12", "2026-12-01", "2026-12-07",
                List.of(line(PK1, 0, 100, 0)), id, null, null);
        assertThat(code(noop)).isEqualTo("OK");
        assertThat(periodsOf(dataOf(noop)).get(0)).containsEntry("version", 1);

        // C-31 只改明细备注无原因 → STL-0054; 带原因保存成功
        Map<String, Object> withRemark = line(PK1, 0, 100, 0);
        withRemark.put("remark", "仅备注");
        assertThat(code(savePeriod(biz, "PRJ-CNEG-03", "2026-12", "2026-12-01", "2026-12-07",
                List.of(withRemark), id, null, null))).isEqualTo("STL-0054");
        String rmOk = savePeriod(biz, "PRJ-CNEG-03", "2026-12", "2026-12-01", "2026-12-07",
                List.of(withRemark), id, null, "补充明细备注");
        assertThat(code(rmOk)).isEqualTo("OK");
        assertThat(periodsOf(dataOf(rmOk)).get(0)).containsEntry("version", 2);

        // C-32 带原因但 coef 非法 → STL-0011 且旧行完好
        assertThat(code(savePeriod(biz, "PRJ-CNEG-03", "2026-12", "2026-12-01", "2026-12-07",
                List.of(line(PK1, 0, 101, 0)), id, null, "坏参数"))).isEqualTo("STL-0011");
        assertThat(jdbc.queryForObject("select count(*) from settle_customer_line where customer_id = ? and deleted = false",
                Integer.class, id)).isEqualTo(1);
    }

    @Test
    @DisplayName("C-36 存量同月多期同系数聚合: 计算依据逐期舍入求和, 无 1 分内部矛盾")
    void customerMultiPeriodSameCoefCalcBasisConsistent() {
        fixtureProject(9102, "PRJ-CNEG-05", "多期同系数");
        long combo = insertCustomerCombo(9102, "内容审核", "条", "标注", "1.0050", "Q-01", "首采");
        long p1 = insertLegacyPeriod(9102, "2026-12", "2026-12-01", "2026-12-10", "0.50",
                "detail", "2026-12-01 09:00");
        insertLegacyPeriodLine(p1, combo, PK1, "标注", "1.0050", "1", "1.005", "50", "0", "0.50", 0);
        long p2 = insertLegacyPeriod(9102, "2026-12", "2026-12-11", "2026-12-20", "0.50",
                "detail", "2026-12-11 09:00");
        insertLegacyPeriodLine(p2, combo, PK1, "标注", "1.0050", "1", "1.005", "50", "0", "0.50", 0);
        Map<String, Object> view = monthView(bizCookie(), "PRJ-CNEG-05", "2026-12");
        Map<String, Object> line0 = linesOf(view).get(0);
        Map<String, Object> calc0 = (Map<String, Object>) line0.get("calc");
        assertThat(view).containsEntry("total", "1.00");
        assertThat(line0).containsEntry("finalAmount", "1.00");
        assertThat(calc0).containsEntry("scaledPreRound", "1.00")
                .containsEntry("roundedAmount", "1.00").containsEntry("finalAmount", "1.00");
    }

    @Test
    @DisplayName("C-37 客户结算更正版本号乐观校验: 旧版本拒绝且不覆盖")
    void customerCorrectionVersionConflict() {
        fixtureProject(9102, "PRJ-CNEG-06", "版本冲突");
        insertCustomerCombo(9102, "内容审核", "条", "标注", "10", "Q-01", "首采");
        String biz = bizCookie();
        String first = savePeriod(biz, "PRJ-CNEG-06", "2026-12", "2026-12-01", "2026-12-07",
                List.of(line(PK1, 1, 100, 0)));
        assertThat(code(first)).isEqualTo("OK");
        Long id = idOf(periodsOf(dataOf(first)).get(0));
        String ok = savePeriodWithVersion(biz, "2026-12-01", List.of(line(PK1, 2, 100, 0)), id, 1);
        assertThat(code(ok)).isEqualTo("OK");
        String stale = savePeriodWithVersion(biz, "2026-12-01", List.of(line(PK1, 9, 100, 0)), id, 1);
        assertThat(code(stale)).isEqualTo("STL-0071");
        assertThat(jdbc.queryForObject("select amount_total::text from settle_customer where id = ?",
                String.class, id)).isEqualTo("20.00");
    }

    private String savePeriodWithVersion(String biz, String startOn, List<Map<String, Object>> lines,
            Long recordId, int version) {
        Map<String, Object> body = detailBody("PRJ-CNEG-06", startOn, "2026-12-07", lines);
        body.put("recordId", recordId);
        body.put("reason", "客户复核后更正");
        body.put("version", version);
        return postAs(biz, SAVE_URL, body);
    }

    @Test
    @DisplayName("C-38 客户结算更正必须带版本: 缺版本按 STL-0071 拒绝且不覆盖")
    void customerCorrectionMissingVersionRejected() {
        fixtureProject(9102, "PRJ-CNEG-07", "缺版本拒绝");
        insertCustomerCombo(9102, "内容审核", "条", "标注", "10", "Q-01", "首采");
        String biz = bizCookie();
        String first = savePeriod(biz, "PRJ-CNEG-07", "2026-12", "2026-12-01", "2026-12-07",
                List.of(line(PK1, 1, 100, 0)));
        assertThat(code(first)).isEqualTo("OK");
        Long id = idOf(periodsOf(dataOf(first)).get(0));
        Map<String, Object> body = detailBody("PRJ-CNEG-07", "2026-12-01", "2026-12-07",
                List.of(line(PK1, 9, 100, 0)));
        body.put("recordId", id);
        body.put("reason", "缺版本拒绝");
        String missing = postAs(biz, SAVE_URL, body);
        assertThat(code(missing)).isEqualTo("STL-0071");
        assertThat(jdbc.queryForObject("select amount_total::text from settle_customer where id = ?",
                String.class, id)).isEqualTo("10.00");
    }

    @Test
    @DisplayName("C-35 存量同月多期不同系数聚合: 核对后端 view.total、line.coef、line.finalAmount 与 line.calc")
    void customerMultiPeriodDifferentCoefAggregation() {
        fixtureProject(9102, "PRJ-CNEG-04", "多期不同系数");
        long combo = insertCustomerCombo(9102, "内容审核", "条", "标注", "1", "Q-01", "首采");
        // P1: 100*1=100, coef=80 → final=80
        long p1 = insertLegacyPeriod(9102, "2026-12", "2026-12-01", "2026-12-10", "80.00",
                "detail", "2026-12-01 09:00");
        insertLegacyPeriodLine(p1, combo, PK1, "标注", "1", "100", "100", "80", "0", "80", 0);
        // P2: 100*1=100, coef=100 → final=100
        long p2 = insertLegacyPeriod(9102, "2026-12", "2026-12-11", "2026-12-20", "100.00",
                "detail", "2026-12-11 09:00");
        insertLegacyPeriodLine(p2, combo, PK1, "标注", "1", "100", "100", "100", "0", "100", 0);
        Map<String, Object> view = monthView(bizCookie(), "PRJ-CNEG-04", "2026-12");
        Map<String, Object> line0 = linesOf(view).get(0);
        Map<String, Object> calc0 = (Map<String, Object>) line0.get("calc");
        assertThat(view).containsEntry("total", "180.00");
        assertThat(line0).containsEntry("amount", "200.00").containsEntry("finalAmount", "180.00");
        // 核对 calc 是否与聚合行自洽 (预期暴露仅取首期 calc 的失真)
        assertThat(calc0).as("C-35 多期聚合行 calc.finalAmount 与 line.finalAmount 不一致")
                .containsEntry("finalAmount", "180.00");
    }
}
