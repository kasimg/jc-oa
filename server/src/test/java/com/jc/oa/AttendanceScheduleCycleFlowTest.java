package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.sheet.SheetTextUtils;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 排班改造刀端到端: 空≠休 (排班制无行=空、休息班显式)、周期计划休位写显式休息班、
 * App 自选班次 (source=4/打卡前置/首次打卡后锁定)、Excel 矩阵导入 (空白清空/整批校验)、
 * 保密区排班制 21~20 周期封账 (跨月月报窗口/封账锁排班/结束次日可封)。
 */
class AttendanceScheduleCycleFlowTest extends AttendanceTestSupport {

    private long restShiftId() {
        List<Long> ids = jdbc.queryForList(
                "select id from hros_att_shift where shift_type = 2 and deleted = false order by id", Long.class);
        if (!ids.isEmpty()) {
            return ids.get(0);
        }
        String resp = post("/api/attendance/shift/save", Map.of("name", "休息", "shiftType", 2));
        assertOk(resp);
        return idIn(resp);
    }

    private String usernameOf(long empId) {
        return jdbc.queryForObject("select u.username from sys_user u join hros_employee e "
                + "on e.sys_user_id = u.id where e.id = ?", String.class, empId);
    }

    private String importXlsx(String session, long groupId, String month, List<String> headers,
            List<List<String>> rows) {
        byte[] bytes = SheetTextUtils.write("排班导入", headers.toArray(String[]::new), rows,
                () -> AttendanceErrorCode.SCHEDULE_IMPORT_INVALID.of("test"));
        LinkedMultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("groupId", String.valueOf(groupId));
        form.add("month", month);
        HttpHeaders fileHeaders = new HttpHeaders();
        fileHeaders.setContentType(MediaType.APPLICATION_OCTET_STREAM);
        ByteArrayResource file = new ByteArrayResource(bytes) {
            @Override
            public String getFilename() {
                return "import.xlsx";
            }
        };
        form.add("file", new HttpEntity<>(file, fileHeaders));
        HttpHeaders headersOut = new HttpHeaders();
        headersOut.set(HttpHeaders.COOKIE, session);
        headersOut.setContentType(MediaType.MULTIPART_FORM_DATA);
        return rest.exchange("/api/attendance/schedule/import", HttpMethod.POST,
                new HttpEntity<>(form, headersOut), String.class).getBody();
    }

    @Test
    @DisplayName("SELF: 排班制空日打卡先拦 CHK-1009; 自选工作班写 source=4 可改可清; 打卡后锁定 ATT-1127")
    void selfSelectShiftAndPunchGate() {
        pin("2026-12-22 09:00:00");
        long workShift = stdShift();
        long groupId = group(workShift, 2, MON_TO_FRI);
        long emp = employee(groupId);
        String session = account(emp);
        String self = getAs(session, "/api/checkin/self");
        assertOk(self);
        assertThat(JsonPath.<Integer>read(self, "$.data.rows.attendanceType")).isEqualTo(2);
        assertThat(JsonPath.<Boolean>read(self, "$.data.rows.selfShiftEditable")).isTrue();
        assertThat(code(postAs(session, "/api/checkin/preview", Map.of()))).isEqualTo("CHK-1009");

        assertOk(postAs(session, "/api/checkin/shift/select",
                Map.of("shiftId", String.valueOf(workShift))));
        Map<String, Object> row = jdbc.queryForMap("select shift_id, source, group_id from "
                + "hros_att_schedule where employee_id = ? and work_date = date '2026-12-22' "
                + "and deleted = false", emp);
        assertThat(((Number) row.get("shift_id")).longValue()).isEqualTo(workShift);
        assertThat(((Number) row.get("source")).intValue()).isEqualTo(4);
        String self2 = getAs(session, "/api/checkin/self");
        assertThat(JsonPath.<Boolean>read(self2, "$.data.rows.selfShiftSelected")).isTrue();
        assertThat(String.valueOf((Object) JsonPath.read(self2, "$.data.rows.selfShiftId"))).isEqualTo(String.valueOf(workShift));

        assertOk(postAs(session, "/api/checkin/shift/select", Map.of("shiftId", "")));
        assertThat(jdbc.queryForObject("select count(*) from hros_att_schedule where employee_id = ? "
                + "and work_date = date '2026-12-22' and deleted = false", Integer.class, emp)).isZero();
        assertOk(postAs(session, "/api/checkin/shift/select",
                Map.of("shiftId", String.valueOf(workShift))));
        punch(emp, 1, "2026-12-22 09:00:00");
        assertThat(code(postAs(session, "/api/checkin/shift/select", Map.of("shiftId", ""))))
                .isEqualTo("ATT-1127");
    }

