package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.OaTime;
import java.math.BigDecimal;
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
 * 基地反封账对账闸、灵活选人电子工资条批 (版本防重/重封重发/员工端最新)、
 * 与工资发放批 (单批防重/逻辑删除释放/打款清单/出纳确认锁定) 集成测试 (V467 ticket 09).
 */
@Tag("data-safety")
class BaseOperatingPayrollUnsealSlipPayTest extends BaseOperatingPayrollPerfTestSupport {

    private static final String CANCEL_CONFIRM_URL = PREFIX + "/monthly/cancel-confirm" + PARAM_BASE_ID;
    private static final String EDIT_VAL_URL = PREFIX + "/monthly/edit-value" + PARAM_BASE_ID;
    private static final String SLIP_BATCHES_URL = PREFIX + "/slip-batches" + PARAM_BASE_ID;
    private static final String SLIP_DETAIL_URL = PREFIX + "/slip-batch/detail" + PARAM_BASE_ID;
    private static final String SLIP_CANDIDATES_URL = PREFIX + "/slip-batch/candidates" + PARAM_BASE_ID;
    private static final String SLIP_CREATE_URL = PREFIX + "/slip-batch/create" + PARAM_BASE_ID;
    private static final String SLIP_SEND_URL = PREFIX + "/slip-batch/send" + PARAM_BASE_ID;
    private static final String SLIP_DELETE_URL = PREFIX + "/slip-batch/delete" + PARAM_BASE_ID;
    private static final String PAY_BATCHES_URL = PREFIX + "/pay-batches" + PARAM_BASE_ID;
    private static final String PAY_DETAIL_URL = PREFIX + "/pay-batch/detail" + PARAM_BASE_ID;
    private static final String PAY_CANDIDATES_URL = PREFIX + "/pay-batch/candidates" + PARAM_BASE_ID;
    private static final String PAY_CREATE_URL = PREFIX + "/pay-batch/create" + PARAM_BASE_ID;
    private static final String PAY_DELETE_URL = PREFIX + "/pay-batch/delete" + PARAM_BASE_ID;
    private static final String PAY_EXPORT_URL = PREFIX + "/pay-batch/export-bank" + PARAM_BASE_ID;
    private static final String PAY_CONFIRM_URL = PREFIX + "/pay-batch/confirm-pay" + PARAM_BASE_ID;

    private long salGroupA;
    private long salGroupB;
    private String cookieEmpA3Self;

    @BeforeEach
    void setupBatchFixtures() {
        cleanBatchData();
        toggleOperating(baseA, true);
        LocalDate period = OaTime.today().minusMonths(1);
        year = period.getYear();
        month = period.getMonthValue();
        ym = YearMonth.of(year, month).toString();
        empA3Id = insertEmp("bop_self_a3", "SEED-BOP-A3", "常州丙", DEPT_A_SUB, true);
        grantPoints("bop_self_a3", "bop_role_self_a3", "menu:my-payslip", "payroll.slip.self");
        cookieEmpA3Self = loginSession("bop_self_a3", PASSWORD);
        salGroupA = bindSalGroup(createAndSealAttGroup(List.of(empA1Id, empA2Id)));
        salGroupB = bindSalGroup(createAndSealAttGroup(List.of(empA3Id)));
        importArchiveXlsx(List.of(
                List.of("SEED-BOP-A1", "常州甲", LocalDate.of(year, month, 1).toString(), "6000"),
                List.of("SEED-BOP-A2", "常州乙", LocalDate.of(year, month, 1).toString(), "5000"),
                List.of("SEED-BOP-A3", "常州丙", LocalDate.of(year, month, 1).toString(), "4500")));
        calcAndConfirm(salGroupA);
        calcAndConfirm(salGroupB);
    }

    @AfterEach
    void cleanBatchData() {
        cleanTables("base_payroll_perf_snapshot");
    }

