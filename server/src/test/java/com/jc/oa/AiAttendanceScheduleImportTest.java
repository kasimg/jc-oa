package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.sheet.SheetTextUtils;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.LinkedMultiValueMap;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * AI 对外排班 Excel 导入: Bearer key + attendance.schedule.edit 点闸 + preview 零写入 +
 * import 幂等重放/冲突 + 整批失败不写入 + 审计落库.
 */
class AiAttendanceScheduleImportTest extends AiTestSupport {

    private static final String PREVIEW_PATH = "/api/ai/v1/attendance/schedule/preview";
    private static final String IMPORT_PATH = "/api/ai/v1/attendance/schedule/import";

    private Long groupId;
    private Long employeeId;
    private String empName;
    private String username;
    private String shiftName;
    private String key;
    private Long userId;

    @BeforeEach
    void setUp() {
        clean();
        userId = resetUser("aisch_hr", "排班导入AI账号");
        bindRole(userId, "business");
        jdbc.update("""
                insert into sys_field_data (biz_object, biz_id, data)
                select 'sysadmin.role', r.id,
                       '{"base":"business","points":["act:attendance.schedule.edit"]}'::jsonb
                from sys_role r where r.role_key = 'business'
                on conflict (biz_object, biz_id) do update set data = excluded.data, deleted = false
                """);
        key = createKey(userId, "排班导入测试").key();
        username = "aisch_hr";
        shiftName = "AISCH-白班";
        long shiftId = jdbc.queryForObject("""
                insert into hros_att_shift (name, shift_type, work_start, work_end,
                    rest_start, rest_end, work_hours)
                values (?, 1, '09:00', '18:00', '12:00', '13:30', 7.5)
                returning id
                """, Long.class, shiftName);
        groupId = jdbc.queryForObject("""
                insert into hros_att_group (name, attendance_type, shift_id, workdays, enabled,
                    scope_department_ids, scope_employee_ids, created_at, updated_at, deleted)
                values ('AISCH-排班组', 2, ?, 31, true, '[]'::jsonb, '[]'::jsonb, now(), now(), false)
                returning id
                """, Long.class, shiftId);
        empName = "排班导入甲";
        employeeId = jdbc.queryForObject("""
                insert into hros_employee (emp_no, emp_name, sex, work_status, hire_date, sys_user_id,
                    created_at, updated_at, deleted)
                values ('AISCH-01', ?, 1, 2, date '2026-01-05', ?, now(), now(), false)
                returning id
                """, Long.class, empName, userId);
        jdbc.update("""
                insert into hros_att_group_member (group_id, employee_id, created_at, updated_at, deleted)
                values (?, ?, now(), now(), false)
                """, groupId, employeeId);
    }

    @AfterEach
    void tearDown() {
        jdbc.update("""
                update sys_field_data
                   set data = jsonb_set(data, '{points}',
                       (select coalesce(jsonb_agg(e), '[]'::jsonb)
                          from jsonb_array_elements(data->'points') e
                         where e <> '"act:attendance.schedule.edit"'::jsonb), true)
                 where biz_object = 'sysadmin.role'
                   and biz_id = (select id from sys_role where role_key = 'business')
                """);
        clean();
    }

    private void clean() {
        jdbc.update("delete from hros_att_schedule where group_id in "
                + "(select id from hros_att_group where name like 'AISCH-%')");
        jdbc.update("delete from hros_att_group_member where group_id in "
                + "(select id from hros_att_group where name like 'AISCH-%')");
        jdbc.update("delete from hros_att_group where name like 'AISCH-%'");
        jdbc.update("delete from hros_att_shift where name like 'AISCH-%'");
        jdbc.update("delete from hros_employee where emp_no like 'AISCH-%'");
        jdbc.update("delete from sys_user_role where user_id in "
                + "(select id from sys_user where username like 'aisch_%')");
        jdbc.update("delete from sys_user where username like 'aisch_%'");
        jdbc.update("delete from ai_idempotency_key");
        jdbc.update("delete from ai_audit_log");
        jdbc.update("delete from ai_api_key");
    }