    @Test
    @DisplayName("PLAN: 周期计划休位铺显式休息班 (不再删行写空)")
    void planRestShiftWritesExplicitRestShift() {
        long workShift = stdShift();
        long restShift = restShiftId();
        long groupId = group(workShift, 2, MON_TO_FRI);
        long emp = employee(groupId);
        String seq = "[\"0\",\"" + workShift + "\",\"" + workShift + "\",\"0\",\"0\",\"0\",\"0\"]";
        String saved = post("/api/attendance/schedule-plan/save", Map.of("groupId",
                String.valueOf(groupId), "name", uniq("PLAN"), "shiftSeq", seq,
                "startDate", "2026-12-21", "enabled", true));
        assertOk(saved);
        long planId = idIn(saved);
        assertOk(post("/api/attendance/schedule-plan/run",
                Map.of("id", String.valueOf(planId), "weeks", 1)));
        Map<String, Object> restRow = jdbc.queryForMap("select s.shift_id, s.source from "
                + "hros_att_schedule s where s.employee_id = ? and s.work_date = date '2026-12-21' "
                + "and s.deleted = false", emp);
        assertThat(((Number) restRow.get("shift_id")).longValue()).isEqualTo(restShift);
        assertThat(((Number) restRow.get("source")).intValue()).isEqualTo(2);
    }

    @Test
    @DisplayName("IMPORT: Excel 矩阵导入覆盖并清空空白格 (source=5); 任一错误整批不写入")
    void excelImportOverwritesClearsAndRejectsBadBatch() {
        long workShift = stdShift();
        long groupId = group(workShift, 2, MON_TO_FRI);
        long emp = employee(groupId);
        account(emp);
        String username = usernameOf(emp);
        assertOk(post("/api/attendance/schedule/set", Map.of("employeeId", String.valueOf(emp),
                "startDate", "2026-12-22", "shiftId", String.valueOf(workShift))));
        String shiftName = jdbc.queryForObject("select name from hros_att_shift where id = ?",
                String.class, workShift);
        String empName = jdbc.queryForObject("select emp_name from hros_employee where id = ?",
                String.class, emp);
        String imported = importXlsx(cookie, groupId, "2027-01",
                List.of("姓名", "账号", "12/21", "12/22"),
                List.of(List.of(empName, username, shiftName, "")));
        assertOk(imported);
        assertThat(JsonPath.<Boolean>read(imported, "$.data.imported")).isTrue();
        assertThat(JsonPath.<Integer>read(imported, "$.data.filled")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(imported, "$.data.cleared")).isEqualTo(1);
        Map<String, Object> importedRow = jdbc.queryForMap("select shift_id, source from "
                + "hros_att_schedule where employee_id = ? and work_date = date '2026-12-21' "
                + "and deleted = false", emp);
        assertThat(((Number) importedRow.get("shift_id")).longValue()).isEqualTo(workShift);
        assertThat(((Number) importedRow.get("source")).intValue()).isEqualTo(5);
        assertThat(jdbc.queryForObject("select count(*) from hros_att_schedule where employee_id = ? "
                + "and work_date = date '2026-12-22' and deleted = false", Integer.class, emp)).isZero();
        String bad = importXlsx(cookie, groupId, "2027-01",
                List.of("姓名", "账号", "12/21"),
                List.of(List.of(empName, username, "不存在的班次")));
        assertOk(bad);
        assertThat(JsonPath.<Boolean>read(bad, "$.data.imported")).isFalse();
        assertThat(jdbc.queryForObject("select count(*) from hros_att_schedule where employee_id = ? "
                + "and work_date = date '2026-12-21' and shift_id = ? and deleted = false",
                Integer.class, emp, workShift)).isEqualTo(1);
    }

