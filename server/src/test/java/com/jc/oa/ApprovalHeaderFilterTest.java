package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.OaTime;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 审批中心三分页端点 (/todo, /mine, /handled) 表头统一筛选、三态排序与交叉分面真库集成测试。
 */
class ApprovalHeaderFilterTest extends PersonnelFlowTestSupport {

    private static final String TODO = "/api/approval/todo";
    private static final String TODO_FACETS = "/api/approval/todo/facets";
    private static final String MINE = "/api/approval/mine";
    private static final String MINE_FACETS = "/api/approval/mine/facets";
    private static final String HANDLED = "/api/approval/handled";
    private static final String HANDLED_FACETS = "/api/approval/handled/facets";
    private static final String APPLY = "/api/approval/form/apply";
    private static final String REASON_PREFIX = "表头筛选测试-";

    private static final String APPR_USER = "thf_appr_u";
    private static final String APPR_PASS = "ThfAppr123";
    private static final String BLANK_USER = "thf_blank_u";
    private static final String BLANK_PASS = "ThfBlank123";

    private long approverId;
    private String approverCookie;
    private String blankCookie;

    @BeforeEach
    void setupFixtures() {
        cleanFixtures();
        approverId = ensureUser(APPR_USER, "张审批", APPR_PASS);
        approverCookie = loginSession(APPR_USER, APPR_PASS);
        jdbc.update("delete from hros_approval_flow_def where form_type in (10, 11)");
        jdbc.update("delete from hros_approval_route where form_type in (10, 11)");

        Long blankId = ensureUser(BLANK_USER, "", BLANK_PASS);
        grantAdminRole(BLANK_USER);
        long empId = onboard("FLOW-APPRTHF", "李档案兜底", 0, OaTime.today().minusDays(30));
        jdbc.update("update hros_employee set sys_user_id = ? where id = ?", blankId, empId);
        blankCookie = loginSession(BLANK_USER, BLANK_PASS);
    }

    @AfterEach
    void cleanup() {
        cleanFixtures();
    }

    private void cleanFixtures() {
        String scope = "select id from hros_approval_form where reason like '" + REASON_PREFIX + "%'";
        jdbc.update("delete from hros_approval_step where form_id in (" + scope + ")");
        jdbc.update("delete from hros_approval_form where reason like '" + REASON_PREFIX + "%'");
    }

    @Test
    @DisplayName("/todo 支持三级兜底发起人、日期双模式与事由包含筛选")
    void todoSupportsColumnFiltersAndFacets() {
        long f1 = applyAs(cookie, 10, REASON_PREFIX + "甲外出", LocalDate.of(2026, 2, 10), null);
        long f2 = applyAs(blankCookie, 11, REASON_PREFIX + "乙出差", LocalDate.of(2026, 3, 15),
                LocalDate.of(2026, 3, 17));
        long f3 = applyAs(cookie, 10, REASON_PREFIX + "丙巡检", LocalDate.of(2026, 3, 20), null);

        String blankUid = String.valueOf(idOf("select id from sys_user where username = '" + BLANK_USER + "'"));
        String fByApplicant = encode("{\"applicantName\":{\"values\":[\"" + blankUid + "\"]}}");
        assertThat(rowIds(getAs(approverCookie, TODO + "?kw=" + encode(REASON_PREFIX)
                + "&colFilters=" + fByApplicant))).containsExactly(String.valueOf(f2));
        String appFacet = getAs(approverCookie, TODO_FACETS + "?kw=" + encode(REASON_PREFIX)
                + "&facetCol=applicantName&facetKw=" + encode("李档案"));
        assertThat(code(appFacet)).isEqualTo("OK");
        assertThat(facetItems(appFacet)).extracting(m -> String.valueOf(m.get("label")))
                .containsExactly("李档案兜底");

        String fDateMonth = encode("{\"dateRange\":{\"dateMode\":\"month\",\"values\":[\"2026-02\"]}}");
        assertThat(rowIds(getAs(approverCookie, TODO + "?kw=" + encode(REASON_PREFIX)
                + "&colFilters=" + fDateMonth))).containsExactly(String.valueOf(f1));
        String fDateRange = encode("{\"dateRange\":{\"dateMode\":\"range\",\"min\":\"2026-03-16\",\"max\":\"2026-03-25\"}}");
        assertThat(rowIds(getAs(approverCookie, TODO + "?kw=" + encode(REASON_PREFIX)
                + "&colFilters=" + fDateRange))).containsExactly(String.valueOf(f3));

        String fReasonContains = encode("{\"reason\":{\"contains\":\"出差\"}}");
        assertThat(rowIds(getAs(approverCookie, TODO + "?kw=" + encode(REASON_PREFIX)
                + "&colFilters=" + fReasonContains))).containsExactly(String.valueOf(f2));
    }

