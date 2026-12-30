package com.jc.oa;

import com.jc.oa.common.base.OaTime;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 月份列表早月供应商申请覆盖验收 (审计 ticket 03): 早于项目起始月的已结算/待结算供应商申请月
 * 必须进入月份列表, 各月行汇总之和与顶部供应商应付、待结算金额及双侧差额一致。
 */
@SuppressWarnings("unchecked")
class SettleCustomerMonthsEarlyApplyTest extends SettleCustomerPeriodTestSupport {

    private static final String CODE = "PRJ-CMON-EARLY";
    private static final String NAME = "早月供应商申请项目";

    @Test
    void earlySettledAndPendingSupplierAppliesAreCoveredAndSumToTotals() {
        fixtureProject(9102, CODE, NAME);
        insertSup(9198, "客户结算供应商甲", "联系人甲", "4402****9198");
        LocalDate first = OaTime.today().withDayOfMonth(1);
        String settledMonth = month(first, 3);
        String pendingMonth = month(first, 4);
        String customerMonth = month(first, 1);
        jdbc.update("update prj_project set start_on = ?::date where id = ?",
                customerMonth + "-01", 9102);
        String biz = bizCookie();
        seedEarlyApplies(biz, customerMonth, settledMonth, pendingMonth);
        assertEarlyMonths(biz, settledMonth, pendingMonth);
    }

    private void seedEarlyApplies(String biz, String customerMonth, String settledMonth,
            String pendingMonth) {
        insertCustomerCombo(9102, "内容审核", "条", "标注", "1", "Q-01", "");
        String saved = savePeriod(biz, CODE, customerMonth, customerMonth + "-01",
                customerMonth + "-07", lineOf(100));
        assertThat(code(saved)).isEqualTo("OK");
        long settled = insertApply(9311, "SA-EARLY-101", 9198, "客户结算供应商甲", 9102,
                settledMonth, 5, 1, "镇江嘉创", 3, "40");
        insertLineWithStage(settled, "内容审核", "条", "标注", "40", "1", "40", "0", 100);
        insertApply(9312, "SA-EARLY-102", 9198, "客户结算供应商甲", 9102,
                pendingMonth, 2, 1, "镇江嘉创", 3, "10");
    }

    private void assertEarlyMonths(String biz, String settledMonth, String pendingMonth) {
        Map<String, Object> view = rowsOf(getAs(biz,
                "/api/settleCustomerMonths?project=" + CODE));
        List<Map<String, Object>> months = (List<Map<String, Object>>) view.get("months");
        assertThat(months).extracting(m -> m.get("month"))
                .contains(settledMonth, pendingMonth);
        assertThat(months.get(months.size() - 1)).containsEntry("month", pendingMonth)
                .containsEntry("supplierPayable", "0.00").containsEntry("pendingTotal", "10.00");
        Map<String, Object> early = months.stream()
                .filter(m -> settledMonth.equals(m.get("month"))).findFirst().orElseThrow();
        assertThat(early).containsEntry("supplierPayable", "40.00")
                .containsEntry("pendingTotal", "0.00");
        assertThat(sum(months, "total")).isEqualByComparingTo(decimal(view.get("customerTotal")));
        assertThat(sum(months, "supplierPayable"))
                .isEqualByComparingTo(decimal(view.get("supplierPayable")));
        assertThat(sum(months, "pendingTotal"))
                .isEqualByComparingTo(decimal(view.get("pendingTotal")));
        assertThat(decimal(view.get("supplierPayable"))).isEqualByComparingTo("40");
        assertThat(decimal(view.get("pendingTotal"))).isEqualByComparingTo("10");
        assertThat(decimal(view.get("customerTotal"))).isEqualByComparingTo("100");
        assertThat(sum(months, "total").subtract(sum(months, "supplierPayable")))
                .isEqualByComparingTo(decimal(view.get("diff")));
    }

    private static String month(LocalDate first, int monthsAgo) {
        return first.minusMonths(monthsAgo).format(OaTime.MONTH);
    }

    private static BigDecimal sum(List<Map<String, Object>> months, String key) {
        return months.stream().map(m -> decimal(m.get(key))).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static BigDecimal decimal(Object value) {
        return new BigDecimal(String.valueOf(value));
    }
}
