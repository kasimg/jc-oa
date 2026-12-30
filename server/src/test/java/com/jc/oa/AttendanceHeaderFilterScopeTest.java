package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.hros.datascope.OrgScopeConstants;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 考勤管理与基地经营考勤数据安全隔离集成测试:
 * 1) 本部考勤 (打卡流水/日汇总/月报/假期余额) 主列表与交叉分面共享 OrgDataScopeService 谓词;
 * 2) 基地经营考勤 (考勤组/月报) 主列表与交叉分面严格受 BaseAccessScopeService + base_id 隔离,
 *    并保持整组封账后解绑/重绑组织节点时的历史快照隔离语义。
 */
@Tag("data-safety")
class AttendanceHeaderFilterScopeTest extends BaseOperatingAttendanceFixture {

    @Test
    @DisplayName("本部考勤列表与交叉分面严格按部门数据范围隔离, 绝不泄露他部门员工与计数")
    void hqAttendanceListAndFacetsEnforceOrgScope() {
        long hqDeptA = insertDept(uniq("HQ-SCOPE-A"), 2, deptHq);
        long hqDeptB = insertDept(uniq("HQ-SCOPE-B"), 2, deptHq);
        long hqA1 = onboard(uniq("HQA1"), "本部甲一", 0, LocalDate.of(2026, 1, 5));
        long hqA2 = onboard(uniq("HQA2"), "本部甲二", 0, LocalDate.of(2026, 1, 5));
        long hqB1 = onboard(uniq("HQB1"), "本部乙一", 0, LocalDate.of(2026, 1, 5));
        moveTo(hqA1, hqDeptA);
        moveTo(hqA2, hqDeptA);
        moveTo(hqB1, hqDeptB);
        long grpId = fixedGroup();
        assertOk(bind(grpId, hqA1));
        assertOk(bind(grpId, hqB1));
        recordPunchPair(hqA1);
        recordPunchPair(hqB1);
        assertOk(post("/api/attendance/monthly/recalc-group", Map.of(
                "groupId", String.valueOf(grpId), "year", "2026", "month", "7")));
        String scopedCookie = account(hqA2);
        jdbc.update("update sys_user set data_scope = ? where id = ?",
                OrgScopeConstants.SCOPE_DEPT_SUBTREE, userIdOf(hqA2));
        assertHqPunchesAndDailiesScoped(scopedCookie, hqA1, hqB1);
        assertHqMonthliesAndBalancesScoped(scopedCookie, hqA1, hqA2, hqB1);
    }

    @Test
    @DisplayName("基地考勤组与月报主列表及交叉分面严格按基地访问范围隔离, 封账快照历史查询不越界")
    void baseOperatingAttendanceListAndFacetsEnforceBaseAndSealIsolation() {
        String mgrCookie = accountWithPoints(empHq, uniq("bo_thf_mgr"),
                "menu:base-operating", "act:baseoperating.view", "act:baseoperating.payroll");
        assertOk(post("/api/base-operating/user-scope", Map.of(
                "userId", userIdOf(empHq), "scopeMode", "SPECIFIED", "baseIds", List.of(baseA))));
        long shiftId = stdShift();
        long grpA = saveBaseGroup("BO-THF-A", shiftId, 1, baseA, empA1, empA2);
        long grpB = saveBaseGroup("BO-THF-B", shiftId, 1, baseB, empB1);
        assertOk(postAs(mgrCookie, "/api/base-operating/attendance/monthly/recalc-group?baseId=" + baseA,
                Map.of("groupId", String.valueOf(grpA), "year", "2026", "month", "8")));
        assertOk(post("/api/attendance/monthly/recalc-group",
                Map.of("groupId", String.valueOf(grpB), "year", "2026", "month", "8")));
        assertBaseGroupsAndMonthliesScoped(mgrCookie, grpB);
        assertBaseSealedHistoricalFacetIsolation(mgrCookie, grpA);
    }

    private void recordPunchPair(long empId) {
        assertOk(post("/api/attendance/punch/record", Map.of(
                "employeeId", String.valueOf(empId), "punchType", 1,
                "punchedAt", "2026-07-06 08:55:00", "stageNo", 1)));
        assertOk(post("/api/attendance/punch/record", Map.of(
                "employeeId", String.valueOf(empId), "punchType", 2,
                "punchedAt", "2026-07-06 18:05:00", "stageNo", 1)));
    }

    private void assertHqPunchesAndDailiesScoped(String scopedCookie, long hqA1, long hqB1) {
        String punchList = getAs(scopedCookie, "/api/attendance/punches?from=2026-07-06&to=2026-07-06&size=100");
        assertOk(punchList);
        assertThat(rows(punchList)).extracting(r -> String.valueOf(r.get("employeeId")))
                .contains(String.valueOf(hqA1)).doesNotContain(String.valueOf(hqB1));
        String punchFacet = getAs(scopedCookie,
                "/api/attendance/punches/facets?from=2026-07-06&to=2026-07-06&facetCol=employeeName");
        assertOk(punchFacet);
        assertThat(facetItems(punchFacet)).extracting(m -> String.valueOf(m.get("value")))
                .contains(String.valueOf(hqA1)).doesNotContain(String.valueOf(hqB1));
        assertThat(facetItems(getAs(scopedCookie,
                "/api/attendance/punches/facets?from=2026-07-06&to=2026-07-06&facetCol=employeeName&facetKw=本部乙一")))
                .isEmpty();
        String dailyFacet = getAs(scopedCookie,
                "/api/attendance/dailies/facets?from=2026-07-06&to=2026-07-06&facetCol=employeeName");
        assertOk(dailyFacet);
        assertThat(facetItems(dailyFacet)).extracting(m -> String.valueOf(m.get("value")))
                .contains(String.valueOf(hqA1)).doesNotContain(String.valueOf(hqB1));
    }