    @Test
    void unsealGate_blocksPendingAndPaidPayBatch_allowsAfterDelete() {
        String unsealOk = postAs(cookiePayrollA, CANCEL_CONFIRM_URL + baseA,
                Map.of("groupId", String.valueOf(salGroupA), "year", year, "month", month));
        assertThat(code(unsealOk)).as(unsealOk).isEqualTo("OK");
        assertThat(JsonPath.<Integer>read(unsealOk, "$.data.status")).isEqualTo(1);
        assertThat(JsonPath.<String>read(fetchSnapshot(salGroupA), "$.data.rows.status")).isEqualTo("CALCULATED");

        calcAndConfirm(salGroupA);
        String payBatchId = createPayBatch(List.of(empA1Id));
        assertThat(code(postAs(cookiePayrollA, CANCEL_CONFIRM_URL + baseA,
                Map.of("groupId", String.valueOf(salGroupA), "year", year, "month", month)))).isEqualTo("SAL-1152");
        assertThat(code(postAs(cookiePayrollA, CANCEL_CONFIRM_URL + baseA,
                Map.of("groupId", String.valueOf(salGroupB), "year", year, "month", month)))).isEqualTo("OK");
        calcAndConfirm(salGroupB);

        assertThat(code(postAs(cookiePayrollA, PAY_DELETE_URL + baseA, Map.of("id", payBatchId)))).isEqualTo("OK");
        assertThat(code(postAs(cookiePayrollA, CANCEL_CONFIRM_URL + baseA,
                Map.of("groupId", String.valueOf(salGroupA), "year", year, "month", month)))).isEqualTo("OK");
        assertPaidBlocksUnsealAndDelete();
    }

    private void assertPaidBlocksUnsealAndDelete() {
        int before103Count = bopJdbc.queryForObject(
                "select count(*) from hros_approval_form where form_type = 103 and deleted = false",
                Integer.class);
        calcAndConfirm(salGroupA);
        String paidBatchId = createPayBatch(List.of(empA1Id));
        assertThat(code(postAs(cookiePayConfirm, PAY_CONFIRM_URL + baseA, Map.of(
                "id", paidBatchId, "payDate", OaTime.today().toString())))).isEqualTo("OK");
        assertThat(code(postAs(cookiePayrollA, CANCEL_CONFIRM_URL + baseA,
                Map.of("groupId", String.valueOf(salGroupA), "year", year, "month", month)))).isEqualTo("SAL-1151");
        assertThat(code(postAs(cookiePayrollA, PAY_DELETE_URL + baseA, Map.of("id", paidBatchId)))).isEqualTo("SAL-1082");
        assertThat(code(postAs(cookiePayConfirm, PAY_CONFIRM_URL + baseA, Map.of(
                "id", paidBatchId, "payDate", OaTime.today().toString())))).isEqualTo("SAL-1082");
        assertThat(bopJdbc.queryForObject(
                "select count(*) from hros_approval_form where form_type = 103 and deleted = false",
                Integer.class)).isEqualTo(before103Count);
    }

    @Test
    void slipBatch_flexibleCrossGroup_versionDedup_resealResend_andSelfServiceLatest() {
        List<Map<String, Object>> candidates = rowList(fetchAs(
                SLIP_CANDIDATES_URL + baseA + "&year=" + year + "&month=" + month, cookiePayrollA));
        assertThat(candidates).hasSize(3).allMatch(c -> Boolean.TRUE.equals(c.get("eligible"))
                && Integer.valueOf(1).equals(c.get("sealVersion")));

        String slipBatch1 = createSlipBatch(List.of(empA3Id));
        assertThat(code(postAs(cookiePayrollA, SLIP_SEND_URL + baseA, Map.of("id", slipBatch1)))).isEqualTo("OK");
        verifySlipVersionDedupAndDraftDelete(slipBatch1);
        unsealAddBonusAndReseal();
        verifySlipResendAndSelfServiceLatest(slipBatch1);
    }

    private void verifySlipVersionDedupAndDraftDelete(String slipBatch1) {
        List<Map<String, Object>> afterSend = rowList(fetchAs(
                SLIP_CANDIDATES_URL + baseA + "&year=" + year + "&month=" + month, cookiePayrollA));
        Map<String, Object> empA3Cand = afterSend.stream()
                .filter(c -> String.valueOf(empA3Id).equals(String.valueOf(c.get("employeeId"))))
                .findFirst().orElseThrow();
        assertThat(empA3Cand.get("eligible")).isEqualTo(false);
        assertThat(code(postAs(cookiePayrollA, SLIP_CREATE_URL + baseA, Map.of(
                "statYear", year, "statMonth", month,
                "employeeIds", List.of(String.valueOf(empA3Id)))))).isEqualTo("SAL-1156");

        String slipBatch2 = createSlipBatch(List.of(empA1Id, empA2Id));
        assertThat(code(postAs(cookiePayrollA, SLIP_DELETE_URL + baseA, Map.of("id", slipBatch2)))).isEqualTo("OK");
        assertThat(code(postAs(cookiePayrollA, SLIP_DELETE_URL + baseA, Map.of("id", slipBatch1)))).isEqualTo("SAL-1090");
    }