    @Test
    @DisplayName("/todo 支持交叉分面、200 截断与单列三态排序")
    void todoSupportsCrossFacetsLimitAndThreeStateSort() {
        long f1 = applyAs(cookie, 10, REASON_PREFIX + "甲外出", LocalDate.of(2026, 2, 10), null);
        long f2 = applyAs(blankCookie, 11, REASON_PREFIX + "乙出差", LocalDate.of(2026, 3, 15),
                LocalDate.of(2026, 3, 17));
        long f3 = applyAs(cookie, 10, REASON_PREFIX + "丙巡检", LocalDate.of(2026, 3, 20), null);

        String limited = getAs(approverCookie, TODO_FACETS + "?kw=" + encode(REASON_PREFIX)
                + "&facetCol=reason&limit=2");
        assertThat(facetItems(limited)).hasSize(2);
        assertThat(JsonPath.parse(limited).read("$.data.rows.totalDistinct", Integer.class)).isEqualTo(3);
        assertThat(JsonPath.parse(limited).read("$.data.rows.truncated", Boolean.class)).isTrue();

        String fType = encode("{\"formTypeText\":{\"values\":[\"11\"]}}");
        String selfTypeFacet = getAs(approverCookie, TODO_FACETS + "?kw=" + encode(REASON_PREFIX)
                + "&facetCol=formTypeText&colFilters=" + fType);
        assertThat(facetItems(selfTypeFacet)).extracting(m -> String.valueOf(m.get("value")))
                .containsExactlyInAnyOrder("10", "11");
        String dateFacet = getAs(approverCookie, TODO_FACETS + "?kw=" + encode(REASON_PREFIX)
                + "&facetCol=dateRange&colFilters=" + fType);
        assertThat(facetItems(dateFacet)).extracting(m -> String.valueOf(m.get("value")))
                .containsExactly("2026-03");

        assertThat(rowIds(getAs(approverCookie, TODO + "?kw=" + encode(REASON_PREFIX)
                + "&sortKey=reason&sortDir=asc")))
                .containsExactly(String.valueOf(f3), String.valueOf(f2), String.valueOf(f1));
        assertThat(rowIds(getAs(approverCookie, TODO + "?kw=" + encode(REASON_PREFIX)
                + "&sortKey=reason&sortDir=desc")))
                .containsExactly(String.valueOf(f1), String.valueOf(f2), String.valueOf(f3));
        assertThat(rowIds(getAs(approverCookie, TODO + "?kw=" + encode(REASON_PREFIX)
                + "&sortKey=reason&sortDir=")))
                .containsExactly(String.valueOf(f3), String.valueOf(f2), String.valueOf(f1));
    }

    @Test
    @DisplayName("/mine (含单号 id 列与 all=true) 与 /handled 支持表头筛选、排序和分面")
    void mineAndHandledSupportFiltersAndFacets() {
        long approved = applyAs(blankCookie, 11, REASON_PREFIX + "已批出差", LocalDate.of(2026, 4, 1),
                LocalDate.of(2026, 4, 2));
        long rejected = applyAs(blankCookie, 10, REASON_PREFIX + "被拒外出", LocalDate.of(2026, 4, 5), null);
        long otherUserForm = applyAs(cookie, 10, REASON_PREFIX + "他人外出", LocalDate.of(2026, 4, 6), null);
        actForm(approved, rejected);

        verifyMineFiltersAndFacets(approved, otherUserForm);
        verifyHandledFiltersAndFacets(rejected);
    }

    private void actForm(long approved, long rejected) {
        assertThat(code(postAs(approverCookie, "/api/approval/form/approve",
                Map.of("id", String.valueOf(approved))))).isEqualTo("OK");
        assertThat(code(postAs(approverCookie, "/api/approval/form/reject",
                Map.of("id", String.valueOf(rejected), "comment", "需补充材料")))).isEqualTo("OK");
    }

