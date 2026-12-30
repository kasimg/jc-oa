package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 考勤管理 8 个读端点表头统一筛选、三态排序、交叉分面与防注入/上限截断真库集成测试。
 */
class AttendanceHeaderFilterTest extends AttendanceTestSupport {

    @Test
    @DisplayName("打卡流水与日汇总支持表头筛选、空值、三态排序、交叉分面与 200 上限截断")
    void punchesAndDailiesSupportFilterSortFacetsAndLimit() {
        long grpId = group(stdShift(), 1, MON_TO_FRI);
        long e1 = employeeNamed(grpId, "考勤甲");
        long e2 = employeeNamed(grpId, "考勤乙");
        seedPunchesAndRecalcDaily(e1, e2);
        assertPunchesFilterSortAndFacets(e1, e2);
        assertDailiesFilterAndFacets(e1, e2);
    }

    @Test
    @DisplayName("月报与假期余额支持数值区间、枚举、空白排序压后与交叉分面")
    void monthliesAndLeaveBalancesSupportFilterSortAndFacets() {
        long grpId = fixedGroup();
        long e1 = employeeNamed(grpId, "月报甲");
        long e2 = employeeNamed(grpId, "月报乙");
        seedMonthlyPair(grpId, e1, e2);
        assertMonthlyFilterAndFacets(grpId, e2);
        assertLeaveBalancesFilterSortAndFacets(e1, e2);
    }

    @Test
    @DisplayName("考勤组、班次、打卡点与 WiFi 读端点及分面支持拆值多选与空值筛选")
    void configTablesSupportFilterSortAndFacets() {
        long s1 = stdShift();
        long g1 = group(s1, 1, List.of(1, 3, 5));
        assertGroupAndShiftFilterFacets(s1, g1);
        assertCardPointAndWifiFilterFacets();
    }

    @Test
    @DisplayName("考勤全读端点拒绝未知列、注入载荷与非法排序/分面参数")
    void rejectsInvalidColumnsAcrossAttendanceEndpoints() {
        for (String endpoint : List.of(
                "/api/attendance/punches", "/api/attendance/dailies", "/api/attendance/monthlies",
                "/api/attendance/leave-balances", "/api/attendance/groups", "/api/attendance/shifts",
                "/api/attendance/card-points", "/api/attendance/card-wifis")) {
            assertThat(code(getUri(endpoint + "?colFilters=" + encode("{\"badCol\":{\"values\":[\"1\"]}}"))))
                    .as(endpoint).isEqualTo("TF-1002");
            assertThat(code(get(endpoint + "?sortKey=id;drop&sortDir=asc"))).as(endpoint).isEqualTo("TF-1002");
            assertThat(code(get(endpoint + "/facets"))).as(endpoint).isEqualTo("TF-1006");
            assertThat(code(get(endpoint + "/facets?facetCol=nonExist"))).as(endpoint).isEqualTo("TF-1002");
        }
    }

    private void seedPunchesAndRecalcDaily(long e1, long e2) {
        recordDayPunches(e1, "2026-07-06 08:55:00", "2026-07-06 18:05:00");
        recordDayPunches(e2, "2026-07-06 09:15:00", "2026-07-06 18:05:00");
        assertOk(post("/api/attendance/daily/recalc", Map.of(
                "employeeId", String.valueOf(e1), "startDate", "2026-07-06", "endDate", "2026-07-06")));
        assertOk(post("/api/attendance/daily/recalc", Map.of(
                "employeeId", String.valueOf(e2), "startDate", "2026-07-06", "endDate", "2026-07-06")));
    }

    private void seedMonthlyPair(long grpId, long e1, long e2) {
        recordDayPunches(e1, "2026-07-06 08:55:00", "2026-07-06 18:05:00");
        recordDayPunches(e2, "2026-07-06 09:20:00", "2026-07-06 18:05:00");
        assertOk(post("/api/attendance/monthly/recalc-group", Map.of(
                "groupId", String.valueOf(grpId), "year", "2026", "month", "7")));
        assertOk(post("/api/attendance/monthly/confirm", Map.of(
                "employeeId", String.valueOf(e1), "year", "2026", "month", "7")));
    }

    private void recordDayPunches(long empId, String onAt, String offAt) {
        assertOk(post("/api/attendance/punch/record", Map.of(
                "employeeId", String.valueOf(empId), "punchType", 1, "punchedAt", onAt, "stageNo", 1)));
        assertOk(post("/api/attendance/punch/record", Map.of(
                "employeeId", String.valueOf(empId), "punchType", 2, "punchedAt", offAt, "stageNo", 1)));
    }

