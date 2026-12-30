package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.datascope.OrgScopeConstants;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Ticket 10 (人事流转/合同/电子合同/招聘/社保/行政资产) 表头筛选与权限域隔离集成测试公共基座。
 */
public abstract class HrHeaderFilterTestSupport extends ContractFlowTestSupport {

    protected static final String STATUS_OK = "OK";
    protected static final String PATH_TOTAL = "$.data.rows.total";
    protected static final String PATH_ITEMS = "$.data.rows.items";
    protected static final String PATH_ROW_ID = "id";
    protected static final String DS_DEPT_USER = "dscope-thf10-dept";
    protected static final String DS_EMPTY_USER = "dscope-thf10-empty";
    protected static final String DS_PASS = "Dscope123";
    protected static final String TAG_PREFIX = "THF10-";

    @BeforeEach
    void purgeDomainFixtures() {
        jdbc.update("delete from sys_user_scope_node where user_id in "
                + "(select id from sys_user where username like 'dscope-%')");
        jdbc.update("delete from sys_user where username like 'dscope-%'");
        jdbc.update("delete from hros_soc_record where employee_id in "
                + "(select id from hros_employee where emp_no like 'FLOW-%')");
        jdbc.update("delete from hros_con_contract where contract_no like 'THF10-%'");
        jdbc.update("delete from hros_adm_asset where asset_no like 'THF10-%'");
        String candSub = "select id from hros_rec_candidate where intent_position like 'THF10-%'";
        jdbc.update("update hros_rec_talentpool set deleted = true where candidate_id in ("
                + candSub + ") and deleted = false");
        jdbc.update("update hros_rec_offer set deleted = true where candidate_id in ("
                + candSub + ") and deleted = false");
        jdbc.update("update hros_rec_interview set deleted = true where candidate_id in ("
                + candSub + ") and deleted = false");
        jdbc.update("update hros_rec_candidate set deleted = true "
                + "where intent_position like 'THF10-%' and deleted = false");
        jdbc.update("update hros_rec_job set deleted = true where title like 'THF10-%' and deleted = false");
        jdbc.update("update hros_rec_channel set deleted = true where name like 'THF10-%' and deleted = false");
        jdbc.update("update hros_position set deleted = true "
                + "where job_title_number like 'THF10-%' and deleted = false");
    }

    protected static String enc(String raw) {
        return URLEncoder.encode(raw, StandardCharsets.UTF_8);
    }

