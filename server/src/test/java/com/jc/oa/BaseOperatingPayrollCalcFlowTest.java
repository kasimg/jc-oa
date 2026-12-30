package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.sheet.SheetTextUtils;
import com.jc.oa.hros.payroll.PayrollErrorCode;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 基地薪酬定薪导入、月度考勤封账算薪、只读项目绩效、手填个税补贴扣款导入与社保旁路测试 (V463 ticket 07).
 */
@Tag("data-safety")
class BaseOperatingPayrollCalcFlowTest extends BaseOperatingPayrollTestSupport {

    private static final String CALC_URL = PREFIX + "/monthly/calculate" + PARAM_BASE_ID;
    private static final String CONFIRM_URL = PREFIX + "/monthly/confirm" + PARAM_BASE_ID;
    private static final String EDIT_VAL_URL = PREFIX + "/monthly/edit-value" + PARAM_BASE_ID;
    private static final String MONTHLY_URL = PREFIX + "/monthly" + PARAM_BASE_ID;
    private static final String ARCHIVE_IMPORT_URL = PREFIX + "/archive/import" + PARAM_BASE_ID;
    private static final String MONTHLY_IMPORT_URL = PREFIX + "/monthly/import" + PARAM_BASE_ID;

    @Test
    void endToEndCalculation_xlsxImports_readOnlyPerf_andSocialBypass() {
        toggleOperating(baseA, true);
        LocalDate period = OaTime.today().minusMonths(1);
        int year = period.getYear();
        int month = period.getMonthValue();

        long attGroupId = createAndSealBaseAttendance(year, month);
        long salGroupId = bindSalGroup(attGroupId);
        importArchiveXlsx(period.withDayOfMonth(1).toString());

        // 预置 source=2 社保联动桩行，证明 zone=2 算薪既不读取也不清理 hros_soc_record
        bopJdbc.update("""
                insert into hros_soc_record (employee_id, stat_year, stat_month, fund_kind,
                    base_amount, company_amount, personal_amount, status, source)
                values (?, ?, ?, 1, 5000, 800, 400, 1, 2)
                """, empA1Id, year, month);

        String calcResp = postAs(cookiePayrollA, CALC_URL + baseA,
                Map.of("groupId", String.valueOf(salGroupId), "year", year, "month", month));
        assertThat(code(calcResp)).as(calcResp).isEqualTo("OK");
        assertThat(JsonPath.<Integer>read(calcResp, "$.data.affectedCount")).isEqualTo(2);

        long monthlyA1 = verifyCalcAndReadOnlyPerf(year, month);
        importMonthlyManualXlsx(salGroupId, year, month);
        verifyRecalcPreservesManualAndSocialBypass(salGroupId, monthlyA1, year, month);
        verifySealLocksEdit(salGroupId, monthlyA1, year, month);
    }

