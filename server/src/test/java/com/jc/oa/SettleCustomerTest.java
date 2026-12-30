package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 客户结算服务端验收 (docs/任务计划-客户对账改版-2026-12-22.md §3.1 S1/S2/S3/S8/S9):
 * 模板按 pricingKey 5 元组分组 / 保存一计价行一快照 / 存量旧行按 5 元组归并 / 权限闸 / 非法输入拒码。
 */
@SuppressWarnings("unchecked")
class SettleCustomerTest extends SettleCustomerTestSupport {

    private static final String CODE = "PRJ-CUST-1218";
    private static final String NAME = "客户结算项目";
    private static final String SAVE_URL = "/api/settle/customer-save";
    private static final String PK1 = pricingKey("9201", "内容审核", "条", "Q-01", "含返工");
    private static final String PK2 = pricingKey("9202", "语音采集", "小时", "", "夜间");
    private static final String PK3 = pricingKey("9202", "内容审核", "条", "", "");

    @Test
    void templateGroupsByPricingKey() {
        fixtureProject(9102, CODE, NAME);
        insertCustomerCombo(9102, "内容审核", "条", "标注", "1.5", "Q-01", "含返工");
        insertCustomerCombo(9102, "内容审核", "条", "质检", "9.5", "Q-01", "含返工");
        insertCustomerCombo(9102, "语音采集", "小时", "采集", "2", null, "夜间");
        String body = getAs(bizCookie(), "/api/settleCustomer?project=" + CODE + "&month=2026-12");
        assertThat(code(body)).isEqualTo("OK");
        Map<String, Object> view = rowsOf(body);
        assertThat(view.keySet()).containsExactly("project", "projectName", "month", "exists", "entered",
                "total", "lines", "apply", "supplierTotal", "supplierLines", "pendingTotal",
                "customerCycle", "periods", "needsVerify", "pricingOptions");
        assertThat(view).containsEntry("project", CODE).containsEntry("projectName", NAME)
                .containsEntry("month", "2026-12").containsEntry("exists", false)
                .containsEntry("entered", false).containsEntry("total", "0.00")
                .containsEntry("apply", null).containsEntry("supplierTotal", "0.00")
                .containsEntry("needsVerify", false);
        assertThat((List<Object>) view.get("periods")).isEmpty();
        assertThat((Map<String, Object>) view.get("customerCycle"))
                .containsEntry("type", "monthly").containsEntry("label", "自然月结");
        assertThat((List<Object>) view.get("supplierLines")).isEmpty();
        List<Map<String, Object>> lines = linesOf(view);
        assertThat(lines).hasSize(2);
        assertThat(lines).extracting(l -> l.get("pricingKey")).containsExactly(PK1, PK2);
        assertThat(lines.get(0).keySet()).containsExactly("id", "customerPricingId", "pricingKey",
                "customerStageId", "customerStageName", "stage", "type", "unit", "queue",
                "pricingRemark", "ar", "qty", "amount", "coef", "bonus", "finalAmount", "remark",
                "supplierTotal", "diff", "details", "calc");
        assertThat(lines.get(0)).containsEntry("customerStageId", "9201")
                .containsEntry("customerStageName", "标注+质检").containsEntry("stage", "标注")
                .containsEntry("type", "内容审核").containsEntry("unit", "条")
                .containsEntry("queue", "Q-01").containsEntry("pricingRemark", "含返工")
                .containsEntry("ar", "1.5").containsEntry("qty", "0").containsEntry("amount", "0.00")
                .containsEntry("remark", "");
        assertThat(lines.get(1)).containsEntry("customerStageId", "9202")
                .containsEntry("customerStageName", "采集").containsEntry("stage", "采集")
                .containsEntry("type", "语音采集").containsEntry("unit", "小时")
                .containsEntry("queue", "").containsEntry("pricingRemark", "夜间")
                .containsEntry("ar", "2").containsEntry("qty", "0").containsEntry("amount", "0.00");
    }