    private void verifyMineFiltersAndFacets(long approved, long otherUserForm) {
        String fId = encode("{\"id\":{\"contains\":\"" + approved + "\"}}");
        assertThat(rowIds(getAs(blankCookie, MINE + "?colFilters=" + fId)))
                .containsExactly(String.valueOf(approved));
        String fStatus = encode("{\"status\":{\"values\":[\"2\"]}}");
        assertThat(rowIds(getAs(blankCookie, MINE + "?kw=" + encode(REASON_PREFIX)
                + "&colFilters=" + fStatus))).containsExactly(String.valueOf(approved));
        assertThat(rowIds(getAs(blankCookie, MINE + "?kw=" + encode(REASON_PREFIX) + "&all=true")))
                .contains(String.valueOf(otherUserForm));
        assertThat(rowIds(getAs(blankCookie, MINE + "?kw=" + encode(REASON_PREFIX))))
                .doesNotContain(String.valueOf(otherUserForm));
        String allTypeFacet = getAs(blankCookie, MINE_FACETS + "?kw=" + encode(REASON_PREFIX)
                + "&all=true&facetCol=formTypeText");
        assertThat(facetItems(allTypeFacet)).filteredOn(m -> "10".equals(m.get("value")))
                .extracting(m -> ((Number) m.get("count")).intValue()).containsExactly(2);
    }

    private void verifyHandledFiltersAndFacets(long rejected) {
        String fAction = encode("{\"actionText\":{\"values\":[\"3\"]}}");
        assertThat(handledFormIds(getAs(approverCookie, HANDLED + "?kw=" + encode(REASON_PREFIX)
                + "&colFilters=" + fAction))).containsExactly(String.valueOf(rejected));
        String fComment = encode("{\"comment\":{\"contains\":\"补充材料\"}}");
        assertThat(handledFormIds(getAs(approverCookie, HANDLED + "?kw=" + encode(REASON_PREFIX)
                + "&colFilters=" + fComment))).containsExactly(String.valueOf(rejected));
        String handledActionFacet = getAs(approverCookie, HANDLED_FACETS + "?kw=" + encode(REASON_PREFIX)
                + "&facetCol=actionText");
        assertThat(facetItems(handledActionFacet)).extracting(m -> String.valueOf(m.get("value")))
                .containsExactlyInAnyOrder("2", "3");
    }

    @Test
    @DisplayName("审批三端非法列、非法排序与注入载荷一律 fail-closed 拦截")
    void rejectsInvalidColumnsAndPayloadsFailClosed() {
        for (String endpoint : List.of(TODO, MINE, HANDLED)) {
            assertThat(code(getAs(approverCookie, endpoint + "?colFilters="
                    + encode("{\"unknownCol\":{\"values\":[\"1\"]}}")))).isEqualTo("TF-1002");
            assertThat(code(getAs(approverCookie, endpoint + "?sortKey=id;drop&sortDir=asc")))
                    .isEqualTo("TF-1002");
            assertThat(code(getAs(approverCookie, endpoint + "?sortKey=reason&sortDir=sideways")))
                    .isEqualTo("TF-1004");
            assertThat(code(getAs(approverCookie, endpoint + "?colFilters=" + encode("{bad-json"))))
                    .isEqualTo("TF-1001");
        }
        for (String facetEndpoint : List.of(TODO_FACETS, MINE_FACETS, HANDLED_FACETS)) {
            assertThat(code(getAs(approverCookie, facetEndpoint + "?facetCol=badCol"))).isEqualTo("TF-1002");
            assertThat(code(getAs(approverCookie, facetEndpoint))).isEqualTo("TF-1006");
        }
    }

    private long applyAs(String session, int formType, String reason, LocalDate start, LocalDate end) {
        Map<String, Object> body = new HashMap<>();
        body.put("formType", formType);
        body.put("approverUserIds", List.of(String.valueOf(approverId)));
        body.put("reason", reason);
        body.put("startDate", OaTime.DATE.format(start));
        if (end != null) {
            body.put("endDate", OaTime.DATE.format(end));
        }
        String resp = postAs(session, APPLY, body);
        assertThat(code(resp)).isEqualTo("OK");
        return Long.parseLong(dataValue(resp, "form.id"));
    }

    private List<String> rowIds(String json) {
        assertThat(code(json)).isEqualTo("OK");
        return rows(json).stream().map(r -> String.valueOf(r.get("id"))).toList();
    }

    private List<String> handledFormIds(String json) {
        assertThat(code(json)).isEqualTo("OK");
        return rows(json).stream()
                .map(r -> ((Map<?, ?>) r.get("form")).get("id"))
                .map(String::valueOf)
                .toList();
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> facetItems(String json) {
        return JsonPath.parse(json).read("$.data.rows.items", List.class);
    }

    private String getAs(String sessionCookie, String pathWithQuery) {
        ResponseEntity<String> resp = rest.exchange(URI.create(pathWithQuery), HttpMethod.GET,
                new HttpEntity<>(cookieHeader(sessionCookie)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    private String postAs(String sessionCookie, String path, Object body) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(sessionCookie)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    private static String encode(String raw) {
        return URLEncoder.encode(raw, StandardCharsets.UTF_8);
    }
}
