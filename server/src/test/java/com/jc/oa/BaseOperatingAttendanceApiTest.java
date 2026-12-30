package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

/**
 * 基地经营考勤专有读写端点、绕开组织数据域、权限点隔离与历史封账归属查询导出测试 (ticket 02).
 */
@Tag("data-safety")
class BaseOperatingAttendanceApiTest extends BaseOperatingAttendanceFixture {

    @Test
    @DisplayName("T02-04 基地考勤排班/调班改判留痕/代确认/封账与历史导出 + 跨基地与权限点隔离")
    void baseOperatingAttendance_supportsSchedulingOverridesSealExport_andEnforcesBaseAndPointIsolation() {
        String mgrCookie = setupManagerWithBaseAScope();
        long mgrUserId = userIdOf(empHq);
        String viewerCookie = accountWithPoints(empA2, uniq("bo_att_view"), "menu:base-operating", "act:baseoperating.view");
        String cashierCookie = accountWithPoints(empA1, uniq("bo_att_csh"), "menu:base-operating", "act:baseoperating.payconfirm");

        long schedGroupId = createScheduledGroupAndApplyOverrides(mgrCookie, viewerCookie);
        confirmAndSealScheduleGroup(mgrCookie, schedGroupId);
        assertPermissionAndScopeIsolation(mgrCookie, viewerCookie, cashierCookie, schedGroupId);
        assertCrossBaseExportDownloadIsolation(mgrCookie, viewerCookie, schedGroupId);
        assertHistoricalQueriesAfterUnbindAndRebind(mgrCookie, schedGroupId, mgrUserId);
    }

    private String setupManagerWithBaseAScope() {
        String mgrCookie = accountWithPoints(empHq, uniq("bo_att_mgr"),
                "menu:base-operating", "act:baseoperating.view", "act:baseoperating.payroll");
        long mgrUserId = userIdOf(empHq);
        jdbc.update("update sys_user set data_scope = 3 where id = ?", mgrUserId);
        assertThat(code(getAs(mgrCookie, "/api/base-operating/attendance/groups?baseId=" + baseA)))
                .isEqualTo("BASEOP-1001");
        assertOk(post("/api/base-operating/user-scope", Map.of(
                "userId", mgrUserId, "scopeMode", "SPECIFIED", "baseIds", List.of(baseA))));

        String hqHrCookie = accountWithPoints(null, uniq("bo_hq_hr"),
                "menu:base-operating", "act:baseoperating.view", "act:baseoperating.payroll");
        jdbc.update("update sys_user set data_scope = 1 where id = ?",
                idOf("select max(id) from sys_user where deleted = false"));
        assertThat(code(getAs(hqHrCookie, "/api/base-operating/attendance/groups?baseId=" + baseA)))
                .isEqualTo("BASEOP-1001");
        return mgrCookie;
    }

    private long createScheduledGroupAndApplyOverrides(String mgrCookie, String viewerCookie) {
        long shiftId = stdShift();
        String schedResp = postAs(mgrCookie, "/api/base-operating/attendance/group/save?baseId=" + baseA, Map.of(
                "name", uniq("BO-SCHED"), "shiftId", String.valueOf(shiftId), "attendanceType", 2,
                "workdays", MON_TO_FRI, "employeeIds", List.of(String.valueOf(empA1), String.valueOf(empA2))));
        assertOk(schedResp);
        long schedGroupId = Long.parseLong(JsonPath.parse(schedResp).read("$.data.group.id", String.class));

        assertOk(postAs(mgrCookie, "/api/base-operating/attendance/day-shift/set?baseId=" + baseA, Map.of(
                "employeeId", String.valueOf(empA1), "date", "2026-08-03", "shiftId", String.valueOf(shiftId))));
        assertOk(postAs(mgrCookie, "/api/base-operating/attendance/daily-adjust/set?baseId=" + baseA, Map.of(
                "employeeId", String.valueOf(empA1), "date", "2026-08-03", "value", 3, "reason", "基地现场排班核实免计正常")));

        String logsJson = getAs(viewerCookie, "/api/base-operating/attendance/daily-adjust/logs?baseId="
                + baseA + "&employeeId=" + empA1 + "&date=2026-08-03");
        assertOk(logsJson);
        assertThat(plainRows(logsJson)).hasSize(1);
        assertThat(String.valueOf(plainRows(logsJson).get(0).get("reason"))).isEqualTo("基地现场排班核实免计正常");
        return schedGroupId;
    }