    protected String getUri(String pathWithEncodedQuery) {
        ResponseEntity<String> resp = rest.exchange(URI.create(pathWithEncodedQuery),
                HttpMethod.GET, new HttpEntity<>(cookieHeader(cookie)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    protected String postUri(String pathWithEncodedQuery, Object body) {
        ResponseEntity<String> resp = rest.exchange(URI.create(pathWithEncodedQuery),
                HttpMethod.POST, new HttpEntity<>(body, cookieHeader(cookie)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    protected static long total(String json) {
        assertThat(code(json)).isEqualTo(STATUS_OK);
        Object raw = JsonPath.parse(json).read(PATH_TOTAL, Object.class);
        return raw == null ? 0L : Long.parseLong(String.valueOf(raw));
    }

    @SuppressWarnings("unchecked")
    protected static List<Map<String, Object>> facetItems(String json) {
        assertThat(code(json)).isEqualTo(STATUS_OK);
        return JsonPath.parse(json).read(PATH_ITEMS, List.class);
    }

    protected static List<String> facetValues(String json) {
        return facetItems(json).stream().map(m -> String.valueOf(m.get("value"))).toList();
    }

    protected static List<String> facetLabels(String json) {
        return facetItems(json).stream().map(m -> String.valueOf(m.get("label"))).toList();
    }

    protected static long facetCountFor(String json, String value) {
        return facetItems(json).stream()
                .filter(m -> value.equals(String.valueOf(m.get("value"))))
                .map(m -> Long.parseLong(String.valueOf(m.get("count"))))
                .findFirst().orElse(0L);
    }

    protected long onboardEmp(String empNo, String name, long deptId, int probationMonths,
            LocalDate hireDate) {
        String hire = OaTime.DATE.format(hireDate);
        String saved = post("/api/personnel/employee/save", Map.of(
                "empNo", empNo, "empName", name, "sex", 1,
                "departmentId", String.valueOf(deptId),
                "positionId", String.valueOf(posDev),
                "hireDate", hire, "probationMonths", probationMonths));
        assertThat(code(saved)).isEqualTo(STATUS_OK);
        long id = Long.parseLong(dataValue(saved, PATH_ROW_ID));
        assertThat(code(post("/api/personnel/employee/confirm-entry", Map.of(
                PATH_ROW_ID, String.valueOf(id), "hireDate", hire,
                "probationMonths", probationMonths)))).isEqualTo(STATUS_OK);
        return id;
    }

    protected long createIntent(String name, String mobile, LocalDate hireDate) {
        String res = post("/api/personnel/intent/save", Map.of(
                "empName", name, "sex", 1, "mobile", mobile,
                "hireDate", OaTime.DATE.format(hireDate), "workType", 0,
                "departmentId", String.valueOf(deptMkt),
                "positionId", String.valueOf(posMkt)));
        assertThat(code(res)).isEqualTo(STATUS_OK);
        return Long.parseLong(dataValue(res, PATH_ROW_ID));
    }

    protected long ensureRecPosition(String code, String name, long deptId) {
        jdbc.update("insert into hros_position (name, job_title_number, department_id, status, "
                + "open_date, created_at, updated_at, deleted) "
                + "values (?, ?, ?, 1, current_date, now(), now(), false)", name, code, deptId);
        Long id = jdbc.queryForObject(
                "select id from hros_position where job_title_number = ? and deleted = false",
                Long.class, code);
        assertThat(id).isNotNull();
        return id;
    }

    protected long createChannel(String name) {
        String res = post("/api/recruitment/channel/save", Map.of("name", name, "enabled", true));
        assertThat(code(res)).isEqualTo(STATUS_OK);
        return Long.parseLong(dataValue(res, PATH_ROW_ID));
    }

    protected long createJob(long positionId, String title, long channelId) {
        String res = post("/api/recruitment/job/save", Map.of(
                "positionId", String.valueOf(positionId), "title", title,
                "headcount", 2, "dutyRequire", "THF10 req",
                "channelIds", List.of(String.valueOf(channelId))));
        assertThat(code(res)).isEqualTo(STATUS_OK);
        return Long.parseLong(dataValue(res, PATH_ROW_ID));
    }

    protected long createCandidate(String name, String mobile, String intentPos,
            long positionId, long channelId) {
        String res = post("/api/recruitment/candidate/save", Map.of(
                "name", name, "mobile", mobile, "intentPosition", intentPos,
                "positionId", String.valueOf(positionId),
                "channelId", String.valueOf(channelId)));
        assertThat(code(res)).isEqualTo(STATUS_OK);
        return Long.parseLong(dataValue(res, "candidate.id"));
    }

    protected void createSocial(long employeeId, int year, int month, int fundKind,
            String baseAmount, int status) {
        String res = post("/api/social/record/save", Map.of(
                "employeeId", String.valueOf(employeeId),
                "statYear", year, "statMonth", month, "fundKind", fundKind,
                "baseAmount", baseAmount, "companyAmount", "800",
                "personalAmount", "400", "status", status));
        assertThat(code(res)).isEqualTo(STATUS_OK);
    }

    protected long createAssetAndAssign(String assetNo, String name, int category,
            Long holderEmpId) {
        String res = post("/api/adminasset/asset/save", Map.of(
                "assetNo", assetNo, "assetName", name, "category", category));
        assertThat(code(res)).isEqualTo(STATUS_OK);
        long id = Long.parseLong(dataValue(res, PATH_ROW_ID));
        if (holderEmpId != null) {
            assertThat(code(post("/api/adminasset/asset/receive", Map.of(
                    PATH_ROW_ID, String.valueOf(id),
                    "employeeId", String.valueOf(holderEmpId))))).isEqualTo(STATUS_OK);
        }
        return id;
    }

    protected void createEcontract(long employeeId, String no, LocalDate start, LocalDate end) {
        String res = post("/api/econtract/contract/save", Map.of(
                "employeeId", String.valueOf(employeeId), "contractNo", no,
                "contractType", 1, "termType", 1,
                "startDate", OaTime.DATE.format(start),
                "endDate", OaTime.DATE.format(end)));
        assertThat(code(res)).isEqualTo(STATUS_OK);
    }

    protected void setupDeptScopedUser(String username, long deptId, String empNo) {
        long userId = ensureUser(username, "域隔离测试号", DS_PASS);
        jdbc.update("update sys_user set data_scope = ? where id = ?",
                OrgScopeConstants.SCOPE_DEPT, userId);
        jdbc.update("insert into hros_employee (emp_no, emp_name, sex, department_id, sys_user_id, "
                + "work_status, created_at, updated_at, deleted) OVERRIDING SYSTEM VALUE "
                + "values (?, '域测试员工', 1, ?, ?, 2, now(), now(), false)",
                empNo, deptId, userId);
    }

    protected void setupEmptyCustomUser(String username) {
        long userId = ensureUser(username, "空自定义域账号", DS_PASS);
        jdbc.update("update sys_user set data_scope = ? where id = ?",
                OrgScopeConstants.SCOPE_MANUAL, userId);
    }
}