    @Test
    void saveWritesOneSnapshotPerPricingKey() {
        fixtureProject(9102, CODE, NAME);
        long a = insertCustomerCombo(9102, "内容审核", "条", "标注", "1.5", "Q-01", "含返工");
        insertCustomerCombo(9102, "内容审核", "条", "质检", "9.5", "Q-01", "含返工");
        insertCustomerCombo(9102, "语音采集", "小时", "采集", "2", null, "夜间");
        long d = insertCustomerCombo(9102, "内容审核", "条", "采集", null, null, null);
        String body = postAs(bizCookie(), SAVE_URL, Map.of("project", CODE, "month", "2026-12",
                "startOn", "2026-12-01", "endOn", "2026-12-07", "lines", List.of(
                        Map.of("pricingKey", PK1, "ar", 1.25, "qty", 3.3, "remark", " 加急 "),
                        Map.of("pricingKey", PK3, "ar", "", "qty", 1, "remark", "  "))));
        assertThat(code(body)).isEqualTo("OK");
        Map<String, Object> view = dataOf(body);
        assertThat(view.keySet()).containsExactly("project", "projectName", "month", "exists", "entered",
                "total", "lines", "apply", "supplierTotal", "supplierLines", "pendingTotal",
                "customerCycle", "periods", "needsVerify", "pricingOptions");
        assertThat(view).containsEntry("exists", true).containsEntry("entered", true)
                .containsEntry("month", "2026-12").containsEntry("total", "4.13");
        List<Map<String, Object>> lines = linesOf(view);
        assertThat(lines).extracting(l -> l.get("pricingKey")).containsExactly(PK1, PK3);
        assertThat(lines.get(0)).containsEntry("ar", "1.25").containsEntry("qty", "3.3")
                .containsEntry("amount", "4.125").containsEntry("finalAmount", "4.13")
                .containsEntry("remark", "加急")
                .containsEntry("stage", "标注").containsEntry("customerStageId", "9201")
                .containsEntry("queue", "Q-01").containsEntry("pricingRemark", "含返工");
        assertThat(lines.get(1)).containsEntry("ar", "").containsEntry("qty", "1")
                .containsEntry("amount", "0.00").containsEntry("remark", "");
        assertSavedRows(a, d);
    }

    private void assertSavedRows(long a, long d) {
        assertThat(jdbc.queryForObject("select count(*) from settle_customer where deleted = false",
                Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select amount_total::text from settle_customer where deleted = false",
                String.class)).isEqualTo("4.13");
        assertThat(jdbc.queryForObject("select count(*) from settle_customer_line where deleted = false",
                Integer.class)).isEqualTo(2);
        Map<String, Object> row = jdbc.queryForMap("select combination_row_id, stage, queue, "
                + "pricing_remark, remark, amount::text as amount from settle_customer_line "
                + "where pricing_key = ? and deleted = false", PK1);
        assertThat(((Number) row.get("combination_row_id")).longValue()).isEqualTo(a);
        assertThat(row).containsEntry("stage", "标注").containsEntry("queue", "Q-01")
                .containsEntry("pricing_remark", "含返工").containsEntry("remark", "加急")
                .containsEntry("amount", "4.125000000000");
        assertThat(jdbc.queryForObject("select combination_row_id from settle_customer_line "
                + "where pricing_key = ? and deleted = false", Long.class, PK3)).isEqualTo(d);
        assertThat(jdbc.queryForObject("select count(*) from settle_customer_line where deleted = false "
                + "and pricing_key is null", Integer.class)).isZero();
    }

