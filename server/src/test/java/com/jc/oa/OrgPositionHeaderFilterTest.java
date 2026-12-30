package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 岗位分页列表表头统一筛选、三态排序与交叉分面真库集成测试。
 */
class OrgPositionHeaderFilterTest extends PersonnelFlowTestSupport {

    private static final String POSITIONS = "/api/org/positions";
    private static final String FACETS = "/api/org/positions/facets";

    private long catId;

    @BeforeEach
    void cleanOrgFixtures() {
        jdbc.update("delete from hros_employee where emp_no like 'ORG-THF-%'");
        jdbc.update("delete from hros_position where job_title_number like 'POS-THF-%'");
        jdbc.update("delete from hros_job_category where code like 'CAT-THF-%'");
        catId = jdbc.queryForObject("""
                insert into hros_job_category (name, code, sort, created_at, updated_at, deleted)
                values ('表筛类别', 'CAT-THF-1', 1, now(), now(), false) returning id
                """, Long.class);
    }

    @Test
    @DisplayName("岗位十列筛选、多值标记拆分、在职人数区间、分面联动与非法列拦截全部生效")
    void filtersSortsAndFacetsPositions() {
        long p1 = insertPosition("POS-THF-1", "后端架构师", "主架构", catId, deptTech,
                true, true, false, 1);
        long p2 = insertPosition("POS-THF-2", "市场专员岗", "推广", null, deptMkt,
                false, false, false, 2);
        long emp = onboard("ORG-THF-1", "在岗甲", 0, LocalDate.of(2026, 2, 1));
        jdbc.update("update hros_employee set position_id = ?, department_id = ?, work_status = 2 where id = ?",
                p1, deptTech, emp);

        // 标记多值拆分 + 部门筛选 + 在职人数区间
        String fMarks = encode("{\"marks\":{\"values\":[\"关键岗\"]},\"currentEmpCount\":{\"min\":1}}");
        assertThat(posNames(getUri(POSITIONS + "?keyword=架构&colFilters=" + fMarks)))
                .containsExactly("后端架构师");

        // 状态 + 空白类别筛选
        String fStatus = encode("{\"status\":{\"values\":[\"2\"]},\"jobTitleGroupFullname\":{\"values\":[\"__BLANK__\"]}}");
        assertThat(posNames(getUri(POSITIONS + "?keyword=POS-THF-&colFilters=" + fStatus)))
                .containsExactly("市场专员岗");

        // 排序 (按在职人数降序 / 恢复默认)
        assertThat(posNames(get(POSITIONS + "?keyword=POS-THF-&sortKey=currentEmpCount&sortDir=desc")))
                .containsExactly("后端架构师", "市场专员岗");
        assertThat(posNames(get(POSITIONS + "?keyword=POS-THF-&sortKey=posName&sortDir=")))
                .containsExactly("市场专员岗", "后端架构师");

        // 交叉分面: marks 拆分且跳过自身, departmentId 限直属部门面板口径
        String marksFacet = get(FACETS + "?keyword=POS-THF-&facetCol=marks");
        assertThat(facetValues(marksFacet))
                .containsExactlyInAnyOrder("管理岗", "关键岗", "__BLANK__");

        String deptScopedFacet = get(FACETS + "?keyword=POS-THF-&departmentId=" + deptTech
                + "&facetCol=status");
        assertThat(facetValues(deptScopedFacet)).containsExactly("1");

        // 非法列/排序值拦截
        assertThat(code(get(FACETS + "?facetCol=badCol"))).isEqualTo("TF-1002");
        assertThat(code(get(POSITIONS + "?sortKey=posName&sortDir=bad"))).isEqualTo("TF-1004");
        assertThat(p2).isPositive();
    }

    private long insertPosition(String number, String name, String alias, Long categoryId,
            Long departmentId, boolean mgmt, boolean keyRole, boolean dev, int status) {
        return jdbc.queryForObject("""
                insert into hros_position (name, job_title_number, alias, job_title_group_id,
                    department_id, is_management, is_key_role, is_developer, status,
                    created_at, updated_at, deleted)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, now(), now(), false) returning id
                """, Long.class, name, number, alias, categoryId, departmentId,
                mgmt, keyRole, dev, status);
    }

    private List<String> posNames(String json) {
        assertThat(code(json)).isEqualTo("OK");
        return rows(json).stream().map(r -> String.valueOf(r.get("name"))).toList();
    }

    @SuppressWarnings("unchecked")
    private List<String> facetValues(String json) {
        assertThat(code(json)).isEqualTo("OK");
        List<Map<String, Object>> items = JsonPath.parse(json).read("$.data.rows.items", List.class);
        return items.stream().map(m -> String.valueOf(m.get("value"))).toList();
    }

    private String getUri(String encodedPath) {
        ResponseEntity<String> resp = rest.exchange(URI.create(encodedPath), HttpMethod.GET,
                new HttpEntity<>(cookieHeader(cookie)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    private static String encode(String raw) {
        return URLEncoder.encode(raw, StandardCharsets.UTF_8);
    }
}