    private long createAndSealBaseAttendance(int year, int month) {
        Long shiftId = bopJdbc.queryForObject(
                "select id from hros_att_shift where deleted = false order by id limit 1", Long.class);
        String gResp = postAs(cookiePayrollA, ATT_PREFIX + "/group/save" + PARAM_BASE_ID + baseA, Map.of(
                "name", "BOP-ATT-" + System.nanoTime(),
                "shiftId", String.valueOf(shiftId),
                "attendanceType", 1,
                "workdays", List.of(1, 2, 3, 4, 5),
                "enabled", true));
        assertThat(code(gResp)).as(gResp).isEqualTo("OK");
        long attGroupId = Long.parseLong(String.valueOf(JsonPath.<Object>read(gResp, "$.data.group.id")));

        String bindResp = postAs(cookiePayrollA, ATT_PREFIX + "/member/bind" + PARAM_BASE_ID + baseA, Map.of(
                "groupId", String.valueOf(attGroupId),
                "employeeIds", List.of(String.valueOf(empA1Id), String.valueOf(empA2Id))));
        assertThat(code(bindResp)).as(bindResp).isEqualTo("OK");

        String yearStr = String.valueOf(year);
        String monthStr = String.valueOf(month);
        String attGroupStr = String.valueOf(attGroupId);
        assertThat(code(postAs(cookiePayrollA, ATT_PREFIX + "/monthly/recalc-group" + PARAM_BASE_ID + baseA,
                Map.of("groupId", attGroupStr, "year", yearStr, "month", monthStr)))).isEqualTo("OK");
        for (long empId : List.of(empA1Id, empA2Id)) {
            assertThat(code(postAs(cookiePayrollA, ATT_PREFIX + "/monthly/confirm" + PARAM_BASE_ID + baseA,
                    Map.of("employeeId", String.valueOf(empId), "year", yearStr, "month", monthStr)))).isEqualTo("OK");
        }
        String sealResp = postAs(cookiePayrollA, ATT_PREFIX + "/monthly/seal" + PARAM_BASE_ID + baseA,
                Map.of("groupId", attGroupStr, "year", yearStr, "month", monthStr));
        assertThat(code(sealResp)).as(sealResp).isEqualTo("OK");
        return attGroupId;
    }

    private long bindSalGroup(long attGroupId) {
        List<Map<String, Object>> tpls = JsonPath.read(
                fetchAs(PREFIX + "/templates/options" + PARAM_BASE_ID + baseA, cookiePayrollA), "$.data.rows");
        String tplId = String.valueOf(tpls.get(0).get("id"));
        String resp = postAs(cookiePayrollA, PREFIX + "/group/save" + PARAM_BASE_ID + baseA, Map.of(
                "attendanceGroupId", String.valueOf(attGroupId),
                "payDay", 15,
                "periodStartDay", 1,
                "periodEndDay", 31,
                "templateId", tplId,
                "customDays", 21.75));
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        return Long.parseLong(String.valueOf(JsonPath.<Object>read(resp, "$.data.group.id")));
    }

    private void importArchiveXlsx(String enableDate) {
        byte[] xlsx = SheetTextUtils.write("基地个人定薪",
                new String[]{"工号", "姓名", "生效日期", "基本工资"},
                List.of(
                        List.of("SEED-BOP-A1", "常州甲", enableDate, "6000"),
                        List.of("SEED-BOP-A2", "常州乙", enableDate, "5000")),
                PayrollErrorCode.EXPORT_FAILED::of);
        String resp = uploadXlsx(cookiePayrollA, ARCHIVE_IMPORT_URL + baseA, xlsx, "archive.xlsx");
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        assertThat(JsonPath.<Integer>read(resp, "$.data.importedCount")).isEqualTo(2);
    }

    private long verifyCalcAndReadOnlyPerf(int year, int month) {
        long monthlyA1 = bopJdbc.queryForObject(
                "select id from hros_sal_monthly where zone = 2 and base_id = ? and employee_id = ? "
                        + "and stat_year = ? and stat_month = ? and deleted = false",
                Long.class, baseA, empA1Id, year, month);
        String detail = fetchAs(MONTHLY_URL + baseA + "&id=" + monthlyA1, cookiePayrollA);
        assertThat(code(detail)).isEqualTo("OK");
        assertThat(new BigDecimal(String.valueOf(JsonPath.<Object>read(detail, "$.data.rows.grossAmount"))))
                .isEqualByComparingTo("6000");

        List<Map<String, Object>> cols = JsonPath.read(detail, "$.data.rows.columns");
        Map<String, Object> perfCol = cols.stream()
                .filter(c -> "基地项目绩效".equals(c.get("itemName"))).findFirst().orElseThrow();
        assertThat(perfCol.get("editable")).isEqualTo(false);
        assertThat(new BigDecimal(String.valueOf(perfCol.get("amount")))).isEqualByComparingTo("0");

        String editPerf = postAs(cookiePayrollA, EDIT_VAL_URL + baseA, Map.of(
                "monthlyId", String.valueOf(monthlyA1),
                "itemId", String.valueOf(perfCol.get("itemId")),
                "amount", 888));
        assertThat(code(editPerf)).isEqualTo("SAL-1045");
        return monthlyA1;
    }