    @Test
    void sameMonthSecondRecordRejectedAndDifferentMonthAllowed() {
        fixtureProject(9102, CODE, NAME);
        insertCustomerCombo(9102, "内容审核", "条", "标注", "1.5", "Q-01", "含返工");
        insertCustomerCombo(9102, "内容审核", "条", "质检", "9.5", "Q-01", "含返工");
        insertCustomerCombo(9102, "语音采集", "小时", "采集", "2", null, "夜间");
        String biz = bizCookie();
        assertThat(code(postAs(biz, SAVE_URL, Map.of("project", CODE, "month", "2026-12",
                "startOn", "2026-12-01", "endOn", "2026-12-07",
                "lines", List.of(Map.of("pricingKey", PK1, "ar", 1.5, "qty", 2)))))).isEqualTo("OK");
        String dup = postAs(biz, SAVE_URL, Map.of("project", CODE, "month", "2026-12",
                "startOn", "2026-12-08", "endOn", "2026-12-14",
                "lines", List.of(Map.of("pricingKey", PK1, "ar", 1.5, "qty", 99))));
        assertThat(code(dup)).isEqualTo("STL-0063");
        assertThat(jdbc.queryForObject("select count(*) from settle_customer where deleted = false",
                Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select sum(amount_total)::text from settle_customer "
                + "where deleted = false", String.class)).isEqualTo("3.00");
        // 不同归属月独立录入: 原模板快照与金额口径保留
        String body = postAs(biz, SAVE_URL, Map.of("project", CODE, "month", "2026-11",
                "startOn", "2026-11-01", "endOn", "2026-11-07",
                "lines", List.of(Map.of("pricingKey", PK1, "ar", 1.5, "qty", 4))));
        assertThat(code(body)).isEqualTo("OK");
        Map<String, Object> view = dataOf(body);
        assertThat(view).containsEntry("month", "2026-11").containsEntry("total", "6.00");
        assertThat((List<Object>) view.get("periods")).hasSize(1);
        assertThat(linesOf(view)).extracting(l -> l.get("pricingKey")).containsExactly(PK1);
        assertThat(jdbc.queryForObject("select count(*) from settle_customer where deleted = false",
                Integer.class)).isEqualTo(2);
    }

    @Test
    void snapshotSurvivesConfigChangeAndNewMonthReadsNewConfig() {
        fixtureProject(9102, CODE, NAME);
        long a = insertCustomerCombo(9102, "内容审核", "条", "标注", "1.5", "Q-01", "含返工");
        insertCustomerCombo(9102, "内容审核", "条", "质检", "9.5", "Q-01", "含返工");
        insertCustomerCombo(9102, "语音采集", "小时", "采集", "2", null, "夜间");
        String biz = bizCookie();
        assertThat(code(postAs(biz, SAVE_URL, Map.of("project", CODE, "month", "2026-12",
                "startOn", "2026-12-01", "endOn", "2026-12-07",
                "lines", List.of(Map.of("pricingKey", PK1, "ar", 1.5, "qty", 2)))))).isEqualTo("OK");
        jdbc.update("update prj_pricing set ar_price = 9 where id = ?", a);
        Map<String, Object> old = rowsOf(getAs(biz, "/api/settleCustomer?project=" + CODE + "&month=2026-12"));
        assertThat(linesOf(old).get(0)).containsEntry("pricingKey", PK1).containsEntry("ar", "1.5")
                .containsEntry("amount", "3.00");
        Map<String, Object> fresh = rowsOf(
                getAs(biz, "/api/settleCustomer?project=" + CODE + "&month=2026-11"));
        assertThat(fresh).containsEntry("exists", false);
        assertThat(linesOf(fresh).get(0)).containsEntry("pricingKey", PK1).containsEntry("ar", "9")
                .containsEntry("qty", "0");
    }

    @Test
    void bizOwnerAndAdminAllowedNonBizRejected() {
        fixtureProject(9102, CODE, NAME);
        String path = "/api/settleCustomer?project=" + CODE + "&month=2026-12";
        String months = "/api/settleCustomerMonths?project=" + CODE;
        String biz = bizCookie();
        assertThat(code(getAs(cookie, path))).isEqualTo("OK");
        assertThat(rowsOf(getAs(cookie, path))).containsEntry("exists", false);
        assertThat(code(getAs(cookie, months))).isEqualTo("OK");
        assertThat(code(getAs(biz, path))).isEqualTo("OK");
        assertThat(code(getAs(biz, months))).isEqualTo("OK");
        String pm = pmCookie();
        String emp = employeeCookie();
        for (String denied : List.of(pm, emp)) {
            assertThat(code(getAs(denied, path))).isEqualTo("STL-0041");
            assertThat(code(getAs(denied, months))).isEqualTo("STL-0041");
            assertThat(code(getAs(denied, "/api/settleBizSummary?project=" + CODE + "&month=2026-12")))
                    .isEqualTo("STL-0041");
            assertThat(code(postAs(denied, SAVE_URL, Map.of("project", CODE,
                    "month", "2026-12", "lines", List.of())))).isEqualTo("STL-0041");
        }
    }

