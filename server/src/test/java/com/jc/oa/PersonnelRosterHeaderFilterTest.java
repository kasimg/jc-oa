package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 花名册表头统一筛选、三态排序、交叉分面与导出同口径真库集成测试。
 */
class PersonnelRosterHeaderFilterTest extends PersonnelFlowTestSupport {

    private static final String ROSTER = "/api/personnel/roster";
    private static final String FACETS = "/api/personnel/roster/facets";
    private static final String EXPORT = "/api/personnel/employee/roster/export";

    @Test
    @DisplayName("九个展示列筛选、空值与日期双模式全部生效")
    void filtersAllDisplayedColumns() {
        seedRosterFixtures();
        // 无新参保持兼容 (默认 id 倒序)
        assertThat(rowEmpNos(get(ROSTER + "?keyword=FLOW-THF-&size=50")))
                .containsExactly("FLOW-THF-4", "FLOW-THF-3", "FLOW-THF-2", "FLOW-THF-1");

        String fBlank = encode("{\"mobile\":{\"values\":[\"__BLANK__\"],\"contains\":\"\"}}");
        assertThat(rowEmpNos(getUri(ROSTER + "?keyword=FLOW-THF-&colFilters=" + fBlank)))
                .containsExactly("FLOW-THF-4");

        String fCred = encode("{\"credentials\":{\"contains\":\"护照\"}}");
        assertThat(rowEmpNos(getUri(ROSTER + "?keyword=FLOW-THF-&colFilters=" + fCred)))
                .containsExactly("FLOW-THF-2");

        String fMulti = encode("{\"department\":{\"values\":[\"" + deptTech + "\"]},"
                + "\"positionName\":{\"values\":[\"" + posDev + "\"]},"
                + "\"workTypeText\":{\"values\":[\"0\"]},"
                + "\"status\":{\"values\":[\"1\",\"2\"]}}");
        assertThat(rowEmpNos(getUri(ROSTER + "?keyword=FLOW-THF-&colFilters=" + fMulti)))
                .containsExactly("FLOW-THF-3", "FLOW-THF-1");

        String fRange = encode("{\"hireDate\":{\"dateMode\":\"range\",\"min\":\"2026-02-01\",\"max\":\"2026-02-28\"}}");
        assertThat(rowEmpNos(getUri(ROSTER + "?keyword=FLOW-THF-&colFilters=" + fRange)))
                .containsExactly("FLOW-THF-2");
        String fMonth = encode("{\"hireDate\":{\"dateMode\":\"month\",\"values\":[\"2026-01\",\"__BLANK__\"]}}");
        assertThat(rowEmpNos(getUri(ROSTER + "?keyword=FLOW-THF-&colFilters=" + fMonth)))
                .containsExactly("FLOW-THF-4", "FLOW-THF-1");
    }

    @Test
    @DisplayName("三态排序 (asc / desc / 空恢复默认) 且空值压后")
    void sortsThreeStatesWithNullsLast() {
        seedRosterFixtures();
        assertThat(rowEmpNos(get(ROSTER + "?keyword=FLOW-THF-&sortKey=mobile&sortDir=asc")))
                .containsExactly("FLOW-THF-1", "FLOW-THF-2", "FLOW-THF-3", "FLOW-THF-4");
        assertThat(rowEmpNos(get(ROSTER + "?keyword=FLOW-THF-&sortKey=mobile&sortDir=desc")))
                .containsExactly("FLOW-THF-3", "FLOW-THF-2", "FLOW-THF-1", "FLOW-THF-4");
        assertThat(rowEmpNos(get(ROSTER + "?keyword=FLOW-THF-&sortKey=empNo&sortDir=")))
                .containsExactly("FLOW-THF-4", "FLOW-THF-3", "FLOW-THF-2", "FLOW-THF-1");
    }

