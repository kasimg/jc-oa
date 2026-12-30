package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.hros.payroll.mapper.PayrollTaskRefMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Ticket 04: 基地经营任务建任务双轨、引用锁、成员与支援提示、代录留痕、老页/App/本部薪酬隔离。
 */
@SuppressWarnings("unchecked")
@Tag("data-safety")
class BaseOperatingTaskFlowTest extends BaseOperatingTaskTestSupport {

    @Autowired
    private PayrollTaskRefMapper payrollTaskRefMapper;

    @Test
    void multiTaskPerDetail_baseVsProjectCreateGates_andPricingLock() {
        String optsJson = fetchAs(OP_TASK_OPTIONS + "?baseId=" + opBaseA, leadACookie);
        List<Map<String, Object>> opts = (List<Map<String, Object>>) ((Map<String, Object>) rows(optsJson).get(0))
                .get("pricingDetails");
        assertThat(opts).extracting(m -> String.valueOf(m.get("detailId"))).containsExactly(String.valueOf(detail1Id));

        assertThat(code(postAs(leadACookie, OP_TASK_SAVE, Map.of(
                "projectCode", PROJECT_CODE, "baseId", opBaseA, "pricingDetailId", detail2Id)))).isEqualTo("BASEOP-1034");
        assertThat(code(postAs(leadACookie, OP_TASK_SAVE, Map.of(
                "projectCode", PROJECT_CODE, "baseId", opBaseB, "pricingDetailId", detail1Id)))).isEqualTo("BASEOP-1001");

        long task1 = createOperatingTask(leadACookie, opBaseA, detail1Id, true, empLeadA);
        long task2 = createOperatingTask(leadACookie, opBaseA, detail1Id, false, empLeadA);
        assertThat(task2).isNotEqualTo(task1);

        assertThat(code(postAs(pmOpCookie, OP_TASK_SAVE, Map.of(
                "projectCode", PROJECT_CODE, "baseId", opBaseDisabledC, "pricingDetailId", detail2Id))))
                .isEqualTo("BASEOP-1002");
        createOperatingTask(pmOpCookie, opBaseB, detail2Id, true, empBaseB);
        assertPricingDetailLocks();
    }

    @Test
    void members_externalSupportWarning_quitRejoinKeepsDailies_andProxyDailyLog() {
        long taskId = createOperatingTask(leadACookie, opBaseA, detail1Id, true, empLeadA);
        String m1Resp = addOperatingMember(taskId, empBaseA, "2026-12-01");
        assertThat(JsonPath.parse(m1Resp).read("$.data.externalSupport", Boolean.class)).isFalse();

        String mHqResp = addOperatingMember(taskId, empHq, "2026-12-01");
        assertThat(JsonPath.parse(mHqResp).read("$.data.externalSupport", Boolean.class)).isTrue();
        assertThat(JsonPath.parse(mHqResp).read("$.data.supportWarning", String.class))
                .isEqualTo("非本基地人员不计入本基地绩效与薪酬");
        assertThat(JsonPath.parse(addOperatingMember(taskId, empBaseB, "2026-12-01"))
                .read("$.data.externalSupport", Boolean.class)).isTrue();

        assertThat(code(daily(empACookie, taskId, "2026-12-05", empBaseA, 80))).isEqualTo("OK");
        assertThat(code(daily(empACookie, taskId, "2026-12-05", empHq, 60))).isEqualTo("BASE-1012");
        assertQuitRejoinAndProxyLog(taskId);
    }

    @Test
    void oldBaseWebHidesOperating_appDailyAcceptsOperating_andHqPayrollIgnoresOperating() {
        long opUnsettled = createOperatingTask(leadACookie, opBaseA, detail1Id, true, empLeadA);
        addOperatingMember(opUnsettled, empBaseA, "2026-12-01");
        assertThat(code(daily(empACookie, opUnsettled, "2026-12-03", empBaseA, 200))).isEqualTo("OK");

        long opSettledHq = createOperatingTask(leadACookie, opBaseA, detail1Id, true, empLeadA);
        addOperatingMember(opSettledHq, empHq, "2026-12-01");
        assertThat(code(postAs(leadACookie, OP_TASK_DAILY, Map.of(
                "taskId", opSettledHq, "empId", empHq, "reportDate", "2026-12-03", "qty", 120)))).isEqualTo("OK");
        assertThat(code(postAs(leadACookie, OP_TASK_SETTLE, Map.of("taskId", opSettledHq, "ym", "2026-12"))))
                .isEqualTo("OK");

        long legacyId = createLegacyTaskWithDaily("2026-12-03", 40, true);
        assertOldWebAndAppIsolation(opUnsettled, opSettledHq, legacyId);
        assertPayrollIsolation(opUnsettled, opSettledHq, legacyId);
    }

