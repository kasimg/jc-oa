package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 无明细行历史异常结算申请金额读取口径一致性验收 (ticket 02):
 * 已结算/审批中申请无明细行时, 应付汇总、客户结算汇总/视图与经营核算均回退申请头 amount_total.
 */
@SuppressWarnings("unchecked")
class SettleLineLessApplyConsistencyTest extends ProjectForecastTestSupport {

    private static final String CODE = "PRJ-NOLINE";
    private static final String NAME = "无明细申请项目";

    @Test
    void lineLessSettledAndPendingAppliesUseHeaderAmountEverywhere() {
        ledgerProject(9111, CODE, NAME, BIZ_NICK);
        insertSup(9101, "无明细供应商", "张三", "4402****9101");
        insertApply(9301, "SA-NL-1", 9101, "无明细供应商", 9111, "2026-11", 5, 1,
                "镇江嘉创", 3, "42.00");
        insertApply(9302, "SA-NL-2", 9101, "无明细供应商", 9111, "2026-11", 1, 1,
                "镇江嘉创", 3, "8.00");

        Map<String, Object> summary = rowsOf(getAs(cookie,
                "/api/settleBizSummary?project=" + CODE + "&month=2026-11"));
        assertThat(summary).containsEntry("supplierTotal", "42.00")
                .containsEntry("supplierPayable", "42.00").containsEntry("pendingTotal", "8.00");
        Map<String, Object> view = monthView(cookie, CODE, "2026-11");
        assertThat(view).containsEntry("supplierTotal", "42.00").containsEntry("pendingTotal", "8.00");

        String payableBody = getAs(cookie, "/api/settlePayableRows?month=2026-11&project=" + CODE);
        assertThat(code(payableBody)).as(payableBody).isEqualTo("OK");
        List<Map<String, Object>> payable = JsonPath.parse(payableBody).read("$.data.rows");
        assertThat(payable).singleElement()
                .satisfies(r -> assertThat(r).containsEntry("supplierPayable", "42.00")
                        .containsEntry("pendingTotal", "8.00").containsEntry("projectUnsettled", "42.00"));

        Map<String, Object> forecast = forecastRow(cookie, CODE);
        assertThat(forecast).containsEntry("supplierCostConfirmed", true)
                .containsEntry("supplierCostAmount", "42.00")
                .containsEntry("expenseConfirmedAmount", "42.00");
    }
}
