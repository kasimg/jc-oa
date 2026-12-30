package com.jc.oa;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 客户结算明细行身份验收 (审计修复 01): 无行 id 一律新建, 新行排在既有行前/删旧建新均不串位,
 * 新行取当前计价条件与提交单价, 原位更正刷新更新人.
 */
@SuppressWarnings("unchecked")
class SettleCustomerLineIdentityTest extends SettleCustomerPeriodTestSupport {

    private static final String CODE = "PRJ-ID-01";
    private static final String NAME = "行身份项目";

    /** 客户计价行不在 SettleTestSupport 公共清理表内, 本类自清防止同 JVM 其它用例串模板 */
    @BeforeEach
    void cleanPricingBefore() {
        jdbc.update("delete from prj_customer_pricing where project_id between 9100 and 9199");
    }

    @AfterEach
    void cleanPricingAfter() {
        jdbc.update("delete from prj_customer_pricing where project_id between 9100 and 9199");
    }

    private long seedPricingRow(String ar) {
        fixtureProject(9102, CODE, NAME);
        return jdbc.queryForObject("""
                insert into prj_customer_pricing (project_id, customer_stage_id, data_type, unit,
                    queue, remark, ar_price, sort_no)
                values (9102, 9201, '内容审核', '条', 'Q-01', '含返工', ?::numeric, 0)
                returning id
                """, Long.class, ar);
    }

    private static Map<String, Object> line(long cpId, Object ar, Object qty, String remark) {
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("customerPricingId", String.valueOf(cpId));
        line.put("ar", ar);
        line.put("qty", qty);
        line.put("remark", remark);
        return line;
    }

    private static Map<String, Object> lineWithId(Object id, long cpId, Object ar, Object qty,
            String remark) {
        Map<String, Object> line = line(cpId, ar, qty, remark);
        line.put("id", id);
        return line;
    }

    private static List<Map<String, Object>> linesOfPeriod(Map<String, Object> view) {
        return periodLinesOf(periodsOf(view).get(0));
    }