    private ResponseEntity<String> post(String rawKey, String path, String idemKey,
            Map<String, String> params, String fileName, byte[] bytes) {
        LinkedMultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        params.forEach(form::add);
        if (bytes != null) {
            HttpHeaders fileHeaders = new HttpHeaders();
            fileHeaders.setContentType(MediaType.APPLICATION_OCTET_STREAM);
            ByteArrayResource file = new ByteArrayResource(bytes) {
                @Override
                public String getFilename() {
                    return fileName;
                }
            };
            form.add("file", new HttpEntity<>(file, fileHeaders));
        }
        HttpHeaders headers = bearerHeader(rawKey);
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        if (idemKey != null) {
            headers.set("Idempotency-Key", idemKey);
        }
        return rest.exchange(path, HttpMethod.POST, new HttpEntity<>(form, headers), String.class);
    }

    private byte[] workbook(String shiftCell) {
        String[] headers = {"姓名", "账号", "12/21", "12/22"};
        List<List<String>> rows = List.of(List.of(empName, username, shiftCell, ""));
        return SheetTextUtils.write("排班导入", headers, rows,
                () -> AttendanceErrorCode.SCHEDULE_IMPORT_INVALID.of("test"));
    }

    private long scheduleCount() {
        return jdbc.queryForObject("select count(*) from hros_att_schedule where group_id = ? "
                + "and deleted = false", Long.class, groupId);
    }

    @Test
    void previewZeroWriteAndReady() {
        ResponseEntity<String> resp = post(key, PREVIEW_PATH, null,
                Map.of("month", "2027-01"), "import.xlsx", workbook(shiftName));
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        String body = resp.getBody();
        assertThat(JsonPath.<String>read(body, "$.status")).isEqualTo("SUCCESS");
        assertThat(JsonPath.<String>read(body, "$.code")).isEqualTo("OK");
        assertThat(JsonPath.<Boolean>read(body, "$.data.ready")).isTrue();
        assertThat(JsonPath.<Integer>read(body, "$.data.filled")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(body, "$.data.cleared")).isEqualTo(1);
        assertThat(JsonPath.<List<Object>>read(body, "$.data.errors")).isEmpty();
        assertThat(scheduleCount()).isZero();
        Map<String, Object> audit = jdbc.queryForMap(
                "select operation, result_status, result_code from ai_audit_log order by id desc limit 1");
        assertThat(audit).containsEntry("operation", "attendance.schedule.preview")
                .containsEntry("result_status", "SUCCESS").containsEntry("result_code", "OK");
    }