    @Test
    void dualHatBaseATaskUser_whoLeadsOrPmsBaseBTask_canReadAndOperateBaseBTask() {
        long baseBTaskLedByA = createOperatingTask(pmOpCookie, opBaseB, detail2Id, true, empLeadA);
        long baseBTaskOtherLeader = createOperatingTask(pmOpCookie, opBaseB, detail2Id, true, empBaseB);

        assertThat(code(fetchAs(OP_TASK_DETAIL + "?taskId=" + baseBTaskLedByA, leadACookie))).isEqualTo("OK");
        assertThat(code(fetchAs(OP_TASK_RECON + "?taskId=" + baseBTaskLedByA + "&ym=2026-12", leadACookie)))
                .isEqualTo("OK");
        assertThat(code(postAs(leadACookie, OP_TASK_MEMBER, Map.of(
                "taskId", baseBTaskLedByA, "empId", empBaseB, "action", 1, "joinDate", "2026-12-01"))))
                .isEqualTo("OK");
        assertThat(code(postAs(leadACookie, OP_TASK_DAILY, Map.of(
                "taskId", baseBTaskLedByA, "empId", empBaseB, "reportDate", "2026-12-05", "qty", 60))))
                .isEqualTo("OK");
        assertThat(code(fetchAs(
                OP_TASK_DAILY_LOGS + "?taskId=" + baseBTaskLedByA + "&empId=" + empBaseB + "&date=2026-12-05",
                leadACookie))).isEqualTo("OK");

        assertThat(code(fetchAs(OP_TASK_DETAIL + "?taskId=" + baseBTaskOtherLeader, leadACookie)))
                .isEqualTo("BASEOP-1001");
        assertThat(code(postAs(leadACookie, OP_TASK_DAILY, Map.of(
                "taskId", baseBTaskOtherLeader, "empId", empBaseB, "reportDate", "2026-12-05", "qty", 10))))
                .isEqualTo("BASEOP-1001");

        jdbc.update("update prj_project set pm = ? where id = ?", "甲基地组长", projectId);
        assertThat(code(fetchAs(OP_TASK_DETAIL + "?taskId=" + baseBTaskOtherLeader, leadACookie))).isEqualTo("OK");
    }

    private void assertPricingDetailLocks() {
        String projJson = fetchAs("/api/project/" + PROJECT_CODE, adminCookie);
        List<Map<String, Object>> details = JsonPath.parse(projJson)
                .read("$.data.rows[0].pricingRows[0].stages[0].details", List.class);
        Map<String, Map<String, Object>> byId = new LinkedHashMap<>();
        details.forEach(p -> byId.put(String.valueOf(p.get("id")), p));
        assertThat(byId.get(String.valueOf(detail1Id)).get("keyLocked")).isEqualTo(true);
        assertThat(byId.get(String.valueOf(detail1Id)).get("deleteLocked")).isEqualTo(true);
        assertThat((List<String>) byId.get(String.valueOf(detail1Id)).get("keyLockReasons"))
                .contains("已关联未删除的基地任务");
        assertThat(byId.get(String.valueOf(detail2Id)).get("keyLocked")).isEqualTo(true);
        assertThat(byId.get(String.valueOf(detail3Id)).get("keyLocked")).isEqualTo(false);
    }