    @Test
    @DisplayName("EXPORT: 保密区排班制组月报 xlsx 网格按 21~20 周期日期轴导出 (M/D 表头)")
    void confidentialScheduledExportGridUsesCycleDates() throws Exception {
        pin("2026-12-22 09:00:00");
        long confDept = idOf("select id from hros_department where deleted = false "
                + "and name = '镇江保密区' order by id limit 1");
        long workShift = stdShift();
        long groupId = group(workShift, 2, MON_TO_FRI);
        long emp = employee(null);
        moveTo(emp, confDept);
        assertOk(bind(groupId, emp));
        assertOk(post("/api/attendance/schedule/set", Map.of("employeeId", String.valueOf(emp),
                "startDate", "2026-12-22", "shiftId", String.valueOf(workShift))));
        day(emp, "2026-12-22", "09:00", "18:00");
        assertOk(recalc(emp, "2026-12-22", "2026-12-22"));
        assertOk(recalcGroup(groupId, 2027, 1));
        String resp = post("/api/attendance/monthly/export", Map.of("year", "2027", "month", "1",
                "groupId", String.valueOf(groupId)));
        assertOk(resp);
        String url = dataValue(resp, "url");
        String rel = URLDecoder.decode(url.substring(url.indexOf("path=") + 5),
                StandardCharsets.UTF_8);
        Path file = Paths.get("target/test-uploads").resolve(rel);
        try (XSSFWorkbook wb = new XSSFWorkbook(Files.newInputStream(file))) {
            var sheet = wb.getSheetAt(0);
            assertThat(sheet.getSheetName()).isEqualTo("1月");
            assertThat(sheet.getRow(0).getCell(0).getStringCellValue()).contains("2026-12-21~2027-01-20");
            assertThat(sheet.getRow(3).getCell(3).getStringCellValue()).isEqualTo("12/21");
            assertThat(sheet.getRow(3).getCell(3 + 30).getStringCellValue()).isEqualTo("1/20");
            assertThat(sheet.getRow(2).getCell(3 + 31).getStringCellValue()).isEqualTo("出勤");
            assertThat(sheet.getRow(4).getCell(3 + 1).getStringCellValue()).isEqualTo("√");
        }
    }

    @Test
    @DisplayName("保密区排班制组: 21~20 周期月报/封账, 结束次日起可封, 封账锁全排班写入; 管理区薪资配置拒绝")
    void confidentialScheduledCycleAndScheduleLock() {
        pin("2026-12-22 09:00:00");
        long confDept = idOf("select id from hros_department where deleted = false "
                + "and name = '镇江保密区' order by id limit 1");
        long workShift = stdShift();
        long groupId = group(workShift, 2, MON_TO_FRI);
        long emp = employee(null);
        moveTo(emp, confDept);
        assertOk(bind(groupId, emp));
        assertOk(post("/api/attendance/schedule/set", Map.of("employeeId", String.valueOf(emp),
                "startDate", "2026-12-22", "shiftId", String.valueOf(workShift))));
        day(emp, "2026-12-22", "09:00", "18:00");
        assertOk(recalc(emp, "2026-12-22", "2026-12-22"));
        assertOk(recalcGroup(groupId, 2027, 1));
        Map<String, Object> monthly = jdbc.queryForMap("select stat_year, stat_month, should_days "
                + "from hros_att_monthly where employee_id = ? and stat_year = 2027 and "
                + "stat_month = 1 and deleted = false", emp);
        assertThat(((Number) monthly.get("should_days")).intValue()).isEqualTo(1);
        assertOk(post("/api/attendance/monthly/confirm", Map.of("employeeId", String.valueOf(emp),
                "year", "2027", "month", "1")));
        assertThat(code(post("/api/attendance/monthly/seal", Map.of("groupId", String.valueOf(groupId),
                "year", "2027", "month", "1")))).isEqualTo("ATT-1094");
        pin("2027-01-21 09:00:00");
        assertOk(post("/api/attendance/monthly/seal", Map.of("groupId", String.valueOf(groupId),
                "year", "2027", "month", "1")));
        assertThat(code(post("/api/attendance/schedule/set", Map.of("employeeId", String.valueOf(emp),
                "startDate", "2027-01-15", "shiftId", String.valueOf(workShift)))))
                .isEqualTo("ATT-1125");
        long normalShift = stdShift();
        long normalGroup = group(normalShift, 2, MON_TO_FRI);
        employee(normalGroup);
        assertThat(code(post("/api/payroll/group/save", Map.of("attendanceGroupId",
                String.valueOf(normalGroup), "payDay", 15, "templateId", "1"))))
                .isEqualTo("SAL-1145");
    }
}