    @Test
    void supplierSessionGetsNoRowsOnReadsAndWriteRejected() {
        insertSup(9198, "客户结算供应商甲", "联系人甲", "4402****9198");
        fixtureProject(9102, CODE, NAME);
        String sup = supplierCookie(9198);
        for (String path : List.of("/api/settleCustomer?project=" + CODE + "&month=2026-12",
                "/api/settleCustomerMonths?project=" + CODE,
                "/api/settleProjectSummary?project=" + CODE + "&month=2026-12",
                "/api/settleBizSummary?project=" + CODE + "&month=2026-12")) {
            String body = getAs(sup, path);
            assertThat(code(body)).isEqualTo("OK");
            assertThat(JsonPath.parse(body).read("$.data.rows", Object.class)).isNull();
        }
        assertThat(code(postAs(sup, SAVE_URL, Map.of("project", CODE,
                "month", "2026-12", "lines", List.of())))).isEqualTo("STL-0041");
    }

    @Test
    void futureMonthMalformedAndMissingProjectRejected() {
        fixtureProject(9102, CODE, NAME);
        String biz = bizCookie();
        assertThat(save(biz, "2999-01", List.of())).isEqualTo("STL-0042");
        assertThat(save(biz, "2026-13", List.of())).isEqualTo("STL-0005");
        assertThat(save(biz, "abc", List.of())).isEqualTo("STL-0005");
        assertThat(code(postAs(biz, SAVE_URL, Map.of("project", "PRJ-NOPE", "month", "2026-12",
                "lines", List.of())))).isEqualTo("STL-0005");
        assertThat(code(getAs(biz, "/api/settleCustomer?project=" + CODE + "&month=2026-13")))
                .isEqualTo("STL-0005");
        assertThat(code(getAs(biz, "/api/settleCustomer?project=PRJ-NOPE&month=2026-12")))
                .isEqualTo("STL-0005");
        assertThat(code(getAs(biz, "/api/settleCustomerMonths?project=PRJ-NOPE"))).isEqualTo("STL-0005");
        assertThat(code(getAs(biz, "/api/settleCustomerMonths"))).isEqualTo("STL-0005");
        assertThat(jdbc.queryForObject("select count(*) from settle_customer", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from settle_customer_line", Integer.class)).isZero();
    }

    private String save(String biz, String month, List<Map<String, Object>> lines) {
        return code(postAs(biz, SAVE_URL, Map.of("project", CODE, "month", month,
                "startOn", month + "-01", "endOn", month + "-07", "lines", lines)));
    }

    @Test
    void unknownPricingKeyAndNegativeValuesRejected() {
        fixtureProject(9102, CODE, NAME);
        insertCustomerCombo(9102, "内容审核", "条", "标注", "1.5", "Q-01", "含返工");
        String biz = bizCookie();
        assertThat(save(biz, List.of(Map.of("pricingKey", pricingKey("9201", "内容审核", "条", "Q-99", ""),
                "qty", 1)))).isEqualTo("STL-0005");
        assertThat(save(biz, List.of(Map.of("pricingKey", PK1, "qty", -1)))).isEqualTo("STL-0023");
        assertThat(save(biz, List.of(Map.of("pricingKey", PK1, "ar", -1, "qty", 1))))
                .isEqualTo("STL-0005");
        assertThat(save(biz, List.of(Map.of("pricingKey", PK1, "ar", "abc", "qty", 1))))
                .isEqualTo("STL-0005");
        assertThat(jdbc.queryForObject("select count(*) from settle_customer", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from settle_customer_line", Integer.class)).isZero();
    }

    private String save(String biz, List<Map<String, Object>> lines) {
        return save(biz, "2026-12", lines);
    }
}