    private void confirmAndSealScheduleGroup(String mgrCookie, long schedGroupId) {
        assertOk(postAs(mgrCookie, "/api/base-operating/attendance/monthly/recalc-group?baseId=" + baseA, Map.of(
                "groupId", String.valueOf(schedGroupId), "year", "2026", "month", "8")));
        assertOk(postAs(mgrCookie, "/api/base-operating/attendance/monthly/confirm?baseId=" + baseA, ymOf(empA1, 2026, 8)));
        assertOk(postAs(mgrCookie, "/api/base-operating/attendance/monthly/confirm?baseId=" + baseA, ymOf(empA2, 2026, 8)));
        pin("2026-09-01 09:00:00");
        assertOk(postAs(mgrCookie, "/api/base-operating/attendance/monthly/seal?baseId=" + baseA, gmOf(schedGroupId, 2026, 8)));
    }

    private void assertPermissionAndScopeIsolation(String mgrCookie, String viewerCookie,
            String cashierCookie, long schedGroupId) {
        assertThat(statusOfPost(viewerCookie, "/api/base-operating/attendance/monthly/unseal?baseId=" + baseA,
                Map.of("groupId", String.valueOf(schedGroupId), "year", "2026", "month", "8", "remark", "测试")))
                .isEqualTo(403);
        String exportResp = postAs(viewerCookie, "/api/base-operating/attendance/monthly/export",
                Map.of("baseId", baseA, "year", "2026", "month", "8", "groupId", String.valueOf(schedGroupId)));
        assertOk(exportResp);
        assertThat(extractExportPath(dataValue(exportResp, "url")))
                .startsWith("attendance-export/base-" + baseA + "/");

        assertThat(code(postAs(mgrCookie, "/api/base-operating/attendance/monthly/export?baseId=" + baseA,
                Map.of("baseId", baseB, "year", "2026", "month", "8")))).isEqualTo("BASEOP-1001");
        assertThat(code(postAs(mgrCookie, "/api/base-operating/attendance/group/save?baseId=" + baseA, Map.of(
                "name", uniq("BO-MISMATCH"), "shiftId", String.valueOf(stdShift()), "attendanceType", 1,
                "workdays", MON_TO_FRI, "baseId", String.valueOf(baseB))))).isEqualTo("BASEOP-1001");

        assertThat(code(getAs(cashierCookie, "/api/base-operating/attendance/monthlies?baseId="
                + baseA + "&year=2026&month=8"))).isEqualTo("BASEOP-1007");
        assertThat(statusOfPost(cashierCookie, "/api/base-operating/attendance/monthly/export",
                Map.of("baseId", baseA, "year", "2026", "month", "8"))).isEqualTo(403);

        long hqGroup = fixedGroup();
        assertThat(code(getAs(mgrCookie, "/api/base-operating/attendance/groups?baseId=" + baseB))).isEqualTo("BASEOP-1001");
        assertThat(code(getAs(mgrCookie, "/api/base-operating/attendance/group?baseId=" + baseA + "&id=" + hqGroup)))
                .isEqualTo("BASEOP-1001");
        assertThat(code(getAs(mgrCookie, "/api/base-operating/attendance/groups"))).isEqualTo("BASEOP-1003");
    }

    private void assertHistoricalQueriesAfterUnbindAndRebind(String mgrCookie, long schedGroupId, long mgrUserId) {
        assertOk(postAs(mgrCookie, "/api/base-operating/attendance/member/unbind?baseId=" + baseA, Map.of(
                "groupId", String.valueOf(schedGroupId),
                "employeeIds", List.of(String.valueOf(empA1), String.valueOf(empA2)), "confirmUnsettled", true)));
        assertOk(post("/api/base/save", Map.of(
                "id", baseA, "name", "常州二期基地", "deptId", deptANew, "status", 1, "confirmRebind", true)));

        String histJson = getAs(mgrCookie, "/api/base-operating/attendance/monthlies?baseId="
                + baseA + "&year=2026&month=8&groupId=" + schedGroupId);
        assertOk(histJson);
        assertThat(rows(histJson)).extracting(r -> String.valueOf(r.get("employeeId")))
                .containsExactlyInAnyOrder(String.valueOf(empA1), String.valueOf(empA2));
        assertThat(rows(histJson)).allSatisfy(r -> {
            assertThat(r.get("sealed")).isEqualTo(true);
            assertThat(String.valueOf(r.get("confirmedBy"))).isEqualTo(String.valueOf(mgrUserId));
        });
        assertOk(postAs(mgrCookie, "/api/base-operating/attendance/monthly/export",
                Map.of("baseId", baseA, "year", "2026", "month", "8", "groupId", String.valueOf(schedGroupId))));
    }