    private void assertHqMonthliesAndBalancesScoped(String scopedCookie, long hqA1, long hqA2, long hqB1) {
        String monthlyList = getAs(scopedCookie, "/api/attendance/monthlies?year=2026&month=7&size=100");
        assertOk(monthlyList);
        assertThat(rows(monthlyList)).extracting(r -> String.valueOf(r.get("employeeId")))
                .contains(String.valueOf(hqA1)).doesNotContain(String.valueOf(hqB1));
        String monthlyFacet = getAs(scopedCookie,
                "/api/attendance/monthlies/facets?year=2026&month=7&facetCol=employee");
        assertOk(monthlyFacet);
        assertThat(facetItems(monthlyFacet)).extracting(m -> String.valueOf(m.get("value")))
                .contains(String.valueOf(hqA1)).doesNotContain(String.valueOf(hqB1));
        String balList = getAs(scopedCookie, "/api/attendance/leave-balances?year=2026");
        assertOk(balList);
        assertThat(rows(balList)).extracting(r -> String.valueOf(r.get("employeeId")))
                .contains(String.valueOf(hqA1), String.valueOf(hqA2)).doesNotContain(String.valueOf(hqB1));
        String balFacet = getAs(scopedCookie, "/api/attendance/leave-balances/facets?year=2026&facetCol=employeeName");
        assertOk(balFacet);
        assertThat(facetItems(balFacet)).extracting(m -> String.valueOf(m.get("value")))
                .contains(String.valueOf(hqA1)).doesNotContain(String.valueOf(hqB1));
    }

    private void assertBaseGroupsAndMonthliesScoped(String mgrCookie, long grpB) {
        String grpFacetA = getAs(mgrCookie, "/api/base-operating/attendance/groups/facets?baseId="
                + baseA + "&facetCol=name");
        assertOk(grpFacetA);
        assertThat(facetItems(grpFacetA)).extracting(m -> String.valueOf(m.get("value")))
                .anySatisfy(v -> assertThat(v).startsWith("BO-THF-A"))
                .noneSatisfy(v -> assertThat(v).startsWith("BO-THF-B"));
        assertThat(code(getAs(mgrCookie, "/api/base-operating/attendance/groups/facets?baseId="
                + baseB + "&facetCol=name"))).isEqualTo("BASEOP-1001");
        String mFacetA = getAs(mgrCookie, "/api/base-operating/attendance/monthlies/facets?baseId="
                + baseA + "&year=2026&month=8&facetCol=employeeName");
        assertOk(mFacetA);
        assertThat(facetItems(mFacetA)).extracting(m -> String.valueOf(m.get("value")))
                .containsExactlyInAnyOrder(String.valueOf(empA1), String.valueOf(empA2));
        assertThat(code(getAs(mgrCookie, "/api/base-operating/attendance/monthlies/facets?baseId="
                + baseB + "&year=2026&month=8&facetCol=employeeName"))).isEqualTo("BASEOP-1001");
        assertThat(code(getAs(mgrCookie, "/api/base-operating/attendance/monthlies/facets?baseId="
                + baseA + "&year=2026&month=8&groupId=" + grpB + "&facetCol=employeeName")))
                .isEqualTo("BASEOP-1001");
    }

    private void assertBaseSealedHistoricalFacetIsolation(String mgrCookie, long grpA) {
        assertOk(postAs(mgrCookie, "/api/base-operating/attendance/monthly/confirm?baseId=" + baseA,
                Map.of("employeeId", String.valueOf(empA1), "year", "2026", "month", "8")));
        assertOk(postAs(mgrCookie, "/api/base-operating/attendance/monthly/confirm?baseId=" + baseA,
                Map.of("employeeId", String.valueOf(empA2), "year", "2026", "month", "8")));
        pin("2026-09-01 09:00:00");
        assertOk(postAs(mgrCookie, "/api/base-operating/attendance/monthly/seal?baseId=" + baseA,
                Map.of("groupId", String.valueOf(grpA), "year", "2026", "month", "8")));
        assertOk(postAs(mgrCookie, "/api/base-operating/attendance/member/unbind?baseId=" + baseA,
                Map.of("groupId", String.valueOf(grpA),
                        "employeeIds", List.of(String.valueOf(empA1), String.valueOf(empA2)),
                        "confirmUnsettled", true)));
        assertOk(post("/api/base/save", Map.of(
                "id", baseA, "name", "常州二期基地", "deptId", deptANew, "status", 1, "confirmRebind", true)));
        String sealedFacet = getAs(mgrCookie, "/api/base-operating/attendance/monthlies/facets?baseId="
                + baseA + "&year=2026&month=8&groupId=" + grpA + "&facetCol=sealed");
        assertOk(sealedFacet);
        assertThat(facetItems(sealedFacet)).extracting(m -> String.valueOf(m.get("value")))
                .containsExactly("true");
        assertThat(facetItems(sealedFacet)).extracting(m -> ((Number) m.get("count")).intValue())
                .containsExactly(2);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> facetItems(String json) {
        return JsonPath.parse(json).read("$.data.rows.items", List.class);
    }
}
