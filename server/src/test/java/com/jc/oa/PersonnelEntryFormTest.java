package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.OaTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 入职登记表自助填报集成测试 (第 10 刀, B 档自拟口径):
 * HR 生成/复用 token 链接 → 门户匿名读预填 → 提交回写主档 + 人事动态 → 重复提交拒绝;
 * 另钉无效/过期 token 三态与必填/格式校验。
 */
class PersonnelEntryFormTest extends PersonnelFlowTestSupport {

    @Test
    void linkCreateReuseAndFormPrefill() {
        long id = pendingEmployee("FLOW-ENTRY-A", "登记甲");
        String created = post("/api/personnel/intent/entry-link", Map.of("id", String.valueOf(id)));
        assertThat(code(created)).isEqualTo("OK");
        String token = dataValue(created, "token");
        assertThat(token).hasSize(32);
        assertThat(dataValue(created, "path")).isEqualTo("/entry/" + token);
        assertThat(dataValue(created, "expiresAt")).isNotBlank();
        String again = post("/api/personnel/intent/entry-link", Map.of("id", String.valueOf(id)));
        assertThat(dataValue(again, "token")).isEqualTo(token);

        String form = getAnon("/api/portal/entry/" + token);
        assertThat(code(form)).isEqualTo("OK");
        assertThat(dataValue(form, "state")).isEqualTo("valid");
        assertThat(dataValue(form, "employeeName")).isEqualTo("登记甲");
        assertThat(JsonPath.parse(form).read("$.data.blocks", List.class)).hasSize(11);
        assertThat(dataValue(form, "fields.empName")).isEqualTo("登记甲");
        assertThat(JsonPath.parse(form).read("$.data.options.sex", List.class)).isNotEmpty();
    }

    @Test
    void submitWritesBackAndLocks() {
        long id = pendingEmployee("FLOW-ENTRY-A2", "登记甲");
        String token = dataValue(post("/api/personnel/intent/entry-link",
                Map.of("id", String.valueOf(id))), "token");
        String submitted = postAnon("/api/portal/entry/" + token, submitBody());
        assertThat(code(submitted)).isEqualTo("OK");
        assertThat(dataValue(submitted, "submittedAt")).isNotBlank();
        assertThat(jdbc.queryForObject("select mobile from hros_employee where id = ?",
                String.class, id)).isEqualTo("13800001111");
        assertThat(jdbc.queryForObject("select ov_school from hros_employee where id = ?",
                String.class, id)).isEqualTo("示例大学");
        assertThat(jdbc.queryForObject("select ov_education from hros_employee where id = ?",
                Integer.class, id)).isEqualTo(4);
        assertThat(workStatusOf(id)).isEqualTo(-1);
        assertThat(jdbc.queryForObject("select content from hros_emp_history where employee_id = ?",
                String.class, id)).contains("提交了入职登记表");

        String after = getAnon("/api/portal/entry/" + token);
        assertThat(dataValue(after, "state")).isEqualTo("submitted");
        assertThat(dataValue(after, "fields.mobile")).isEqualTo("13800001111");
        assertThat(code(postAnon("/api/portal/entry/" + token, submitBody()))).isEqualTo("PER-1086");

        String submission = get("/api/personnel/intent/entry-submission?id=" + id);
        assertThat(code(submission)).isEqualTo("OK");
        List<Map<String, Object>> readRows = plainRows(submission);
        assertThat(readRows).hasSize(1);
        assertThat(String.valueOf(readRows.get(0).get("submittedAt"))).isNotBlank();
        @SuppressWarnings("unchecked")
        Map<String, Object> fields = (Map<String, Object>) readRows.get(0).get("fields");
        assertThat(String.valueOf(fields.get("empName"))).isEqualTo("登记甲");
        String reused = post("/api/personnel/intent/entry-link", Map.of("id", String.valueOf(id)));
        assertThat(dataValue(reused, "token")).isEqualTo(token);
        assertThat(dataValue(reused, "submittedAt")).isNotBlank();
    }