    @Test
    @DisplayName("交叉分面跳过本列筛选、保留他列与顶栏条件、支持关键词与 200 上限截断")
    void crossFacetsSkipOwnFilterSupportKwAndLimit() {
        seedRosterFixtures();
        String colFilters = encode("{\"status\":{\"values\":[\"2\"]}}");

        // status 分面跳过 status 自身条件, 仍可见试用 (1) 与正式 (2)
        String selfFacet = getUri(FACETS + "?keyword=FLOW-THF-&facetCol=status&colFilters=" + colFilters);
        assertThat(code(selfFacet)).isEqualTo("OK");
        List<Map<String, Object>> selfItems = facetItems(selfFacet);
        assertThat(selfItems).extracting(m -> String.valueOf(m.get("value")))
                .containsExactlyInAnyOrder("1", "2");
        assertThat(selfItems).filteredOn(m -> "2".equals(m.get("value")))
                .extracting(m -> ((Number) m.get("count")).intValue()).containsExactly(3);

        // department 分面严格受 status=2 约束 (FLOW-THF-3 为试用, 不进技术部计数或只剩正式)
        String deptFacet = getUri(FACETS + "?keyword=FLOW-THF-&facetCol=department&colFilters=" + colFilters);
        List<Map<String, Object>> deptItems = facetItems(deptFacet);
        assertThat(deptItems).filteredOn(m -> String.valueOf(deptTech).equals(m.get("value")))
                .extracting(m -> ((Number) m.get("count")).intValue()).containsExactly(1);

        // 关键词搜索空白项与截断标记
        String blankFacet = get(FACETS + "?keyword=FLOW-THF-&facetCol=hireDate&facetKw=空白");
        assertThat(facetItems(blankFacet)).extracting(m -> String.valueOf(m.get("label")))
                .containsExactly("（空白）");

        String limited = get(FACETS + "?keyword=FLOW-THF-&facetCol=empNo&limit=2");
        assertThat(facetItems(limited)).hasSize(2);
        assertThat(JsonPath.parse(limited).read("$.data.rows.totalDistinct", Integer.class)).isEqualTo(4);
        assertThat(JsonPath.parse(limited).read("$.data.rows.truncated", Boolean.class)).isTrue();
    }

    @Test
    @DisplayName("非法列、注入载荷、非法排序或参数缺省一律 fail-closed 拦截")
    void rejectsInvalidColumnsAndInjectionAttempts() {
        assertThat(code(getUri(ROSTER + "?colFilters=" + encode("{\"badCol\":{\"values\":[\"1\"]}}"))))
                .isEqualTo("TF-1002");
        assertThat(code(get(ROSTER + "?sortKey=id;drop&sortDir=asc"))).isEqualTo("TF-1002");
        assertThat(code(get(ROSTER + "?sortKey=empNo&sortDir=invalid"))).isEqualTo("TF-1004");
        assertThat(code(get(FACETS + "?facetCol=nonExist"))).isEqualTo("TF-1002");
        assertThat(code(get(FACETS))).isEqualTo("TF-1006");
        assertThat(code(getUri(ROSTER + "?colFilters=" + encode("{not-json")))).isEqualTo("TF-1001");
    }

    @Test
    @DisplayName("花名册导出对齐当前筛选与排序顺序")
    void exportHonorsActiveFiltersAndSort() throws Exception {
        seedRosterFixtures();
        String exportResp = post(EXPORT, Map.of(
                "keyword", "FLOW-THF-",
                "colFilters", "{\"status\":{\"values\":[\"2\"]}}",
                "sortKey", "empNo",
                "sortDir", "asc"));
        assertThat(code(exportResp)).isEqualTo("OK");
        String url = dataValue(exportResp, "url");
        ResponseEntity<byte[]> file = rest.exchange(URI.create(url), HttpMethod.POST,
                new HttpEntity<>(cookieHeader(cookie)), byte[].class);
        assertThat(file.getStatusCode().value()).isEqualTo(200);

        List<String> exportedNos = new ArrayList<>();
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(file.getBody()))) {
            Sheet sheet = wb.getSheetAt(0);
            for (int i = 1; i <= sheet.getLastRowNum(); i++) {
                Row row = sheet.getRow(i);
                if (row != null && row.getCell(3) != null) {
                    exportedNos.add(row.getCell(3).getStringCellValue());
                }
            }
        }
        assertThat(exportedNos).containsExactly("FLOW-THF-1", "FLOW-THF-2", "FLOW-THF-4");
    }

    private void seedRosterFixtures() {
        long e1 = onboard("FLOW-THF-1", "表筛甲", 0, LocalDate.of(2026, 1, 10));
        long e2 = onboard("FLOW-THF-2", "表筛乙", 0, LocalDate.of(2026, 2, 15));
        long e3 = onboard("FLOW-THF-3", "表筛丙", 3, LocalDate.of(2026, 3, 20));
        long e4 = onboard("FLOW-THF-4", "表筛丁", 0, LocalDate.of(2026, 4, 1));
        jdbc.update("update hros_employee set mobile = '13800000001', credentials_type = 1, "
                + "credentials_no = '110101' where id = ?", e1);
        jdbc.update("update hros_employee set mobile = '13800000002', department_id = ?, "
                + "position_id = ?, work_type = 1, credentials_type = 2, credentials_no = 'P998' where id = ?",
                deptMkt, posMkt, e2);
        jdbc.update("update hros_employee set mobile = '13800000003', work_type = 0 where id = ?", e3);
        jdbc.update("update hros_employee set mobile = null, department_id = null, position_id = null, "
                + "hire_date = null, credentials_type = null, credentials_no = null where id = ?", e4);
    }

    private static List<String> rowEmpNos(String json) {
        assertThat(code(json)).isEqualTo("OK");
        return rows(json).stream().map(r -> String.valueOf(r.get("empNo"))).toList();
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