    private void importMonthlyManualXlsx(long salGroupId, int year, int month) {
        byte[] xlsx = SheetTextUtils.write("月度手填",
                new String[]{"工号", "姓名", "补贴", "扣款", "个人所得税"},
                List.of(
                        List.of("SEED-BOP-A1", "常州甲", "300", "50", "150"),
                        List.of("SEED-BOP-A2", "常州乙", "200", "0", "80")),
                PayrollErrorCode.EXPORT_FAILED::of);
        String url = MONTHLY_IMPORT_URL + baseA + "&groupId=" + salGroupId + "&year=" + year + "&month=" + month;
        String resp = uploadXlsx(cookiePayrollA, url, xlsx, "monthly_manual.xlsx");
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        assertThat(JsonPath.<Integer>read(resp, "$.data.importedCount")).isEqualTo(2);
    }

    private void verifyRecalcPreservesManualAndSocialBypass(long salGroupId, long monthlyA1, int year, int month) {
        String recalc = postAs(cookiePayrollA, CALC_URL + baseA,
                Map.of("groupId", String.valueOf(salGroupId), "year", year, "month", month));
        assertThat(code(recalc)).as(recalc).isEqualTo("OK");

        String detail = fetchAs(MONTHLY_URL + baseA + "&id=" + monthlyA1, cookiePayrollA);
        assertThat(new BigDecimal(String.valueOf(JsonPath.<Object>read(detail, "$.data.rows.grossAmount"))))
                .isEqualByComparingTo("6250");
        assertThat(new BigDecimal(String.valueOf(JsonPath.<Object>read(detail, "$.data.rows.taxAmount"))))
                .isEqualByComparingTo("150");
        assertThat(new BigDecimal(String.valueOf(JsonPath.<Object>read(detail, "$.data.rows.netAmount"))))
                .isEqualByComparingTo("6100");

        Integer socCountA1 = bopJdbc.queryForObject(
                "select count(*) from hros_soc_record where employee_id = ? and stat_year = ? "
                        + "and stat_month = ? and deleted = false", Integer.class, empA1Id, year, month);
        Integer socCountA2 = bopJdbc.queryForObject(
                "select count(*) from hros_soc_record where employee_id = ? and deleted = false",
                Integer.class, empA2Id);
        assertThat(socCountA1).as("zone=2 不清理也不改写 hros_soc_record").isEqualTo(1);
        assertThat(socCountA2).as("zone=2 不新增 hros_soc_record").isZero();
    }

    private void verifySealLocksEdit(long salGroupId, long monthlyA1, int year, int month) {
        String sealResp = postAs(cookiePayrollA, CONFIRM_URL + baseA,
                Map.of("groupId", String.valueOf(salGroupId), "year", year, "month", month));
        assertThat(code(sealResp)).as(sealResp).isEqualTo("OK");

        String detail = fetchAs(MONTHLY_URL + baseA + "&id=" + monthlyA1, cookiePayrollA);
        assertThat(JsonPath.<Integer>read(detail, "$.data.rows.status")).isEqualTo(3);
        List<Map<String, Object>> cols = JsonPath.read(detail, "$.data.rows.columns");
        Map<String, Object> taxCol = cols.stream()
                .filter(c -> "个人所得税".equals(c.get("itemName"))).findFirst().orElseThrow();
        String lockedResp = postAs(cookiePayrollA, EDIT_VAL_URL + baseA, Map.of(
                "monthlyId", String.valueOf(monthlyA1),
                "itemId", String.valueOf(taxCol.get("itemId")),
                "amount", 999));
        assertThat(code(lockedResp)).isEqualTo("SAL-1043");
    }
}