    private void assertQuitRejoinAndProxyLog(long taskId) {
        assertThat(code(postAs(leadACookie, OP_TASK_MEMBER, Map.of(
                "taskId", taskId, "empId", empBaseA, "action", 2)))).isEqualTo("OK");
        addOperatingMember(taskId, empBaseA, "2026-12-10");
        List<Map<String, Object>> dailies = rows(
                fetchAs("/api/base/task-dailies?taskId=" + taskId + "&ym=2026-12", leadACookie));
        assertThat(dailies).anySatisfy(d -> {
            assertThat(String.valueOf(d.get("empId"))).isEqualTo(String.valueOf(empBaseA));
            assertThat(d.get("reportDate")).isEqualTo("2026-12-05");
            assertThat(new BigDecimal(String.valueOf(d.get("qty")))).isEqualByComparingTo("80");
        });
        assertThat(code(postAs(leadACookie, OP_TASK_DAILY, Map.of(
                "taskId", taskId, "empId", empBaseA, "reportDate", "2026-12-05", "qty", 95)))).isEqualTo("OK");
        List<Map<String, Object>> logs = rows(fetchAs(
                OP_TASK_DAILY_LOGS + "?taskId=" + taskId + "&empId=" + empBaseA + "&date=2026-12-05",
                leadACookie));
        assertThat(logs).hasSize(2);
        assertThat(logs.get(1).get("selfFlag")).isEqualTo(false);
        assertThat(new BigDecimal(String.valueOf(logs.get(1).get("oldQty")))).isEqualByComparingTo("80");
        assertThat(new BigDecimal(String.valueOf(logs.get(1).get("newQty")))).isEqualByComparingTo("95");
    }

    private void assertOldWebAndAppIsolation(long opUnsettled, long opSettledHq, long legacyId) {
        List<Map<String, Object>> oldByProject = rows(fetchAs(
                TASKS + "?tab=byProject&projectCode=" + PROJECT_CODE, adminCookie));
        assertThat(oldByProject).extracting(r -> String.valueOf(r.get("id")))
                .containsExactly(String.valueOf(legacyId))
                .doesNotContain(String.valueOf(opUnsettled), String.valueOf(opSettledHq));
        Map<String, Object> baseARow = rows(fetchAs("/api/bases", adminCookie)).stream()
                .filter(b -> String.valueOf(b.get("id")).equals(String.valueOf(opBaseA)))
                .findFirst().orElseThrow();
        assertThat(String.valueOf(baseARow.get("runningTasks"))).isEqualTo("0");

        List<Map<String, Object>> appMine = rows(fetchAs(TASKS + "?tab=mine", empACookie));
        assertThat(appMine).extracting(r -> String.valueOf(r.get("id"))).contains(String.valueOf(opUnsettled));
        assertThat(code(daily(empACookie, opUnsettled, "2026-12-04", empBaseA, 55))).isEqualTo("OK");
    }

    private void assertPayrollIsolation(long opUnsettled, long opSettledHq, long legacyId) {
        List<Long> openIds = jdbc.queryForList(
                "select t.id from base_task t where t.project_id = ? and t.deleted = false and t.task_type = 'LEGACY'",
                Long.class, projectId);
        assertThat(openIds).containsExactly(legacyId);
        assertThat(payrollTaskRefMapper.openTasks(YearMonth.of(2026, 12).plusMonths(1).atDay(1).atStartOfDay()))
                .extracting(PayrollTaskRefMapper.TaskOpenRow::id).doesNotContain(opUnsettled, opSettledHq);
        assertThat(payrollTaskRefMapper.settledTaskIds("2026-12"))
                .doesNotContain(opUnsettled, opSettledHq).contains(legacyId);
        assertThat(payrollTaskRefMapper.overQtyRows("2026-12"))
                .extracting(PayrollTaskRefMapper.TaskOverQtyRow::taskId).doesNotContain(opUnsettled, opSettledHq);
        assertThat(payrollTaskRefMapper.memberRows())
                .extracting(PayrollTaskRefMapper.TaskMemberRow::taskId)
                .doesNotContain(opUnsettled, opSettledHq).contains(legacyId);
        assertThat(payrollTaskRefMapper.dailyRows(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)))
                .extracting(PayrollTaskRefMapper.TaskDailyQtyRow::taskId)
                .doesNotContain(opUnsettled, opSettledHq).contains(legacyId);
    }
}
