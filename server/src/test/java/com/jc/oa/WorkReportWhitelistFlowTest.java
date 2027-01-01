package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.report.service.ReportReminderWriteService;
import com.jc.oa.report.service.ReportSettleCalculateSupport;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 工作汇报白名单管理面集成测试 (真 HTTP + 真 PG):
 * 权限点/列表/候选/加入/重复与离职闸/移出; 白名单免每日提醒与月度结算整行不出现。
 */
class WorkReportWhitelistFlowTest extends WorkReportAdminTestSupport {

    @BeforeEach
    void clearSeedAttendanceMembers() {
        jdbc.update("delete from hros_att_group_member");
    }

    @Autowired
    ReportSettleCalculateSupport calculateSupport;
    @Autowired
    ReportReminderWriteService reminderWriteService;

    @Test
    @DisplayName("白名单管理: 权限点/候选/加入/重复与离职闸/移出/移出后不存在")
    void whitelistManagement() {
        assertThat(code(getAs(aCookie, READ + "/whitelist"))).isEqualTo("REPORT-1022");
        assertThat(statusOfPostAs(aCookie, READ + "/whitelist/add",
                Map.of("employeeId", String.valueOf(aEmpId)))).isEqualTo(403);
        assertThat(code(getAs(mgrCookie, READ + "/whitelist-candidates?keyword=wra_a")))
                .isEqualTo("OK");

        assertThat(code(postAs(mgrCookie, READ + "/whitelist/add",
                Map.of("employeeId", String.valueOf(aEmpId), "reason", "高管")))).isEqualTo("OK");
        assertThat(code(postAs(mgrCookie, READ + "/whitelist/add",
                Map.of("employeeId", String.valueOf(aEmpId))))).isEqualTo("REPORT-1024");
        assertThat(code(postAs(mgrCookie, READ + "/whitelist/add",
                Map.of("employeeId", String.valueOf(resignedEmpId))))).isEqualTo("REPORT-1023");
        assertThat(code(postAs(mgrCookie, READ + "/whitelist/add",
                Map.of("employeeId", "99999999")))).isEqualTo("REPORT-1023");

        String rows = getAs(mgrCookie, READ + "/whitelist");
        assertThat(JsonPath.parse(rows).read("$.data.rows[0].employeeName", String.class))
                .isEqualTo("甲本部门");
        assertThat(JsonPath.parse(rows).read("$.data.rows[0].reason", String.class)).isEqualTo("高管");
        assertThat(JsonPath.parse(rows).read("$.data.rows[0].operatorName", String.class))
                .isEqualTo("汇报管理员");
        String cands = getAs(mgrCookie, READ + "/whitelist-candidates?keyword=wra_a");
        assertThat(JsonPath.parse(cands).read("$.data.rows[*].employeeId", List.class))
                .doesNotContain(String.valueOf(aEmpId));

        assertThat(code(postAs(mgrCookie, READ + "/whitelist/remove",
                Map.of("employeeId", String.valueOf(aEmpId))))).isEqualTo("OK");
        assertThat(JsonPath.parse(getAs(mgrCookie, READ + "/whitelist"))
                .read("$.data.rows.length()", Integer.class)).isEqualTo(0);
        assertThat(code(postAs(mgrCookie, READ + "/whitelist/remove",
                Map.of("employeeId", String.valueOf(aEmpId))))).isEqualTo("REPORT-1025");
    }

    @Test
    @DisplayName("白名单豁免: 月度结算整行不出现; 每日提醒跳过白名单员工; 移出后恢复")
    void whitelistExemptsReminderAndSettlement() {
        insertReport(aId, "甲本部门", LocalDate.of(2026, 10, 1), "结算月日报");
        long groupId = insertFixedGroup(aEmpId, bEmpId);
        assertThat(code(postAs(mgrCookie, READ + "/whitelist/add",
                Map.of("employeeId", String.valueOf(aEmpId))))).isEqualTo("OK");

        YearMonth oct = YearMonth.of(2026, 10);
        ReportSettleCalculateSupport.CalcResult calc = calculateSupport.calculate(groupId, oct,
                LocalDateTime.of(2026, 11, 2, 10, 0), LocalTime.of(17, 50));
        assertThat(calc.rows().stream().map(r -> r.getEmployeeId()).toList())
                .containsExactlyInAnyOrder(bEmpId);

        assertThat(code(postAs(mgrCookie, READ + "/whitelist/remove",
                Map.of("employeeId", String.valueOf(aEmpId))))).isEqualTo("OK");
        ReportSettleCalculateSupport.CalcResult restored = calculateSupport.calculate(groupId, oct,
                LocalDateTime.of(2026, 11, 2, 10, 0), LocalTime.of(17, 50));
        assertThat(restored.rows().stream().map(r -> r.getEmployeeId()).toList())
                .containsExactlyInAnyOrder(aEmpId, bEmpId);

        assertThat(code(postAs(mgrCookie, READ + "/whitelist/add",
                Map.of("employeeId", String.valueOf(aEmpId))))).isEqualTo("OK");
        OaTime.pinForTest(LocalDateTime.of(2026, 12, 25, 9, 10));
        ReportReminderWriteService.ScanResult result = reminderWriteService.fireDue();
        assertThat(result.missing()).isEqualTo(1);
        assertThat(jdbc.queryForList(
                "select user_id from work_report_remind order by user_id", Long.class))
                .containsExactly(bId);
    }
}