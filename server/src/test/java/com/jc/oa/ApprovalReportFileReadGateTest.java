package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.handler.OaJsonb;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import static org.assertj.core.api.Assertions.assertThat;

/** 审批与工作汇报附件行级读闸集成测试 (ADR 0023 ticket 03). */
@Tag("data-safety")
public class ApprovalReportFileReadGateTest extends OaIntegrationTest {

    private static final String PASSWORD = "GateTest123";
    private static final String ADMIN_USER = "apr_rpt_fg_admin";
    private static final byte[] BYTES = "APPROVAL-REPORT-GATE-BYTES".getBytes(StandardCharsets.UTF_8);

    @Autowired
    private TestRestTemplate rest;
    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void loginAdmin() {
        ensureUser(ADMIN_USER, "读闸管理员", PASSWORD);
        grantAdminRole(ADMIN_USER);
        cookie = loginSession(ADMIN_USER, PASSWORD);
    }

    @Test
    void approvalDraftAndOrphanGatesWork() {
        String uploader = loginAsRole("apr_fg_uploader", "apr_fg_emp_role", "employee", List.of(), List.of());
        String unrelated = loginAsRole("apr_fg_unrelated", "apr_fg_emp_role", "employee", List.of(), List.of());
        String portal = loginAsRole("apr_fg_portal", "apr_fg_sup_role", "supplier", List.of(), List.of());

        String draft = uploadSpecial("/api/file/upload-approval", "draft.pdf", uploader);
        assertReadBoth(uploader, draft, true);
        assertAllowed(download(cookie, draft));
        assertReadBoth(unrelated, draft, false);
        assertReadBoth(portal, draft, false);

        String orphan = uploadSpecial("/api/file/upload-approval", "orphan.pdf", uploader);
        jdbc.update("delete from sys_file_upload_owner where rel_path = ?", orphan);
        assertDenied(download(uploader, orphan));
        assertDenied(download(unrelated, orphan));
        assertDenied(download(portal, orphan));
        assertAllowed(download(cookie, orphan));
    }

    @Test
    void approvalSubmittedAndLegacyAttachmentsEnforceParticipants() {
        String uploader = loginAsRole("apr_fg_uploader", "apr_fg_emp_role", "employee", List.of(), List.of());
        String approver = loginAsRole("apr_fg_approver", "apr_fg_emp_role", "employee", List.of(), List.of());
        String cc = loginAsRole("apr_fg_cc", "apr_fg_emp_role", "employee", List.of(), List.of());
        String unrelated = loginAsRole("apr_fg_unrelated", "apr_fg_emp_role", "employee", List.of(), List.of());
        String portal = loginAsRole("apr_fg_portal", "apr_fg_sup_role", "supplier", List.of(), List.of());
        long uploaderId = userIdOf("apr_fg_uploader");
        long approverId = userIdOf("apr_fg_approver");
        long ccId = userIdOf("apr_fg_cc");

        String submitted = uploadSpecial("/api/file/upload-approval", "submitted.pdf", uploader);
        insertApprovalStep(insertApprovalForm(uploaderId, List.of(ccId), submitted), 1, approverId);
        assertApprovalParticipants(submitted, uploader, approver, cc, unrelated, portal);

        String legacy = uploadSpecial("/api/file/upload-approval", "legacy.pdf", uploader);
        jdbc.update("delete from sys_file_upload_owner where rel_path = ?", legacy);
        insertApprovalStep(insertApprovalForm(uploaderId, List.of(ccId), legacy), 1, approverId);
        assertApprovalParticipants(legacy, uploader, approver, cc, unrelated, portal);
    }

    @Test
    void reportDraftAndOrphanGatesWork() {
        String reporter = loginAsRole("rpt_fg_reporter", "rpt_fg_emp_role", "employee", List.of(), List.of());
        String receiver = loginAsRole("rpt_fg_receiver", "rpt_fg_emp_role", "employee", List.of(), List.of());
        String unrelated = loginAsRole("rpt_fg_unrelated", "rpt_fg_emp_role", "employee", List.of(), List.of());
        String portal = loginAsRole("rpt_fg_portal", "rpt_fg_sup_role", "supplier", List.of(), List.of());

        String draft = uploadSpecial("/api/file/upload-report", "draft.pdf", reporter);
        assertReadBoth(reporter, draft, true);
        assertAllowed(download(cookie, draft));
        assertDenied(download(receiver, draft));
        assertDenied(download(unrelated, draft));
        assertDenied(download(portal, draft));

        String orphan = uploadSpecial("/api/file/upload-report", "orphan.pdf", reporter);
        jdbc.update("delete from sys_file_upload_owner where rel_path = ?", orphan);
        assertDenied(download(reporter, orphan));
        assertDenied(download(unrelated, orphan));
        assertDenied(download(portal, orphan));
        assertAllowed(download(cookie, orphan));
    }

