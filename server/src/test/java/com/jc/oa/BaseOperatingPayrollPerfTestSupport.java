package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.sheet.SheetTextUtils;
import com.jc.oa.hros.payroll.PayrollErrorCode;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Ticket 08 基地项目绩效算薪与封账测试辅助夹具.
 */
abstract class BaseOperatingPayrollPerfTestSupport extends BaseOperatingPayrollTestSupport {

    protected static final String TASK_SAVE = "/api/base-operating/tasks/save";
    protected static final String TASK_MEMBER = "/api/base-operating/tasks/member";
    protected static final String TASK_DAILY = "/api/base-operating/tasks/daily";
    protected static final String TASK_SETTLE = "/api/base-operating/tasks/settle";
    protected static final String TASK_UNLOCK = "/api/base-operating/tasks/unlock";

    protected static final String RULE_SAVE = PREFIX + "/perf-rule/save" + PARAM_BASE_ID;
    protected static final String CALC_URL = PREFIX + "/monthly/calculate" + PARAM_BASE_ID;
    protected static final String CONFIRM_URL = PREFIX + "/monthly/confirm" + PARAM_BASE_ID;
    protected static final String SNAPSHOT_URL = PREFIX + "/perf-snapshot" + PARAM_BASE_ID;
    protected static final String RECON_EXPORT_URL = PREFIX + "/perf-reconcile/export" + PARAM_BASE_ID;
    protected static final String MONTHLY_EXPORT_URL = PREFIX + "/monthly/export" + PARAM_BASE_ID;
    protected static final String ARCHIVE_IMPORT_URL = PREFIX + "/archive/import" + PARAM_BASE_ID;

    protected long projectId;
    protected long detail1Id;
    protected long detail2Id;
    protected long empA3Id;
    protected String cookieTaskA;
    protected int year;
    protected int month;
    protected String ym;

    protected void seedProjectPricing(boolean mountSecondDetail) {
        projectId = bopJdbc.queryForObject("select id from prj_project where code = ?", Long.class, PROJECT_CODE);
        bopJdbc.update("insert into prj_customer_pricing (project_id, data_type, unit, sort_no) "
                + "values (?, '语音转写', '条', 1)", projectId);
        long cpId = bopJdbc.queryForObject(
                "select id from prj_customer_pricing where project_id = ? and deleted = false limit 1",
                Long.class, projectId);
        bopJdbc.update("insert into prj_pricing_line (project_id, stage, customer_pricing_id, sort_no) "
                + "values (?, '标注', ?, 1)", projectId, cpId);
        long lineId = bopJdbc.queryForObject(
                "select id from prj_pricing_line where project_id = ? and deleted = false limit 1",
                Long.class, projectId);
        bopJdbc.update("""
                insert into prj_pricing (project_id, parent_line_id, customer_pricing_id, supplier_id,
                    data_type, unit, stage, sort_no, disabled)
                values (?, ?, ?, null, '语音转写', '条', '标注', 1, false),
                       (?, ?, ?, null, '视频标注', '帧', '质检', 2, false)
                """, projectId, lineId, cpId, projectId, lineId, cpId);
        List<Long> detailIds = bopJdbc.queryForList(
                "select id from prj_pricing where project_id = ? and deleted = false order by sort_no asc",
                Long.class, projectId);
        detail1Id = detailIds.get(0);
        detail2Id = detailIds.get(1);
        bopJdbc.update("insert into prj_pricing_base (project_id, execution_detail_id, base_id, "
                + "customer_pricing_id, ap_price, sort_no) values (?, ?, ?, ?, 0.50, 1)",
                projectId, detail1Id, baseA, cpId);
        if (mountSecondDetail) {
            bopJdbc.update("insert into prj_pricing_base (project_id, execution_detail_id, base_id, "
                    + "customer_pricing_id, ap_price, sort_no) values (?, ?, ?, ?, 0.30, 2)",
                    projectId, detail2Id, baseA, cpId);
        }
    }

    protected long createAndSealAttGroup(List<Long> empIds) {
        Long shiftId = bopJdbc.queryForObject(
                "select id from hros_att_shift where deleted = false order by id limit 1", Long.class);
        String gResp = postAs(cookiePayrollA, ATT_PREFIX + "/group/save" + PARAM_BASE_ID + baseA, Map.of(
                "name", "BOP-ATT-" + System.nanoTime(), "shiftId", String.valueOf(shiftId),
                "attendanceType", 1, "workdays", List.of(1, 2, 3, 4, 5), "enabled", true));
        assertThat(code(gResp)).as(gResp).isEqualTo("OK");
        long attGroupId = Long.parseLong(String.valueOf(JsonPath.<Object>read(gResp, "$.data.group.id")));
        assertThat(code(postAs(cookiePayrollA, ATT_PREFIX + "/member/bind" + PARAM_BASE_ID + baseA, Map.of(
                "groupId", String.valueOf(attGroupId),
                "employeeIds", empIds.stream().map(String::valueOf).toList())))).isEqualTo("OK");
        sealAttGroupPeriod(attGroupId, empIds);
        return attGroupId;
    }