    @Test
    void submitWritesBackChildRows() {
        long id = pendingEmployee("FLOW-ENTRY-A3", "登记子表");
        String token = dataValue(post("/api/personnel/intent/entry-link",
                Map.of("id", String.valueOf(id))), "token");
        assertThat(code(postAnon("/api/portal/entry/" + token, submitBody()))).isEqualTo("OK");

        assertEducationRow(id);
        assertWorkRow(id);
        assertEmergencyRow(id);
        assertFamilyRow(id);
    }

    private void assertEducationRow(long id) {
        Map<String, Object> edu = jdbc.queryForMap("select school, education, "
                + "enrollment_date::text as enrollment_date, graduation_date::text as graduation_date, "
                + "major from hros_emp_education where employee_id = ? and deleted = false", id);
        assertThat(edu.get("school")).isEqualTo("示例大学");
        assertThat(((Number) edu.get("education")).intValue()).isEqualTo(4);
        assertThat(edu.get("enrollment_date")).isEqualTo("2010-09-01");
        assertThat(edu.get("graduation_date")).isEqualTo("2014-06-30");
        assertThat(edu.get("major")).isEqualTo("计算机科学");
    }

    private void assertWorkRow(long id) {
        Map<String, Object> work = jdbc.queryForMap("select company_name, position_name, "
                + "start_date::text as start_date, end_date::text as end_date, work_desc "
                + "from hros_emp_work_exp where employee_id = ? and deleted = false", id);
        assertThat(work.get("company_name")).isEqualTo("示例公司");
        assertThat(work.get("position_name")).isEqualTo("工程师");
        assertThat(work.get("start_date")).isEqualTo("2014-07-01");
        assertThat(work.get("end_date")).isEqualTo("2019-12-31");
        assertThat(String.valueOf(work.get("work_desc"))).contains("离职原因：个人发展", "证明人：王五",
                "证明人电话：13700002222", "工作备注：负责核心项目");
    }

    private void assertEmergencyRow(long id) {
        Map<String, Object> emg = jdbc.queryForMap("select contact_name, relationship, mobile, address, "
                + "is_primary from hros_emp_emergency where employee_id = ? and deleted = false", id);
        assertThat(emg.get("contact_name")).isEqualTo("张三");
        assertThat(((Number) emg.get("relationship")).intValue()).isEqualTo(1);
        assertThat(emg.get("mobile")).isEqualTo("13900001111");
        assertThat(emg.get("address")).isEqualTo("北京市朝阳区");
        assertThat(emg.get("is_primary")).isEqualTo(true);
    }

    private void assertFamilyRow(long id) {
        Map<String, Object> fam = jdbc.queryForMap("select member_name, relationship, mobile, "
                + "birthday_month, company, job_title from hros_emp_family "
                + "where employee_id = ? and deleted = false", id);
        assertThat(fam.get("member_name")).isEqualTo("李四");
        assertThat(((Number) fam.get("relationship")).intValue()).isEqualTo(3);
        assertThat(fam.get("mobile")).isEqualTo("13600002222");
        assertThat(fam.get("birthday_month")).isEqualTo("1991-03");
        assertThat(fam.get("company")).isEqualTo("示例单位");
        assertThat(fam.get("job_title")).isEqualTo("经理");
    }

    @Test
    void invalidAndExpiredTokenStates() {
        assertThat(dataValue(getAnon("/api/portal/entry/nosuchtoken000000000000000000"), "state"))
                .isEqualTo("invalid");
        assertThat(code(postAnon("/api/portal/entry/nosuchtoken000000000000000000", submitBody())))
                .isEqualTo("PER-1084");

        long expiredId = pendingEmployee("FLOW-ENTRY-B", "登记乙");
        String expiredToken = dataValue(post("/api/personnel/intent/entry-link",
                Map.of("id", String.valueOf(expiredId))), "token");
        jdbc.update("update hros_entry_token set expires_at = now() - interval '1 day' "
                + "where token = ?", expiredToken);
        assertThat(dataValue(getAnon("/api/portal/entry/" + expiredToken), "state"))
                .isEqualTo("expired");
        assertThat(code(postAnon("/api/portal/entry/" + expiredToken, submitBody())))
                .isEqualTo("PER-1085");
        String renewed = post("/api/personnel/intent/entry-link",
                Map.of("id", String.valueOf(expiredId)));
        assertThat(dataValue(renewed, "token")).isNotEqualTo(expiredToken);
    }