    @Test
    void reportSubmittedAndLegacyAttachmentsEnforceScope() {
        String reporter = loginAsRole("rpt_fg_reporter", "rpt_fg_emp_role", "employee", List.of(), List.of());
        String receiver = loginAsRole("rpt_fg_receiver", "rpt_fg_emp_role", "employee", List.of(), List.of());
        String unrelated = loginAsRole("rpt_fg_unrelated", "rpt_fg_emp_role", "employee", List.of(), List.of());
        String portal = loginAsRole("rpt_fg_portal", "rpt_fg_sup_role", "supplier", List.of(), List.of());
        String viewAll = loginAsRole("rpt_fg_all", "rpt_fg_all_role", "employee",
                List.of("act:report.viewAll"), List.of());
        long deptA = ensureDept("RPT_FG_DEPT_A");
        long deptB = ensureDept("RPT_FG_DEPT_B");
        String mgrA = loginAsRole("rpt_fg_mgr_a", "rpt_fg_mgr_a_role", "employee",
                List.of("act:report.dept"), List.of(String.valueOf(deptA)));
        String mgrB = loginAsRole("rpt_fg_mgr_b", "rpt_fg_mgr_b_role", "employee",
                List.of("act:report.dept"), List.of(String.valueOf(deptB)));
        long reporterId = userIdOf("rpt_fg_reporter");
        long receiverId = userIdOf("rpt_fg_receiver");
        bindEmployeeDept(reporterId, "RPT_FG_EMP_1", "汇报测试员", deptA);

        String submitted = uploadSpecial("/api/file/upload-report", "submitted.pdf", reporter);
        insertWorkReport(reporterId, "汇报测试员", "2026-12-01", List.of(receiverId), submitted);
        assertReportMatrix(submitted, reporter, receiver, viewAll, mgrA, mgrB, unrelated, portal);

        String legacy = uploadSpecial("/api/file/upload-report", "legacy.pdf", reporter);
        jdbc.update("delete from sys_file_upload_owner where rel_path = ?", legacy);
        insertWorkReport(reporterId, "汇报测试员", "2026-12-02", List.of(receiverId), legacy);
        assertReportMatrix(legacy, reporter, receiver, viewAll, mgrA, mgrB, unrelated, portal);
    }

    private void assertApprovalParticipants(String path, String uploader, String approver,
            String cc, String unrelated, String portal) {
        assertReadBoth(uploader, path, true);
        assertReadBoth(approver, path, true);
        assertReadBoth(cc, path, true);
        assertAllowed(download(cookie, path));
        assertReadBoth(unrelated, path, false);
        assertReadBoth(portal, path, false);
    }

    private void assertReportMatrix(String path, String reporter, String receiver, String viewAll,
            String mgrA, String mgrB, String unrelated, String portal) {
        assertReadBoth(reporter, path, true);
        assertReadBoth(receiver, path, true);
        assertAllowed(download(viewAll, path));
        assertAllowed(download(mgrA, path));
        assertAllowed(download(cookie, path));
        assertDenied(download(mgrB, path));
        assertReadBoth(unrelated, path, false);
        assertReadBoth(portal, path, false);
    }

    private void assertReadBoth(String session, String path, boolean allowed) {
        if (allowed) {
            assertAllowed(download(session, path));
            assertAllowed(preview(session, path));
        } else {
            assertDenied(download(session, path));
            assertDenied(preview(session, path));
        }
    }

    private long insertApprovalForm(long applicantUserId, List<Long> ccUserIds, String path) {
        String attachJson = OaJsonb.write(List.of(Map.of("path", path, "name", "test.pdf")));
        return jdbc.queryForObject("""
                insert into hros_approval_form
                    (form_type, status, applicant_user_id, reason, start_date, cc_user_ids, attachments)
                values (9, 1, ?, '读闸测试审批单', current_date, cast(? as jsonb), cast(? as jsonb))
                returning id
                """, Long.class, applicantUserId, OaJsonb.write(ccUserIds), attachJson);
    }

    private void insertApprovalStep(long formId, int seq, long approverUserId) {
        jdbc.update("""
                insert into hros_approval_step (form_id, seq, approver_user_id, node_kind)
                values (?, ?, ?, 1)
                """, formId, seq, approverUserId);
    }