    private void assertPunchesFilterSortAndFacets(long e1, long e2) {
        String punchFilter = encode("{\"employeeName\":{\"values\":[\"" + e1 + "\",\"" + e2 + "\"]},"
                + "\"punchTypeText\":{\"values\":[\"1\"]}}");
        String punchesJson = getUri("/api/attendance/punches?from=2026-07-06&to=2026-07-06"
                + "&sortKey=punchedAt&sortDir=asc&colFilters=" + punchFilter);
        assertOk(punchesJson);
        assertThat(rows(punchesJson)).extracting(r -> String.valueOf(r.get("employeeId")))
                .containsExactly(String.valueOf(e1), String.valueOf(e2));
        String punchFacet = getUri("/api/attendance/punches/facets?from=2026-07-06&to=2026-07-06"
                + "&facetCol=punchTypeText&colFilters=" + punchFilter);
        assertOk(punchFacet);
        assertThat(facetItems(punchFacet)).extracting(m -> String.valueOf(m.get("value"))).contains("1", "2");
        String punchLimited = getUri("/api/attendance/punches/facets?from=2026-07-06&to=2026-07-06"
                + "&facetCol=employeeName&limit=1&colFilters="
                + encode("{\"employeeName\":{\"values\":[\"" + e1 + "\",\"" + e2 + "\"]}}"));
        assertOk(punchLimited);
        assertThat(facetItems(punchLimited)).hasSize(1);
        assertThat(JsonPath.parse(punchLimited).read("$.data.rows.truncated", Boolean.class)).isTrue();
    }

    private void assertDailiesFilterAndFacets(long e1, long e2) {
        String dailyBaseFilter = encode("{\"employeeName\":{\"values\":[\"" + e1 + "\",\"" + e2 + "\"]}}");
        String dailyBlank = getUri("/api/attendance/dailies?from=2026-07-06&to=2026-07-06&colFilters="
                + encode("{\"employeeName\":{\"values\":[\"" + e1 + "\",\"" + e2 + "\"]},"
                + "\"lateEarly\":{\"values\":[\"__BLANK__\"]}}"));
        assertOk(dailyBlank);
        assertThat(rows(dailyBlank)).extracting(r -> String.valueOf(r.get("employeeId")))
                .containsExactly(String.valueOf(e1));
        String dailyLate = getUri("/api/attendance/dailies?from=2026-07-06&to=2026-07-06&colFilters="
                + encode("{\"employeeName\":{\"values\":[\"" + e1 + "\",\"" + e2 + "\"]},"
                + "\"lateEarly\":{\"contains\":\"迟到 15\"}}"));
        assertOk(dailyLate);
        assertThat(rows(dailyLate)).extracting(r -> String.valueOf(r.get("employeeId")))
                .containsExactly(String.valueOf(e2));
        String dailyFacet = getUri("/api/attendance/dailies/facets?from=2026-07-06&to=2026-07-06"
                + "&facetCol=statusText&colFilters=" + dailyBaseFilter);
        assertOk(dailyFacet);
        assertThat(facetItems(dailyFacet)).extracting(m -> String.valueOf(m.get("value")))
                .containsExactlyInAnyOrder("1", "2");
    }

    private void assertMonthlyFilterAndFacets(long grpId, long e2) {
        String mFilter = encode("{\"ym\":{\"values\":[\"2026-07\"]},\"late\":{\"min\":\"0.01\"}}");
        String monthliesJson = getUri("/api/attendance/monthlies?groupId=" + grpId + "&colFilters=" + mFilter);
        assertOk(monthliesJson);
        assertThat(rows(monthliesJson)).extracting(r -> String.valueOf(r.get("employeeId")))
                .containsExactly(String.valueOf(e2));
        // MONTH 列接收 YYYY-MM-DD 区间边界 & 数值严格不等号 minExcl=true 拦截 0 值放行正数
        String rangeExclFilter = encode("{\"ym\":{\"dateMode\":\"range\",\"min\":\"2026-07-01\",\"max\":\"2026-07-31\"},"
                + "\"late\":{\"min\":\"0\",\"minExcl\":true}}");
        String rangeExclJson = getUri("/api/attendance/monthlies?groupId=" + grpId + "&colFilters=" + rangeExclFilter);
        assertOk(rangeExclJson);
        assertThat(rows(rangeExclJson)).extracting(r -> String.valueOf(r.get("employeeId")))
                .containsExactly(String.valueOf(e2));
        String mFacet = getUri("/api/attendance/monthlies/facets?groupId=" + grpId
                + "&facetCol=confirmStatusText&colFilters=" + mFilter);
        assertOk(mFacet);
        assertThat(facetItems(mFacet)).extracting(m -> String.valueOf(m.get("value"))).containsExactly("0");
    }