    @Test
    void requiredAndFormatValidation() {
        long id = pendingEmployee("FLOW-ENTRY-D", "登记丁");
        String token = dataValue(post("/api/personnel/intent/entry-link",
                Map.of("id", String.valueOf(id))), "token");
        String missing = postAnon("/api/portal/entry/" + token,
                Map.of("fields", Map.of("empName", "登记丁"), "blockRows", Map.of()));
        assertThat(code(missing)).isEqualTo("PER-1087");
        assertThat(JsonPath.parse(missing).read("$.message", String.class))
                .contains("手机号码", "手写签名", "教育经历");

        Map<String, Object> badDate = submitBody();
        @SuppressWarnings("unchecked")
        Map<String, Object> badFields = new LinkedHashMap<>((Map<String, Object>) badDate.get("fields"));
        badFields.put("birthday", "2026-13-40");
        badDate.put("fields", badFields);
        assertThat(code(postAnon("/api/portal/entry/" + token, badDate))).isEqualTo("PER-1079");

        long onboardId = onboard("FLOW-ENTRY-C", "登记丙", 3, OaTime.today().minusDays(30));
        assertThat(code(post("/api/personnel/intent/entry-link",
                Map.of("id", String.valueOf(onboardId))))).isEqualTo("PER-1050");
    }

    private long pendingEmployee(String empNo, String name) {
        String created = post("/api/personnel/intent/save", Map.of(
                "empName", name, "sex", 1,
                "hireDate", OaTime.DATE.format(OaTime.today().plusDays(5)),
                "workType", 0, "probationMonths", 3));
        assertThat(code(created)).isEqualTo("OK");
        long id = Long.parseLong(dataValue(created, "id"));
        jdbc.update("update hros_employee set emp_no = ? where id = ?", empNo, id);
        return id;
    }

    /** 最小合法提交 (必填段各一行 + 画布签名假 data URL) */
    private static Map<String, Object> submitBody() {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("empName", "登记甲");
        fields.put("mobile", "13800001111");
        fields.put("signature", "data:image/png;base64,iVBORw0KGgo=");
        Map<String, Object> rows = new LinkedHashMap<>();
        rows.put("5", List.of(Map.of("education", "4", "school", "示例大学",
                "profession", "计算机科学", "enrollmentDt", "2010-09-01",
                "graduationDt", "2014-06-30")));
        rows.put("6", List.of(Map.of("workName", "示例公司", "workDuty", "工程师",
                "workStartDt", "2014-07-01", "workEndDt", "2019-12-31",
                "workLeaveReason", "个人发展", "referee", "王五",
                "refereeTel", "13700002222", "workRemark", "负责核心项目")));
        rows.put("7", List.of(Map.of("contactName", "张三", "contactRelationship", "父亲",
                "contactPhone", "13900001111", "contactAddress", "北京市朝阳区",
                "contactIsPrimary", "true")));
        rows.put("8", List.of(Map.of("relativeName", "李四", "relativeRelation", "配偶",
                "relativeBirthday", "1991-03", "relativeMobile", "13600002222",
                "relativeCompany", "示例单位", "relativeJobTitle", "经理")));
        rows.put("10", List.of(Map.of("skillName", "示例证书")));
        rows.put("11", List.of(Map.of("trainingName", "新员工培训")));
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("fields", fields);
        body.put("blockRows", rows);
        return body;
    }

    private String getAnon(String path) {
        ResponseEntity<String> resp = rest.getForEntity(path, String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    private String postAnon(String path, Object body) {
        ResponseEntity<String> resp = rest.postForEntity(path, body, String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }
}