    private void unsealAddBonusAndReseal() {
        assertThat(code(postAs(cookiePayrollA, CANCEL_CONFIRM_URL + baseA,
                Map.of("groupId", String.valueOf(salGroupB), "year", year, "month", month)))).isEqualTo("SAL-1136");
        assertThat(code(postAs(cookiePayrollA, CANCEL_CONFIRM_URL + baseA, Map.of(
                "groupId", String.valueOf(salGroupB), "year", year, "month", month,
                "reason", "补发项目补贴", "notifyAck", true)))).isEqualTo("OK");
        long bonusItemId = bopJdbc.queryForObject(
                "select id from hros_sal_item where zone = 2 and base_id = ? and name = '补贴' and deleted = false",
                Long.class, baseA);
        long monthlyA3 = bopJdbc.queryForObject(
                "select id from hros_sal_monthly where zone = 2 and base_id = ? and employee_id = ? "
                        + "and stat_year = ? and stat_month = ? and deleted = false",
                Long.class, baseA, empA3Id, year, month);
        assertThat(code(postAs(cookiePayrollA, EDIT_VAL_URL + baseA, Map.of(
                "monthlyId", String.valueOf(monthlyA3), "itemId", String.valueOf(bonusItemId), "amount", 500))))
                .isEqualTo("OK");
        calcAndConfirm(salGroupB);
    }

    private void verifySlipResendAndSelfServiceLatest(String slipBatch1) {
        List<Map<String, Object>> v2Cands = rowList(fetchAs(
                SLIP_CANDIDATES_URL + baseA + "&year=" + year + "&month=" + month, cookiePayrollA));
        Map<String, Object> empA3V2 = v2Cands.stream()
                .filter(c -> String.valueOf(empA3Id).equals(String.valueOf(c.get("employeeId"))))
                .findFirst().orElseThrow();
        assertThat(empA3V2.get("eligible")).isEqualTo(true);
        assertThat(empA3V2.get("sealVersion")).isEqualTo(2);

        String slipBatch3 = createSlipBatch(List.of(empA3Id));
        assertThat(code(postAs(cookiePayrollA, SLIP_SEND_URL + baseA, Map.of("id", slipBatch3)))).isEqualTo("OK");
        String selfSlips = fetchAs("/api/payroll/self/slips", cookieEmpA3Self);
        List<Map<String, Object>> selfRows = rowList(selfSlips);
        assertThat(selfRows).hasSize(1);
        assertThat(String.valueOf(selfRows.get(0).get("batchId"))).isEqualTo(slipBatch3);
        assertThat(new BigDecimal(String.valueOf(selfRows.get(0).get("netAmount")))).isEqualByComparingTo("5000.00");
        assertThat(code(postAs(cookieEmpA3Self, "/api/payroll/self/slip/confirm",
                Map.of("id", String.valueOf(selfRows.get(0).get("id")))))).isEqualTo("OK");
        List<Map<String, Object>> mgmtBatches = JsonPath.read(
                fetchAs(SLIP_BATCHES_URL + baseA, cookiePayrollA), "$.data.rows.rows");
        assertThat(mgmtBatches).hasSize(2);
        assertThat(code(fetchAs(SLIP_DETAIL_URL + baseA + "&id=" + slipBatch1, cookiePayrollA))).isEqualTo("OK");
    }

    @Test
    void payBatch_flexibleSplit_dedup_logicalDeleteRelease_bankSnapshot_andConfirmPayDate() {
        bopJdbc.update("update hros_employee set bank_name = '工商银行', wage_card_no = '622202123456' where id = ?",
                empA1Id);
        String payBatch1 = createPayBatch(List.of(empA1Id, empA3Id));
        bopJdbc.update("update hros_employee set bank_name = '建设银行', wage_card_no = '999999999' where id = ?",
                empA1Id);

        assertPayDedupAndDeleteRelease();
        assertCashierDetailCsvAndConfirmPay(payBatch1);
    }