    private void assertCrossBaseExportDownloadIsolation(String mgrCookie, String viewerCookie, long schedGroupId) {
        String baseAExport = postAs(viewerCookie, "/api/base-operating/attendance/monthly/export",
                Map.of("baseId", baseA, "year", "2026", "month", "8", "groupId", String.valueOf(schedGroupId)));
        String baseAPath = extractExportPath(dataValue(baseAExport, "url"));
        assertThat(baseAPath).startsWith("attendance-export/base-" + baseA + "/");
        ResponseEntity<byte[]> ownBytes = downloadExportBytes(mgrCookie, baseA, baseAPath);
        assertThat(ownBytes.getStatusCode().value()).isEqualTo(200);
        assertThat(ownBytes.getBody()).isNotNull();
        assertThat(ownBytes.getBody()[0]).isEqualTo((byte) 'P');
        assertThat(ownBytes.getBody()[1]).isEqualTo((byte) 'K');

        String baseBExport = post("/api/base-operating/attendance/monthly/export",
                Map.of("baseId", baseB, "year", "2026", "month", "8"));
        assertOk(baseBExport);
        String baseBPath = extractExportPath(dataValue(baseBExport, "url"));
        assertThat(baseBPath).startsWith("attendance-export/base-" + baseB + "/");

        String hqExport = post("/api/attendance/monthly/export", Map.of("year", "2026", "month", "8"));
        assertOk(hqExport);
        String hqPath = extractExportPath(dataValue(hqExport, "url"));
        assertThat(hqPath).startsWith("attendance-export/").doesNotContain("base-");

        assertThat(code(downloadExportString(mgrCookie, baseA, baseBPath))).isEqualTo("BASEOP-1001");
        assertThat(code(downloadExportString(viewerCookie, baseA, baseBPath))).isEqualTo("BASEOP-1001");
        assertThat(code(downloadExportString(mgrCookie, baseB, baseBPath))).isEqualTo("BASEOP-1001");
        assertThat(code(downloadExportString(mgrCookie, baseA, hqPath))).isEqualTo("BASEOP-1001");
        assertThat(code(downloadExportString(mgrCookie, baseA,
                "attendance-export/base-" + baseA + "/../" + hqPath.substring("attendance-export/".length()))))
                .isEqualTo("BASEOP-1001");
    }

    private static String extractExportPath(String url) {
        int idx = url.indexOf("path=");
        assertThat(idx).isGreaterThanOrEqualTo(0);
        String raw = url.substring(idx + 5);
        int amp = raw.indexOf('&');
        if (amp >= 0) {
            raw = raw.substring(0, amp);
        }
        return URLDecoder.decode(raw, StandardCharsets.UTF_8);
    }

    private ResponseEntity<byte[]> downloadExportBytes(String cookie, long baseId, String path) {
        String url = "/api/base-operating/attendance/monthly/export/download?baseId=" + baseId
                + "&path=" + java.net.URLEncoder.encode(path, StandardCharsets.UTF_8);
        return rest.exchange(url, HttpMethod.POST, new HttpEntity<>(cookieHeader(cookie)), byte[].class);
    }

    private String downloadExportString(String cookie, long baseId, String path) {
        String url = "/api/base-operating/attendance/monthly/export/download?baseId=" + baseId
                + "&path=" + java.net.URLEncoder.encode(path, StandardCharsets.UTF_8);
        return rest.exchange(url, HttpMethod.POST, new HttpEntity<>(cookieHeader(cookie)), String.class).getBody();
    }
}
