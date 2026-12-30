package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 工作汇报部门/全员列表表头筛选、三态排序、交叉分面与部门范围安全隔离真库集成测试。
 */
@Tag("data-safety")
class WorkReportHeaderFilterTest extends WorkReportAdminTestSupport {

    private static final String FACETS = "/api/work-report/facets";

    @Test
    @DisplayName("全员视图七个展示列筛选、多值汇报人拆分、附件数与双模式日期生效")
    void filtersAndSortsAllWorkReportColumns() {
        seedReport(aId, "甲本部门", LocalDate.of(2026, 3, 10), "完成需求开发",
                "[{\"id\":1,\"name\":\"主管张\"},{\"id\":2,\"name\":\"总监李\"}]",
                "[{\"name\":\"a.pdf\",\"path\":\"/a.pdf\"}]");
        seedReport(subId, "子部门乙", LocalDate.of(2026, 3, 11), "核对测试数据",
                "[{\"id\":2,\"name\":\"总监李\"}]", "[]");
        seedReport(bId, "兄弟部门丙", LocalDate.of(2026, 4, 2), "市场推广复盘",
                "[]", "[]");

        // 多值汇报对象拆分筛选 + 交叉分面计数
        String fRecv = encode("{\"receivers\":{\"values\":[\"总监李\"]}}");
        assertThat(reporters(getUri(mgrCookie, READ + "?tab=all&colFilters=" + fRecv)))
                .containsExactly("子部门乙", "甲本部门");

        String recvFacet = get(mgrCookie, FACETS + "?tab=all&facetCol=receivers");
        assertThat(facetValues(recvFacet)).containsExactlyInAnyOrder("总监李", "主管张", "__BLANK__");

        // 附件数数值区间与空白
        String fAttach = encode("{\"attachments\":{\"min\":1}}");
        assertThat(reporters(getUri(mgrCookie, READ + "?tab=all&colFilters=" + fAttach)))
                .containsExactly("甲本部门");
        String fNoAttach = encode("{\"attachments\":{\"values\":[\"__BLANK__\"]}}");
        assertThat(reporters(getUri(mgrCookie, READ + "?tab=all&colFilters=" + fNoAttach)))
                .containsExactly("兄弟部门丙", "子部门乙");

        // 周期双模式 (按月 / 区间) 与排序
        String fMonth = encode("{\"periodDate\":{\"dateMode\":\"month\",\"values\":[\"2026-03\"]}}");
        assertThat(reporters(getUri(mgrCookie, READ + "?tab=all&colFilters=" + fMonth
                + "&sortKey=reporterName&sortDir=asc")))
                .containsExactly("子部门乙", "甲本部门");
    }

    @Test
    @DisplayName("部门汇报列表与分面严格受 ReportDeptScopeSupport 子树隔离, 不泄露兄弟部门")
    void deptScopeIsolatesListAndFacets() {
        seedReport(aId, "甲本部门", LocalDate.of(2026, 3, 10), "A部日报", "[]", "[]");
        seedReport(subId, "子部门乙", LocalDate.of(2026, 3, 11), "A子部日报", "[]", "[]");
        seedReport(bId, "兄弟部门丙", LocalDate.of(2026, 3, 12), "B部绝密汇报", "[]", "[]");

        String deptRoleKey = "wra_dept_only";
        ensureRoleWithDepts(deptRoleKey, List.of("act:report.dept"), List.of(deptA));
        String deptCookie = bindRoleAndLogin("wra_a", deptRoleKey);

        String listJson = get(deptCookie, READ + "?tab=dept&page=1&size=20");
        assertThat(reporters(listJson)).containsExactly("子部门乙", "甲本部门");

        String deptFacet = get(deptCookie, FACETS + "?tab=dept&facetCol=departmentName");
        assertThat(facetValues(deptFacet))
                .containsExactlyInAnyOrder("汇报测试A部", "汇报测试A子部")
                .doesNotContain("汇报测试B部");

        String reporterFacet = get(deptCookie, FACETS + "?tab=dept&facetCol=reporterName&facetKw=兄弟");
        assertThat(facetValues(reporterFacet)).isEmpty();

        // 无权账号与非分页 tab 一律拦截
        assertThat(code(get(bCookie, FACETS + "?tab=dept&facetCol=departmentName")))
                .isEqualTo("REPORT-1021");
        assertThat(code(get(mgrCookie, FACETS + "?tab=mine&facetCol=departmentName")))
                .isEqualTo("REPORT-1007");
        assertThat(code(get(mgrCookie, FACETS + "?tab=all&facetCol=unknownCol")))
                .isEqualTo("TF-1002");
    }

    private void seedReport(long userId, String name, LocalDate periodDate, String today,
            String receiversJson, String attachJson) {
        jdbc.update("""
                insert into work_report (reporter_user_id, reporter_name, period_date,
                    content, attachments, receivers, created_at, updated_at, deleted)
                values (?, ?, ?, jsonb_build_object('today', ?::text, 'plan', '明日计划', 'others', ''),
                    ?::jsonb, ?::jsonb, now(), now(), false)
                """, userId, name, periodDate, today, attachJson, receiversJson);
    }

    private void ensureRoleWithDepts(String roleKey, List<String> acts, List<Long> deptIds) {
        ensureRole(roleKey, "部门汇报限定角色", acts);
        Long roleId = jdbc.queryForObject(
                "select id from sys_role where role_key = ?", Long.class, roleKey);
        String pts = acts.stream().map(a -> "\"" + a + "\"").reduce((x, y) -> x + "," + y).orElse("");
        String depts = deptIds.stream().map(String::valueOf).reduce((x, y) -> x + "," + y).orElse("");
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id = ?", roleId);
        jdbc.update("""
                insert into sys_field_data (biz_object, biz_id, data)
                values ('sysadmin.role', ?, ('{"base":"employee","points":[%s],"reportDeptIds":[%s]}')::jsonb)
                """.formatted(pts, depts), roleId);
    }

    @SuppressWarnings("unchecked")
    private List<String> reporters(String json) {
        assertThat(code(json)).isEqualTo("OK");
        List<Map<String, Object>> rows = JsonPath.parse(json).read("$.data.rows.rows", List.class);
        return rows.stream().map(r -> String.valueOf(r.get("reporterName"))).toList();
    }

    @SuppressWarnings("unchecked")
    private List<String> facetValues(String json) {
        assertThat(code(json)).isEqualTo("OK");
        List<Map<String, Object>> items = JsonPath.parse(json).read("$.data.rows.items", List.class);
        return items.stream().map(m -> String.valueOf(m.get("value"))).toList();
    }

    private String get(String ck, String path) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(ck)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    private String getUri(String ck, String encodedPath) {
        ResponseEntity<String> resp = rest.exchange(URI.create(encodedPath), HttpMethod.GET,
                new HttpEntity<>(cookieHeader(ck)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    private static String encode(String raw) {
        return URLEncoder.encode(raw, StandardCharsets.UTF_8);
    }
}