    @Test
    void newLineBeforeExistingKeepsBothIdentitiesAndConditions() {
        long cpId = seedPricingRow("10");
        String biz = bizCookie();
        String saved = savePeriod(biz, CODE, "2026-12", "2026-12-01", "2026-12-31",
                List.of(line(cpId, 10, 300, "第一批")));
        assertThat(code(saved)).as(saved).isEqualTo("OK");
        Map<String, Object> view = dataOf(saved);
        Long periodId = idOf(periodsOf(view).get(0));
        Object oldId = linesOfPeriod(view).get(0).get("id");
        jdbc.update("update prj_customer_pricing set queue = 'Q-02', remark = '新条件', "
                + "ar_price = 12 where id = ?", cpId);

        String corrected = savePeriod(biz, CODE, "2026-12", "2026-12-01", "2026-12-31",
                List.of(line(cpId, 15, 50, "新增前置"),
                        lineWithId(oldId, cpId, 10, 350, "第一批补录")),
                periodId, null, "调整顺序并新增");
        assertThat(code(corrected)).as(corrected).isEqualTo("OK");
        Map<String, Object> afterView = dataOf(corrected);
        assertThat(afterView).containsEntry("total", "4250.00");
        List<Map<String, Object>> after = linesOfPeriod(afterView);
        assertThat(after).hasSize(2);
        assertThat(after.get(0).get("id")).isNotEqualTo(oldId);
        assertThat(after.get(0)).containsEntry("qty", "50").containsEntry("ar", "15")
                .containsEntry("amount", "750.00").containsEntry("remark", "新增前置")
                .containsEntry("queue", "Q-02").containsEntry("pricingRemark", "新条件");
        assertThat(after.get(1)).containsEntry("id", oldId).containsEntry("qty", "350")
                .containsEntry("ar", "10").containsEntry("amount", "3500.00")
                .containsEntry("queue", "Q-01").containsEntry("pricingRemark", "含返工");
        assertThat(jdbc.queryForObject("select count(*) from settle_customer_line where customer_id = ? "
                + "and deleted = false", Integer.class, periodId)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select count(*) from settle_customer_line where customer_id = ? "
                + "and deleted = true", Integer.class, periodId)).isZero();
    }

    @Test
    void deleteOldLineAndAddNewUsesCurrentConditionsAndSubmittedPrice() {
        long cpId = seedPricingRow("10");
        String biz = bizCookie();
        String saved = savePeriod(biz, CODE, "2026-12", "2026-12-01", "2026-12-31",
                List.of(line(cpId, 10, 100, "旧批次")));
        assertThat(code(saved)).as(saved).isEqualTo("OK");
        Map<String, Object> view = dataOf(saved);
        Long periodId = idOf(periodsOf(view).get(0));
        Map<String, Object> old = linesOfPeriod(view).get(0);
        Object oldId = old.get("id");
        jdbc.update("update prj_customer_pricing set queue = 'Q-NEW', remark = '新备注', "
                + "ar_price = 15 where id = ?", cpId);

        Map<String, Object> replacement = line(cpId, 13, 40, "新批次");
        replacement.put("pricingKey", old.get("pricingKey"));
        String corrected = savePeriod(biz, CODE, "2026-12", "2026-12-01", "2026-12-31",
                List.of(replacement), periodId, null, "删旧建新");
        assertThat(code(corrected)).as(corrected).isEqualTo("OK");
        Map<String, Object> afterView = dataOf(corrected);
        assertThat(afterView).containsEntry("total", "520.00");
        List<Map<String, Object>> after = linesOfPeriod(afterView);
        assertThat(after).hasSize(1);
        assertThat(after.get(0).get("id")).isNotEqualTo(oldId);
        assertThat(after.get(0)).containsEntry("qty", "40").containsEntry("ar", "13")
                .containsEntry("amount", "520.00").containsEntry("remark", "新批次")
                .containsEntry("queue", "Q-NEW").containsEntry("pricingRemark", "新备注");
        long oldRowId = Long.parseLong(String.valueOf(oldId));
        long newRowId = Long.parseLong(String.valueOf(after.get(0).get("id")));
        assertThat(jdbc.queryForObject("select deleted from settle_customer_line where id = ?",
                Boolean.class, oldRowId)).isTrue();
        assertThat(jdbc.queryForObject("select deleted from settle_customer_line where id = ?",
                Boolean.class, newRowId)).isFalse();
        assertThat(jdbc.queryForObject("select count(*) from settle_customer_line where customer_id = ? "
                + "and deleted = false", Integer.class, periodId)).isEqualTo(1);
    }

    @Test
    void inPlaceCorrectionRefreshesLineUpdatedBy() {
        long cpId = seedPricingRow("10");
        String biz = bizCookie();
        Long bizUserId = jdbc.queryForObject("select id from sys_user where username = ?",
                Long.class, BIZ_USER);
        String saved = savePeriod(biz, CODE, "2026-12", "2026-12-01", "2026-12-31",
                List.of(line(cpId, 10, 100, "首批")));
        assertThat(code(saved)).as(saved).isEqualTo("OK");
        Map<String, Object> view = dataOf(saved);
        Long periodId = idOf(periodsOf(view).get(0));
        Object lineId = linesOfPeriod(view).get(0).get("id");
        long rowId = Long.parseLong(String.valueOf(lineId));
        assertThat(jdbc.queryForObject("select updated_by from settle_customer_line where id = ?",
                Long.class, rowId)).isEqualTo(bizUserId);

        jdbc.update("update prj_project set biz_owners = jsonb_build_array(?) where id = 9102",
                PM_NICK);
        String pm = pmCookie();
        Long pmUserId = jdbc.queryForObject("select id from sys_user where username = ?",
                Long.class, PM_USER);
        String corrected = savePeriod(pm, CODE, "2026-12", "2026-12-01", "2026-12-31",
                List.of(lineWithId(lineId, cpId, 10, 120, "首批补录")), periodId, null, "数量更正");
        assertThat(code(corrected)).as(corrected).isEqualTo("OK");
        assertThat(jdbc.queryForObject("select updated_by from settle_customer_line where id = ?",
                Long.class, rowId)).isEqualTo(pmUserId);
        assertThat(pmUserId).isNotEqualTo(bizUserId);
    }
}