    private void insertWorkReport(long reporterUserId, String reporterName, String periodDate,
            List<Long> receiverIds, String path) {
        String attachJson = OaJsonb.write(List.of(Map.of("path", path, "name", "rpt.pdf")));
        String receiversJson = OaJsonb.write(
                receiverIds.stream().map(id -> Map.of("id", id, "name", "收件人")).toList());
        jdbc.update("""
                insert into work_report
                    (reporter_user_id, reporter_name, period_date, content, attachments, receivers)
                values (?, ?, cast(? as date), '{"today":"测试"}'::jsonb, cast(? as jsonb), cast(? as jsonb))
                """, reporterUserId, reporterName, periodDate, attachJson, receiversJson);
    }

    private long ensureDept(String name) {
        List<Long> ids = jdbc.queryForList(
                "select id from hros_department where name = ? and deleted = false", Long.class, name);
        return ids.isEmpty() ? jdbc.queryForObject(
                "insert into hros_department (name, sort) values (?, 99) returning id", Long.class, name) : ids.get(0);
    }

    private void bindEmployeeDept(long userId, String empNo, String empName, long deptId) {
        List<Long> ids = jdbc.queryForList(
                "select id from hros_employee where emp_no = ? and deleted = false", Long.class, empNo);
        if (ids.isEmpty()) {
            jdbc.update("""
                    insert into hros_employee (emp_no, emp_name, sex, sys_user_id, department_id, work_status)
                    values (?, ?, 1, ?, ?, 1)
                    """, empNo, empName, userId, deptId);
        } else {
            jdbc.update("update hros_employee set sys_user_id = ?, department_id = ?, work_status = 1 where id = ?",
                    userId, deptId, ids.get(0));
        }
    }

    private long userIdOf(String username) {
        return jdbc.queryForObject("select id from sys_user where username = ?", Long.class, username);
    }

    private String loginAsRole(String username, String roleKey, String base,
            List<String> points, List<String> reportDeptIds) {
        ensureUser(username, "测·" + username, PASSWORD);
        long userId = userIdOf(username);
        List<Long> rids = jdbc.queryForList("select id from sys_role where role_key = ?", Long.class, roleKey);
        long roleId = rids.isEmpty() ? jdbc.queryForObject("""
                insert into sys_role (name, role_key, order_num, data_scope, status, is_preset)
                values (?, ?, 999, 1, 0, false) returning id
                """, Long.class, roleKey, roleKey) : rids.get(0);
        String roleJson = OaJsonb.write(Map.of("base", base, "points", points, "reportDeptIds", reportDeptIds));
        jdbc.update("""
                insert into sys_field_data (biz_object, biz_id, data)
                values ('sysadmin.role', ?, cast(? as jsonb))
                on conflict (biz_object, biz_id) do update set data = excluded.data, deleted = false
                """, roleId, roleJson);
        jdbc.update("delete from sys_user_role where user_id = ?", userId);
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?)", userId, roleId);
        return loginSession(username, PASSWORD);
    }

    private String uploadSpecial(String uri, String filename, String sessionCookie) {
        HttpHeaders part = new HttpHeaders();
        part.setContentType(MediaType.APPLICATION_PDF);
        MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("file", new HttpEntity<>(new NamedBytes(BYTES, filename), part));
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        headers.add(HttpHeaders.COOKIE, sessionCookie);
        ResponseEntity<String> up = rest.exchange(uri, HttpMethod.POST,
                new HttpEntity<>(form, headers), String.class);
        assertThat(up.getBody()).contains("\"code\":\"OK\"");
        return JsonPath.read(up.getBody(), "$.data.path");
    }

    private void assertAllowed(ResponseEntity<byte[]> resp) {
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        assertThat(resp.getBody()).isEqualTo(BYTES);
    }

    private void assertDenied(ResponseEntity<byte[]> resp) {
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        assertThat(new String(resp.getBody() == null ? new byte[0] : resp.getBody(),
                StandardCharsets.UTF_8)).contains("AUTH-403");
    }

    private ResponseEntity<byte[]> download(String session, String path) {
        return rest.exchange(URI.create("/api/file/download?path=" + enc(path)), HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), byte[].class);
    }

    private ResponseEntity<byte[]> preview(String session, String path) {
        return rest.exchange(URI.create("/api/file/preview?path=" + enc(path)), HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), byte[].class);
    }

    private static String enc(String path) {
        return URLEncoder.encode(path, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static final class NamedBytes extends ByteArrayResource {
        private final String fileName;

        NamedBytes(byte[] bytes, String fileName) {
            super(bytes);
            this.fileName = fileName;
        }

        @Override
        public String getFilename() {
            return fileName;
        }
    }
}
