package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.OaTime;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 审批中心分页与交叉分面数据安全隔离测试 (@Tag("data-safety")):
 * 低权限普通用户查询 /todo/facets、/mine/facets、/handled/facets 严格与主列表同范围隔离,
 * 绝不通过分面候选项或计数探测无关他人的审批单；非 admin 访问 /mine/facets?all=true 拒 APR-1147。
 */
@Tag("data-safety")
class ApprovalHeaderFilterScopeTest extends PersonnelFlowTestSupport {

    private static final String SECRET_REASON = "机密隔离单-绝密项目A";
    private static final String LOW_USER_A = "appr_iso_a";
    private static final String LOW_USER_B = "appr_iso_b";
    private static final String APPROVER_C = "appr_iso_c";
    private static final String PASS = "ApprIso123";

    private long approverCId;
    private String cookieA;
    private String cookieB;
    private String cookieC;

    @BeforeEach
    void setupUsers() {
        cleanForms();
        ensureUser(LOW_USER_A, "隔离发起甲", PASS);
        ensureUser(LOW_USER_B, "隔离无关乙", PASS);
        approverCId = ensureUser(APPROVER_C, "隔离审批丙", PASS);
        cookieA = loginSession(LOW_USER_A, PASS);
        cookieB = loginSession(LOW_USER_B, PASS);
        cookieC = loginSession(APPROVER_C, PASS);
        jdbc.update("delete from hros_approval_flow_def where form_type in (10, 11)");
        jdbc.update("delete from hros_approval_route where form_type in (10, 11)");
    }

    @AfterEach
    void cleanup() {
        cleanForms();
    }

    private void cleanForms() {
        String scope = "select id from hros_approval_form where reason like '" + SECRET_REASON + "%'";
        jdbc.update("delete from hros_approval_step where form_id in (" + scope + ")");
        jdbc.update("delete from hros_approval_form where reason like '" + SECRET_REASON + "%'");
    }

    @Test
    @DisplayName("无关低权限用户无法通过 /todo/facets、/mine/facets、/handled/facets 探测他人单据与计数, 且 all=true 被拒")
    void lowPrivilegeUserCannotProbeUnrelatedFormsViaFacets() {
        long formA = applyAs(cookieA, 10, SECRET_REASON + "-A1", approverCId);
        long formB = applyAs(cookieB, 11, "隔离普通单-B1", approverCId);

        assertTodoAndMineIsolationForUnrelatedUser();
        assertHandledAndApproverIsolation(formA);
        assertThat(formB).isPositive();
    }

    private void assertTodoAndMineIsolationForUnrelatedUser() {
        assertThat(facetItems(getAs(cookieB,
                "/api/approval/todo/facets?facetCol=reason&facetKw=" + encode("机密隔离"))))
                .isEmpty();
        assertThat(facetItems(getAs(cookieB,
                "/api/approval/todo/facets?facetCol=applicantName&facetKw=" + encode("隔离发起甲"))))
                .isEmpty();

        String mineListB = getAs(cookieB, "/api/approval/mine?page=1&size=50");
        assertThat(code(mineListB)).isEqualTo("OK");
        long mineTotalB = Long.parseLong(String.valueOf(
                JsonPath.parse(mineListB).read("$.data.rows.total", Object.class)));
        String mineTypeFacetB = getAs(cookieB, "/api/approval/mine/facets?facetCol=formTypeText");
        int mineFacetSum = facetItems(mineTypeFacetB).stream()
                .mapToInt(m -> ((Number) m.get("count")).intValue()).sum();
        assertThat((long) mineFacetSum).isEqualTo(mineTotalB);
        assertThat(facetItems(getAs(cookieB,
                "/api/approval/mine/facets?facetCol=reason&facetKw=" + encode("机密隔离"))))
                .isEmpty();
        assertThat(code(getAs(cookieB, "/api/approval/mine/facets?all=true&facetCol=reason")))
                .isEqualTo("APR-1147");
    }

    private void assertHandledAndApproverIsolation(long formA) {
        assertThat(code(postAs(cookieC, "/api/approval/form/approve",
                Map.of("id", String.valueOf(formA))))).isEqualTo("OK");
        assertThat(facetItems(getAs(cookieB,
                "/api/approval/handled/facets?facetCol=reason&facetKw=" + encode("机密隔离"))))
                .isEmpty();
        assertThat(facetItems(getAs(cookieC,
                "/api/approval/handled/facets?facetCol=reason&facetKw=" + encode(SECRET_REASON))))
                .hasSize(1);
        assertThat(facetItems(getAs(cookieC,
                "/api/approval/handled/facets?facetCol=reason&facetKw=" + encode("隔离普通单-B1"))))
                .isEmpty();
        assertThat(facetItems(getAs(cookieC,
                "/api/approval/todo/facets?facetCol=reason&facetKw=" + encode("隔离普通单-B1"))))
                .hasSize(1);
    }

    private long applyAs(String session, int formType, String reason, long approverId) {
        Map<String, Object> body = new HashMap<>();
        body.put("formType", formType);
        body.put("approverUserIds", List.of(String.valueOf(approverId)));
        body.put("reason", reason);
        body.put("startDate", OaTime.DATE.format(OaTime.today().plusDays(1)));
        body.put("endDate", OaTime.DATE.format(OaTime.today().plusDays(2)));
        String resp = postAs(session, "/api/approval/form/apply", body);
        assertThat(code(resp)).isEqualTo("OK");
        return Long.parseLong(dataValue(resp, "form.id"));
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> facetItems(String json) {
        assertThat(code(json)).isEqualTo("OK");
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
