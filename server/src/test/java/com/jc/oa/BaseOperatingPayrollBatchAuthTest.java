package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.OaTime;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 基地薪酬核算 (baseoperating.payroll) vs 出纳发放确认 (baseoperating.payconfirm) vs 查看 (baseoperating.view)
 * 严格拆权与跨基地隔离安全集成测试 (V467 ticket 09).
 */
@Tag("data-safety")
class BaseOperatingPayrollBatchAuthTest extends BaseOperatingPayrollPerfTestSupport {

    private long salGroupA;
    private String payBatchIdA;

    @BeforeEach
    void setupAuthFixtures() {
        cleanAuthData();
        toggleOperating(baseA, true);
        toggleOperating(baseB, true);
        LocalDate period = OaTime.today().minusMonths(1);
        year = period.getYear();
        month = period.getMonthValue();
        ym = YearMonth.of(year, month).toString();
        salGroupA = bindSalGroup(createAndSealAttGroup(List.of(empA1Id, empA2Id)));
        importArchiveXlsx(List.of(
                List.of("SEED-BOP-A1", "常州甲", LocalDate.of(year, month, 1).toString(), "6000"),
                List.of("SEED-BOP-A2", "常州乙", LocalDate.of(year, month, 1).toString(), "5000")));
        assertThat(code(postAs(cookiePayrollA, CALC_URL + baseA,
                Map.of("groupId", String.valueOf(salGroupA), "year", year, "month", month)))).isEqualTo("OK");
        assertThat(code(postAs(cookiePayrollA, CONFIRM_URL + baseA,
                Map.of("groupId", String.valueOf(salGroupA), "year", year, "month", month)))).isEqualTo("OK");
        String payResp = postAs(cookiePayrollA, PREFIX + "/pay-batch/create" + PARAM_BASE_ID + baseA, Map.of(
                "statYear", year, "statMonth", month,
                "employeeIds", List.of(String.valueOf(empA1Id))));
        assertThat(code(payResp)).isEqualTo("OK");
        payBatchIdA = String.valueOf(JsonPath.<Object>read(payResp, "$.data"));
    }

    @AfterEach
    void cleanAuthData() {
        cleanTables("base_payroll_perf_snapshot");
    }

    @Test
    void segregationOfDuties_payrollCannotConfirmPay_cashierCannotTouchCalcOrSlipOrCreateDelete() {
        assertPayrollDeniedConfirmPay();
        assertCashierAllowedOnPayBatchAndBlockedElsewhere();
        assertViewerBlockedEverywhere();
        assertCrossBaseIsolation();
    }

    private void assertPayrollDeniedConfirmPay() {
        assertThat(statusOf(cookiePayrollA, PREFIX + "/pay-batch/confirm-pay" + PARAM_BASE_ID + baseA,
                Map.of("id", payBatchIdA, "payDate", OaTime.today().toString()))).isEqualTo(403);
    }

    private void assertCashierAllowedOnPayBatchAndBlockedElsewhere() {
        assertThat(code(fetchAs(PREFIX + "/pay-batches" + PARAM_BASE_ID + baseA, cookiePayConfirm))).isEqualTo("OK");
        assertThat(code(fetchAs(PREFIX + "/pay-batch/detail" + PARAM_BASE_ID + baseA + "&id=" + payBatchIdA,
                cookiePayConfirm))).isEqualTo("OK");
        assertThat(code(postAs(cookiePayConfirm, PREFIX + "/pay-batch/export-bank" + PARAM_BASE_ID + baseA,
                Map.of("id", payBatchIdA)))).isEqualTo("OK");

        for (String forbiddenRead : List.of(
                PREFIX + "/items" + PARAM_BASE_ID + baseA,
                PREFIX + "/templates" + PARAM_BASE_ID + baseA,
                PREFIX + "/archives" + PARAM_BASE_ID + baseA,
                PREFIX + "/monthlies" + PARAM_BASE_ID + baseA,
                PREFIX + "/monthly-grid" + PARAM_BASE_ID + baseA,
                PREFIX + "/perf-rules" + PARAM_BASE_ID + baseA,
                PREFIX + "/perf-snapshot" + PARAM_BASE_ID + baseA + "&groupId=" + salGroupA
                        + "&year=" + year + "&month=" + month,
                PREFIX + "/slip-batches" + PARAM_BASE_ID + baseA,
                PREFIX + "/slip-batch/candidates" + PARAM_BASE_ID + baseA + "&year=" + year + "&month=" + month,
                PREFIX + "/pay-batch/candidates" + PARAM_BASE_ID + baseA + "&year=" + year + "&month=" + month)) {
            assertThat(code(fetchAs(forbiddenRead, cookiePayConfirm)))
                    .as("出纳禁止访问读接口: " + forbiddenRead).isEqualTo("BASEOP-1007");
        }
        assertCashierWritesForbidden();
    }

