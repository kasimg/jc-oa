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
 * 需求管理表头统一筛选、三态排序、交叉分面与可见范围安全隔离真库集成测试。
 */
@Tag("data-safety")
class DemandHeaderFilterTest extends DemandTestSupport {

    private static final String LIST = "/api/demand";
    private static final String FACETS = "/api/demand/facets";

    @Test
    @DisplayName("需求十个展示列筛选、逾期现算、日期双模式与三态排序生效")
    void filtersAndSortsAllColumns() {
        long d1 = insertDemand("XQ-20260301-001", "接口性能优化", "慢查询优化", "系统优化",
                subId, SUB_NAME, handlerId, HAND_NAME, 2, "8 days");
        long d2 = insertDemand("XQ-20260302-001", "导出模板调整", "调整列名", "数据导出",
                subId, SUB_NAME, handlerId, HAND_NAME, 1, null);
        long d3 = insertDemand("XQ-20260303-001", "权限排查", "范围检查", "系统优化",
                subId, SUB_NAME, outId, OUT_NAME, 0, null);
        jdbc.update("update demand_main set priority = 1, due_date = ?, submitted_at = ? where id = ?",
                LocalDate.of(2026, 3, 15), LocalDate.of(2026, 3, 1).atTime(10, 0), d1);
        jdbc.update("update demand_main set priority = 3, due_date = null, submitted_at = ? where id = ?",
                LocalDate.of(2026, 3, 2).atTime(10, 0), d2);
        jdbc.update("update demand_main set priority = 2, due_date = ?, submitted_at = ? where id = ?",
                LocalDate.of(2026, 4, 10), LocalDate.of(2026, 3, 3).atTime(10, 0), d3);

        String fOverdue = encode("{\"overdue\":{\"values\":[\"逾期未验收\"]}}");
        assertThat(rowCodes(getUriAs(subCookie, LIST + "?tab=mine&colFilters=" + fOverdue)))
                .containsExactly("XQ-20260301-001");

        String fDueBlank = encode("{\"dueDate\":{\"dateMode\":\"month\",\"values\":[\"__BLANK__\"]}}");
        assertThat(rowCodes(getUriAs(subCookie, LIST + "?tab=mine&colFilters=" + fDueBlank)))
                .containsExactly("XQ-20260302-001");

        String fDueRange = encode("{\"dueDate\":{\"dateMode\":\"range\",\"min\":\"2026-04-01\",\"max\":\"2026-04-30\"}}");
        assertThat(rowCodes(getUriAs(subCookie, LIST + "?tab=mine&colFilters=" + fDueRange)))
                .containsExactly("XQ-20260303-001");

        String fCombo = encode("{\"category\":{\"values\":[\"系统优化\"]},\"priority\":{\"values\":[\"1\",\"2\"]}}");
        assertThat(rowCodes(getUriAs(subCookie, LIST + "?tab=mine&colFilters=" + fCombo
                + "&sortKey=priority&sortDir=asc")))
                .containsExactly("XQ-20260301-001", "XQ-20260303-001");

        // 空排序恢复默认 (submitted_at DESC, id DESC)
        assertThat(rowCodes(getAs(subCookie, LIST + "?tab=mine&sortKey=code&sortDir=")))
                .containsExactly("XQ-20260303-001", "XQ-20260302-001", "XQ-20260301-001");
    }

    @Test
    @DisplayName("交叉分面跳过本列筛选、严格共享提交人/受理人/管理点可见范围并拦截非法列")
    void crossFacetsAndVisibilityIsolation() {
        insertDemand("XQ-20260301-011", "甲提乙办", "描述A", "系统优化",
                subId, SUB_NAME, handlerId, HAND_NAME, 0, null);
        insertDemand("XQ-20260302-012", "乙提丙办", "描述B", "故障修复",
                handlerId, HAND_NAME, outId, OUT_NAME, 1, null);

        // subCookie 在 mine 视图只能看到自己提交的「系统优化」, 绝不泄露「故障修复」
        String subCatFacet = getAs(subCookie, FACETS + "?tab=mine&facetCol=category");
        assertThat(code(subCatFacet)).isEqualTo("OK");
        assertThat(facetValues(subCatFacet)).containsExactly("系统优化");

        // handlerCookie 在 assigned 视图只看到「系统优化」
        String handCatFacet = getAs(handlerCookie, FACETS + "?tab=assigned&facetCol=category");
        assertThat(facetValues(handCatFacet)).containsExactly("系统优化");

        // outCookie 在 mine 视图无单可看, 分面为空; 越权 tab=all 必须 DEMAND-1011
        String outFacet = getAs(outCookie, FACETS + "?tab=mine&facetCol=category");
        assertThat(facetValues(outFacet)).isEmpty();
        assertThat(code(getAs(outCookie, FACETS + "?tab=all&facetCol=category")))
                .isEqualTo("DEMAND-1011");

        // 管理员在 tab=all 交叉分面: status 跳过自身保留全部分类, category 受 status=1 约束
        String colFilters = encode("{\"status\":{\"values\":[\"1\"]}}");
        String mgrStatusFacet = getUriAs(mgrCookie,
                FACETS + "?tab=all&facetCol=status&colFilters=" + colFilters);
        assertThat(facetValues(mgrStatusFacet)).containsExactlyInAnyOrder("0", "1");
        String mgrCatFacet = getUriAs(mgrCookie,
                FACETS + "?tab=all&facetCol=category&colFilters=" + colFilters);
        assertThat(facetValues(mgrCatFacet)).containsExactly("故障修复");

        // 非法列与注入载荷拦截
        assertThat(code(getAs(mgrCookie, FACETS + "?tab=all&facetCol=badCol"))).isEqualTo("TF-1002");
        assertThat(code(getAs(mgrCookie, LIST + "?tab=all&sortKey=id;drop&sortDir=asc")))
                .isEqualTo("TF-1002");
    }

    @SuppressWarnings("unchecked")
    private List<String> rowCodes(String json) {
        assertThat(code(json)).isEqualTo("OK");
        List<Map<String, Object>> rows = JsonPath.parse(json).read("$.data.rows.rows", List.class);
        return rows.stream().map(r -> String.valueOf(r.get("code"))).toList();
    }

    @SuppressWarnings("unchecked")
    private List<String> facetValues(String json) {
        assertThat(code(json)).isEqualTo("OK");
        List<Map<String, Object>> items = JsonPath.parse(json).read("$.data.rows.items", List.class);
        return items.stream().map(m -> String.valueOf(m.get("value"))).toList();
    }

    private String getAs(String ck, String path) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(ck)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    private String getUriAs(String ck, String encodedPath) {
        ResponseEntity<String> resp = rest.exchange(URI.create(encodedPath), HttpMethod.GET,
                new HttpEntity<>(cookieHeader(ck)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    private static String encode(String raw) {
        return URLEncoder.encode(raw, StandardCharsets.UTF_8);
    }
}