    private void assertPayDedupAndDeleteRelease() {
        List<Map<String, Object>> cands = rowList(fetchAs(
                PAY_CANDIDATES_URL + baseA + "&year=" + year + "&month=" + month, cookiePayrollA));
        assertThat(cands).filteredOn(c -> Boolean.TRUE.equals(c.get("eligible")))
                .extracting(c -> String.valueOf(c.get("employeeId")))
                .containsExactly(String.valueOf(empA2Id));
        assertThat(code(postAs(cookiePayrollA, PAY_CREATE_URL + baseA, Map.of(
                "statYear", year, "statMonth", month,
                "employeeIds", List.of(String.valueOf(empA1Id), String.valueOf(empA2Id)))))).isEqualTo("SAL-1155");

        String payBatch2 = createPayBatch(List.of(empA2Id));
        assertThat(code(postAs(cookiePayrollA, PAY_DELETE_URL + baseA, Map.of("id", payBatch2)))).isEqualTo("OK");
        List<Map<String, Object>> afterDel = rowList(fetchAs(
                PAY_CANDIDATES_URL + baseA + "&year=" + year + "&month=" + month, cookiePayrollA));
        assertThat(afterDel).filteredOn(c -> Boolean.TRUE.equals(c.get("eligible")))
                .extracting(c -> String.valueOf(c.get("employeeId")))
                .containsExactly(String.valueOf(empA2Id));
    }

    private void assertCashierDetailCsvAndConfirmPay(String payBatch1) {
        assertThat(code(fetchAs(PAY_BATCHES_URL + baseA, cookiePayConfirm))).isEqualTo("OK");
        String detailResp = fetchAs(PAY_DETAIL_URL + baseA + "&id=" + payBatch1, cookiePayConfirm);
        assertThat(code(detailResp)).isEqualTo("OK");
        assertThat(detailResp).contains("622202123456").doesNotContain("999999999");

        String csvResp = postAs(cookiePayConfirm, PAY_EXPORT_URL + baseA, Map.of("id", payBatch1));
        assertThat(code(csvResp)).isEqualTo("OK");
        assertThat(JsonPath.<String>read(csvResp, "$.data.csvText")).contains("622202123456").contains("工商银行");
        assertThat(JsonPath.<Integer>read(csvResp, "$.data.missingCardCount")).isEqualTo(1);

        String payDate = LocalDate.of(year, month, 25).toString();
        assertThat(code(postAs(cookiePayConfirm, PAY_CONFIRM_URL + baseA, Map.of(
                "id", payBatch1, "payDate", payDate)))).isEqualTo("OK");
        String paidDetail = fetchAs(PAY_DETAIL_URL + baseA + "&id=" + payBatch1, cookiePayConfirm);
        assertThat(JsonPath.<Integer>read(paidDetail, "$.data.rows.status")).isEqualTo(3);
        assertThat(JsonPath.<String>read(paidDetail, "$.data.rows.payDate")).isEqualTo(payDate);
    }

    private String createSlipBatch(List<Long> empIds) {
        String resp = postAs(cookiePayrollA, SLIP_CREATE_URL + baseA, Map.of(
                "statYear", year, "statMonth", month,
                "employeeIds", empIds.stream().map(String::valueOf).toList()));
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        return String.valueOf(JsonPath.<Object>read(resp, "$.data"));
    }

    private String createPayBatch(List<Long> empIds) {
        String resp = postAs(cookiePayrollA, PAY_CREATE_URL + baseA, Map.of(
                "statYear", year, "statMonth", month,
                "employeeIds", empIds.stream().map(String::valueOf).toList()));
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        return String.valueOf(JsonPath.<Object>read(resp, "$.data"));
    }

    private void calcAndConfirm(long salGroupId) {
        assertThat(code(postAs(cookiePayrollA, CALC_URL + baseA,
                Map.of("groupId", String.valueOf(salGroupId), "year", year, "month", month)))).isEqualTo("OK");
        assertThat(code(postAs(cookiePayrollA, CONFIRM_URL + baseA,
                Map.of("groupId", String.valueOf(salGroupId), "year", year, "month", month)))).isEqualTo("OK");
    }
}
