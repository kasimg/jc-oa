package com.jc.oa;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jc.oa.hros.org.util.OrgExcelSheetUtils;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.util.UriComponentsBuilder;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 组织导入导出/员工读面测试帮手: 冒烟账号登录 + cookie 会话、多段上传、
 * 导出 url 下载、xlsx 读表与 94xx 段夹具。写法同 OrgSwitchScopeTest, 拆类只为过行数上限。
 */
abstract class OrgExcelTestSupport extends OaIntegrationTest {

    static final String SMOKE_USER = "org_excel_smoke";
    static final String SMOKE_NAME = "组织导入导出冒烟账号";
    static final String SMOKE_PASSWORD = "OrgExcel123";
    static final String UPLOAD = "/api/org/import/upload";
    static final String DEPT_IMPORT = "/api/org/department/import-add";
    static final String DEPT_IMPORT_UPDATE = "/api/org/department/import-update";
    static final String POS_IMPORT = "/api/org/position/import-add";
    static final String POS_IMPORT_UPDATE = "/api/org/position/import-update";
    static final String DOWNLOAD = "/api/org/export/download";
    static final String CHANGE = "/api/org/department/employee-batch-change";
    static final String EMPLOYEES = "/api/org/department/employees?departmentId=";

    @Autowired
    private ObjectMapper jsonMapper;

    @BeforeEach
    void setUpBase() {
        clearFixtures();
        login();
    }

    /** 夹具按 94xx 段自建自清; 种子部门/员工只读 */
    private void clearFixtures() {
        jdbc.update("delete from hros_employee where emp_no like 'IMP-E-%'");
        jdbc.update("delete from hros_position where job_title_number like 'IMP-P-%'");
        jdbc.update("delete from hros_department where serial_no like 'IMP-%'");
        jdbc.update("delete from hros_department where id in (9460, 9470)");
    }

    protected void insertPosition(long id, String name, String number) {
        jdbc.update("""
                insert into hros_position (id, name, job_title_number, created_at, updated_at, deleted)
                OVERRIDING SYSTEM VALUE values (?, ?, ?, now(), now(), false)
                """, id, name, number);
    }

    protected void insertEmployee(long id, String empNo, String name, long deptId,
            Long positionId, int status) {
        jdbc.update("""
                insert into hros_employee (id, emp_no, emp_name, sex, department_id, position_id,
                    work_status, created_at, updated_at, deleted)
                OVERRIDING SYSTEM VALUE values (?, ?, ?, 1, ?, ?, ?, now(), now(), false)
                """, id, empNo, name, deptId, positionId, status);
    }

    protected void insertDepartment(long id, Long parentId, String name, int status) {
        jdbc.update("""
                insert into hros_department (id, parent_id, name, category, status, sort,
                    created_at, updated_at, deleted)
                OVERRIDING SYSTEM VALUE values (?, ?, ?, 2, ?, 9, now(), now(), false)
                """, id, parentId, name, status);
    }

    protected long deptId(String serialNo) {
        Long id = jdbc.queryForObject("select id from hros_department "
                + "where serial_no = ? and deleted = false", Long.class, serialNo);
        assertThat(id).isNotNull();
        return id;
    }

    protected String exportUrl(String path) {
        JsonNode data = json(post(path, Map.of())).path("data");
        String url = data.path("url").asText();
        assertThat(url).contains(DOWNLOAD).contains("path=");
        return url;
    }

    protected byte[] download(String url) {
        String raw = UriComponentsBuilder.fromUriString(url).build().getQueryParams().getFirst("path");
        String path = raw == null ? "" : URLDecoder.decode(raw, StandardCharsets.UTF_8);
        MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("path", path);
        HttpHeaders headers = cookieHeader(cookie);
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        ResponseEntity<byte[]> resp = rest.exchange(DOWNLOAD, HttpMethod.POST,
                new HttpEntity<>(form, headers), byte[].class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        assertThat(String.valueOf(resp.getHeaders().getContentType())).contains("spreadsheetml");
        byte[] bytes = resp.getBody();
        assertThat(bytes).isNotNull();
        assertThat(bytes.length).isGreaterThan(2);
        assertThat(bytes[0]).isEqualTo((byte) 'P');
        assertThat(bytes[1]).isEqualTo((byte) 'K');
        return bytes;
    }

    protected String upload(byte[] bytes, String fileName) {
        MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("file", new ByteArrayResource(bytes) {
            @Override
            public String getFilename() {
                return fileName;
            }
        });
        HttpHeaders headers = cookieHeader(cookie);
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        ResponseEntity<String> resp = rest.exchange(UPLOAD, HttpMethod.POST,
                new HttpEntity<>(form, headers), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        JsonNode body = json(resp.getBody());
        assertThat(body.path("code").asText()).isEqualTo("OK");
        return body.path("data").path("filePath").asText();
    }

    protected static List<List<String>> readXlsx(byte[] bytes) {
        return OrgExcelSheetUtils.read(bytes);
    }

    protected static JsonNode findEmployee(JsonNode rows, long id) {
        for (JsonNode row : rows) {
            if (row.path("id").asLong() == id) {
                return row;
            }
        }
        return null;
    }

    private void login() {
        ensureUser(SMOKE_USER, SMOKE_NAME, SMOKE_PASSWORD);
        grantAdminRole(SMOKE_USER);
        authSession(SMOKE_USER, SMOKE_PASSWORD);
    }

    protected JsonNode json(String body) {
        try {
            return jsonMapper.readTree(body);
        } catch (JsonProcessingException e) {
            throw new AssertionError("响应不是合法 JSON", e);
        }
    }
}