    private void sealAttGroupPeriod(long attGroupId, List<Long> empIds) {
        String yr = String.valueOf(year);
        String mo = String.valueOf(month);
        String gid = String.valueOf(attGroupId);
        assertThat(code(postAs(cookiePayrollA, ATT_PREFIX + "/monthly/recalc-group" + PARAM_BASE_ID + baseA,
                Map.of("groupId", gid, "year", yr, "month", mo)))).isEqualTo("OK");
        for (long empId : empIds) {
            assertThat(code(postAs(cookiePayrollA, ATT_PREFIX + "/monthly/confirm" + PARAM_BASE_ID + baseA,
                    Map.of("employeeId", String.valueOf(empId), "year", yr, "month", mo)))).isEqualTo("OK");
        }
        assertThat(code(postAs(cookiePayrollA, ATT_PREFIX + "/monthly/seal" + PARAM_BASE_ID + baseA,
                Map.of("groupId", gid, "year", yr, "month", mo)))).isEqualTo("OK");
    }

    protected long bindSalGroup(long attGroupId) {
        List<Map<String, Object>> tpls = JsonPath.read(
                fetchAs(PREFIX + "/templates/options" + PARAM_BASE_ID + baseA, cookiePayrollA), "$.data.rows");
        String tplId = String.valueOf(tpls.get(0).get("id"));
        String resp = postAs(cookiePayrollA, PREFIX + "/group/save" + PARAM_BASE_ID + baseA, Map.of(
                "attendanceGroupId", String.valueOf(attGroupId), "payDay", 15,
                "periodStartDay", 1, "periodEndDay", 31, "templateId", tplId, "customDays", 21.75));
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        return Long.parseLong(String.valueOf(JsonPath.<Object>read(resp, "$.data.group.id")));
    }

    protected void importArchiveXlsx(List<List<String>> rows) {
        byte[] xlsx = SheetTextUtils.write("基地个人定薪",
                new String[]{"工号", "姓名", "生效日期", "基本工资"}, rows, PayrollErrorCode.EXPORT_FAILED::of);
        assertThat(code(uploadXlsx(cookiePayrollA, ARCHIVE_IMPORT_URL + baseA, xlsx, "archive.xlsx")))
                .isEqualTo("OK");
    }

    protected long createTask(long pricingDetailId, String title, boolean calcPerf) {
        String resp = postAs(cookieTaskA, TASK_SAVE, Map.of(
                "projectCode", PROJECT_CODE, "baseId", baseA, "pricingDetailId", pricingDetailId,
                "title", title, "calcPerf", calcPerf, "leaderEmpId", empA1Id));
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        return Long.parseLong(String.valueOf(JsonPath.<Object>read(resp, "$.data.id")));
    }

    protected void addMemberAndDaily(long taskId, long empId, LocalDate date, double qty) {
        postAs(cookieTaskA, TASK_MEMBER, Map.of("taskId", taskId, "empId", empId, "action", 1));
        assertThat(code(postAs(cookieTaskA, TASK_DAILY, Map.of(
                "taskId", taskId, "empId", empId, "reportDate", date.toString(), "qty", qty))))
                .isEqualTo("OK");
    }

    protected void settleTask(long taskId) {
        assertThat(code(postAs(cookieTaskA, TASK_SETTLE, Map.of("taskId", taskId, "ym", ym)))).isEqualTo("OK");
    }

    protected void unlockTask(long taskId, String reason) {
        assertThat(code(postAs(cookieTaskA, TASK_UNLOCK, Map.of("taskId", taskId, "ym", ym, "reason", reason))))
                .isEqualTo("OK");
    }

    protected String fetchSnapshot(long salGroupId) {
        return fetchAs(SNAPSHOT_URL + baseA + "&groupId=" + salGroupId + "&year=" + year + "&month=" + month,
                cookiePayrollA);
    }

    protected List<List<String>> exportAndReadRows(String url, long salGroupId) {
        String resp = postAs(cookiePayrollA, url,
                Map.of("groupId", String.valueOf(salGroupId), "year", year, "month", month));
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        byte[] bytes = Base64.getDecoder().decode(JsonPath.<String>read(resp, "$.data.xlsxBase64"));
        return SheetTextUtils.read(bytes, PayrollErrorCode.EXPORT_FAILED::of);
    }
}