    private void assertLeaveBalancesFilterSortAndFacets(long e1, long e2) {
        assertOk(post("/api/attendance/leave-balance/save", Map.of(
                "employeeId", String.valueOf(e1), "leaveType", 5, "year", "2026",
                "grantedDays", 5, "remark", "特批年假")));
        String balFilter = encode("{\"employeeName\":{\"values\":[\"" + e1 + "\",\"" + e2 + "\"]},"
                + "\"leaveType\":{\"values\":[\"5\"]}}");
        String balSorted = getUri("/api/attendance/leave-balances?year=2026&sortKey=remark&sortDir=desc"
                + "&colFilters=" + balFilter);
        assertOk(balSorted);
        assertThat(rows(balSorted)).extracting(r -> String.valueOf(r.get("employeeId")))
                .containsExactly(String.valueOf(e1), String.valueOf(e2));
        String balFacet = getUri("/api/attendance/leave-balances/facets?year=2026"
                + "&facetCol=remark&colFilters=" + balFilter);
        assertOk(balFacet);
        assertThat(facetItems(balFacet)).extracting(m -> String.valueOf(m.get("value")))
                .containsExactlyInAnyOrder("特批年假", "__BLANK__");
    }

    private void assertGroupAndShiftFilterFacets(long s1, long g1) {
        String grpJson = getUri("/api/attendance/groups?colFilters="
                + encode("{\"workdays\":{\"values\":[\"周三\"]},\"attType\":{\"values\":[\"1\"]}}"));
        assertOk(grpJson);
        assertThat(rows(grpJson)).extracting(r -> String.valueOf(r.get("id"))).contains(String.valueOf(g1));
        String grpFacet = get("/api/attendance/groups/facets?facetCol=workdays");
        assertOk(grpFacet);
        assertThat(facetItems(grpFacet)).extracting(m -> String.valueOf(m.get("value")))
                .contains("周一", "周三", "周五");
        String shiftJson = getUri("/api/attendance/shifts?sortKey=hours&sortDir=desc&colFilters="
                + encode("{\"shiftType\":{\"values\":[\"1\"]}}"));
        assertOk(shiftJson);
        assertThat(rows(shiftJson)).extracting(r -> String.valueOf(r.get("id"))).contains(String.valueOf(s1));
        assertOk(get("/api/attendance/shifts/facets?facetCol=shiftType"));
    }

    private void assertCardPointAndWifiFilterFacets() {
        String cpResp = post("/api/attendance/card-point/save", Map.of(
                "name", uniq("THF-CP"), "addressName", "示范路1号",
                "cardRangeM", 200, "longitude", "119.500000", "latitude", "32.200000"));
        assertOk(cpResp);
        String cpId = String.valueOf(idIn(cpResp));
        assertOk(post("/api/attendance/card-wifi/save", Map.of(
                "ssid", uniq("THF-WIFI"), "mac", "AA:BB:CC:11:22:" + cpId.substring(Math.max(0, cpId.length() - 2)))));
        String cpJson = getUri("/api/attendance/card-points?colFilters="
                + encode("{\"cardRangeM\":{\"min\":\"100\",\"max\":\"300\"}}"));
        assertOk(cpJson);
        assertThat(rows(cpJson)).extracting(r -> String.valueOf(r.get("id"))).contains(cpId);
        assertOk(get("/api/attendance/card-points/facets?facetCol=name"));
        String wifiBlank = getUri("/api/attendance/card-wifis?colFilters="
                + encode("{\"cardPointId\":{\"values\":[\"__BLANK__\"]}}"));
        assertOk(wifiBlank);
        assertThat(rows(wifiBlank)).isNotEmpty();
        assertOk(get("/api/attendance/card-wifis/facets?facetCol=cardPointId"));
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> facetItems(String json) {
        return JsonPath.parse(json).read("$.data.rows.items", List.class);
    }

    private String getUri(String pathWithEncodedQuery) {
        ResponseEntity<String> resp = rest.exchange(URI.create(pathWithEncodedQuery),
                HttpMethod.GET, new HttpEntity<>(cookieHeader(cookie)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    private static String encode(String raw) {
        return URLEncoder.encode(raw, StandardCharsets.UTF_8);
    }
}