    @Test
    void importSuccessReplayAndConflict() {
        byte[] file = workbook(shiftName);
        Map<String, String> params = Map.of("groupId", String.valueOf(groupId), "month", "2027-01");
        ResponseEntity<String> first = post(key, IMPORT_PATH, "sch-1", params, "import.xlsx", file);
        assertThat(first.getStatusCode().value()).isEqualTo(200);
        String body = first.getBody();
        assertThat(JsonPath.<String>read(body, "$.status")).isEqualTo("SUCCESS");
        assertThat(JsonPath.<String>read(body, "$.code")).isEqualTo("OK");
        assertThat(JsonPath.<Boolean>read(body, "$.data.imported")).isTrue();
        assertThat(JsonPath.<Integer>read(body, "$.data.filled")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(body, "$.data.cleared")).isEqualTo(1);
        assertThat(jdbc.queryForObject("select source from hros_att_schedule where group_id = ? "
                + "and employee_id = ? and work_date = date '2026-12-21' and deleted = false",
                Integer.class, groupId, employeeId)).isEqualTo(5);
        ResponseEntity<String> replay = post(key, IMPORT_PATH, "sch-1", params, "import.xlsx", file);
        assertThat(replay.getBody()).isEqualTo(body);
        assertThat(scheduleCount()).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from ai_audit_log "
                + "where operation = 'attendance.schedule.import'", Long.class)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("select count(*) from ai_idempotency_key", Long.class))
                .isEqualTo(1L);
        ResponseEntity<String> conflict = post(key, IMPORT_PATH, "sch-1", params, "import.xlsx",
                workbook("不存在的班次"));
        assertThat(conflict.getStatusCode().value()).isEqualTo(200);
        assertThat(JsonPath.<String>read(conflict.getBody(), "$.status")).isEqualTo("NEEDS_INPUT");
        assertThat(JsonPath.<String>read(conflict.getBody(), "$.code")).isEqualTo("AI-0012");
        assertThat(scheduleCount()).isEqualTo(1);
    }

    @Test
    void invalidFileNeedsInputNoWriteAndPlaceholderReleased() {
        Map<String, String> params = Map.of("groupId", String.valueOf(groupId), "month", "2027-01");
        ResponseEntity<String> preview = post(key, PREVIEW_PATH, null, params, "import.xlsx",
                workbook("不存在的班次"));
        assertThat(preview.getStatusCode().value()).isEqualTo(200);
        String pbody = preview.getBody();
        assertThat(JsonPath.<String>read(pbody, "$.status")).isEqualTo("NEEDS_INPUT");
        assertThat(JsonPath.<String>read(pbody, "$.code")).isEqualTo("AI-0020");
        assertThat(JsonPath.<Boolean>read(pbody, "$.data.ready")).isFalse();
        assertThat(JsonPath.<String>read(pbody, "$.data.errors[0].message")).contains("不存在");
        ResponseEntity<String> imp = post(key, IMPORT_PATH, "sch-bad", params, "import.xlsx",
                workbook("不存在的班次"));
        assertThat(JsonPath.<String>read(imp.getBody(), "$.status")).isEqualTo("NEEDS_INPUT");
        assertThat(JsonPath.<String>read(imp.getBody(), "$.code")).isEqualTo("AI-0020");
        assertThat(JsonPath.<Boolean>read(imp.getBody(), "$.data.imported")).isFalse();
        assertThat(scheduleCount()).isZero();
        assertThat(jdbc.queryForObject("select count(*) from ai_idempotency_key where idem_key = 'sch-bad'",
                Long.class)).isZero();
        ResponseEntity<String> missing = post(key, IMPORT_PATH, "sch-missing", params, null, null);
        assertThat(JsonPath.<String>read(missing.getBody(), "$.status")).isEqualTo("NEEDS_INPUT");
        assertThat(JsonPath.<String>read(missing.getBody(), "$.code")).isEqualTo("AI-0020");
        assertThat(missing.getBody().getBytes(StandardCharsets.UTF_8)).isNotEmpty();
    }

    @Test
    void forbiddenWithoutSchedulePoint() {
        Long empUserId = resetUser("aisch_emp", "无排班点账号");
        bindRole(empUserId, "employee");
        String empKey = createKey(empUserId, "无点").key();
        ResponseEntity<String> resp = post(empKey, PREVIEW_PATH, null,
                Map.of("groupId", String.valueOf(groupId), "month", "2027-01"),
                "import.xlsx", workbook(shiftName));
        assertThat(resp.getStatusCode().value()).isEqualTo(403);
        assertThat(JsonPath.<String>read(resp.getBody(), "$.status")).isEqualTo("FORBIDDEN");
        assertThat(JsonPath.<String>read(resp.getBody(), "$.code")).isEqualTo("AI-0008");
        assertThat(jdbc.queryForObject("select count(*) from ai_audit_log where operation = "
                + "'attendance.schedule.preview' and result_status = 'FORBIDDEN'", Long.class))
                .isEqualTo(1L);
    }
}