    private void assertCashierWritesForbidden() {
        assertThat(statusOf(cookiePayConfirm, PREFIX + "/item/save" + PARAM_BASE_ID + baseA,
                Map.of("name", "越权项", "category", 1))).isEqualTo(403);
        assertThat(statusOf(cookiePayConfirm, PREFIX + "/perf-rule/save" + PARAM_BASE_ID + baseA,
                Map.of("pricingDetailId", "1", "cycleType", "DAILY", "floorQty", 0, "basePerf", 0,
                        "overUnitPrice", 1))).isEqualTo(403);
        assertThat(statusOf(cookiePayConfirm, PREFIX + "/monthly/calculate" + PARAM_BASE_ID + baseA,
                Map.of("groupId", String.valueOf(salGroupA), "year", year, "month", month))).isEqualTo(403);
        assertThat(statusOf(cookiePayConfirm, PREFIX + "/monthly/confirm" + PARAM_BASE_ID + baseA,
                Map.of("groupId", String.valueOf(salGroupA), "year", year, "month", month))).isEqualTo(403);
        assertThat(statusOf(cookiePayConfirm, PREFIX + "/monthly/cancel-confirm" + PARAM_BASE_ID + baseA,
                Map.of("groupId", String.valueOf(salGroupA), "year", year, "month", month))).isEqualTo(403);
        assertThat(statusOf(cookiePayConfirm, PREFIX + "/slip-batch/create" + PARAM_BASE_ID + baseA,
                Map.of("statYear", year, "statMonth", month, "employeeIds", List.of(String.valueOf(empA1Id)))))
                .isEqualTo(403);
        assertThat(statusOf(cookiePayConfirm, PREFIX + "/pay-batch/create" + PARAM_BASE_ID + baseA,
                Map.of("statYear", year, "statMonth", month, "employeeIds", List.of(String.valueOf(empA2Id)))))
                .isEqualTo(403);
        assertThat(statusOf(cookiePayConfirm, PREFIX + "/pay-batch/delete" + PARAM_BASE_ID + baseA,
                Map.of("id", payBatchIdA))).isEqualTo(403);
    }

    private void assertViewerBlockedEverywhere() {
        assertThat(code(fetchAs(PREFIX + "/pay-batches" + PARAM_BASE_ID + baseA, cookieViewOnly)))
                .isEqualTo("BASEOP-1007");
        assertThat(code(fetchAs(PREFIX + "/pay-batch/detail" + PARAM_BASE_ID + baseA + "&id=" + payBatchIdA,
                cookieViewOnly))).isEqualTo("BASEOP-1007");
        assertThat(code(fetchAs(PREFIX + "/slip-batches" + PARAM_BASE_ID + baseA, cookieViewOnly)))
                .isEqualTo("BASEOP-1007");
        assertThat(statusOf(cookieViewOnly, PREFIX + "/pay-batch/confirm-pay" + PARAM_BASE_ID + baseA,
                Map.of("id", payBatchIdA, "payDate", OaTime.today().toString()))).isEqualTo(403);
        assertThat(statusOf(cookieViewOnly, PREFIX + "/pay-batch/export-bank" + PARAM_BASE_ID + baseA,
                Map.of("id", payBatchIdA))).isEqualTo(403);
    }

    private void assertCrossBaseIsolation() {
        assertThat(code(fetchAs(PREFIX + "/pay-batches" + PARAM_BASE_ID + baseB, cookiePayConfirm)))
                .isEqualTo("BASEOP-1001");
        assertThat(code(postAs(adminCookie, PREFIX + "/pay-batch/confirm-pay" + PARAM_BASE_ID + baseB,
                Map.of("id", payBatchIdA, "payDate", OaTime.today().toString())))).isEqualTo("SAL-1081");
        assertThat(code(postAs(cookiePayConfirm, PREFIX + "/pay-batch/confirm-pay" + PARAM_BASE_ID + baseA,
                Map.of("id", payBatchIdA, "payDate", OaTime.today().toString())))).isEqualTo("OK");
    }
}
