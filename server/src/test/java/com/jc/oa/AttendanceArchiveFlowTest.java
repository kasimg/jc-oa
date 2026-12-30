package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import com.jc.oa.common.base.OaTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * V292 整组封账验收 (方案 v2 第二刀): 封账锁全员写动作、组封账态读面/nextActions、人事改判、
 * 调休清零折钱 (pay_settled_at 幂等)、只封已结束月、封账前置缺月报点名、xlsx 导出两页。
 */
class AttendanceArchiveFlowTest extends AttendanceTestSupport {

    private long approverUserId;
    private String approverSession;
    private long deptId;
    private long groupId;

    @BeforeEach
    void approverAndDept() {
        long approverEmp = employee(null);
        approverSession = account(approverEmp);
        approverUserId = userIdOf(approverEmp);
        deptId = deptLedBy(approverEmp);
    }

    /** 一个有 8 月日结与月报的员工 (8/3 正常一天), groupId = 该员工所在固定组 */
    private long withAugustMonthly() {
        groupId = fixedGroup();
        long emp = employee(groupId);
        day(emp, "2026-08-03", "09:00", "18:00");
        assertOk(recalc(emp, "2026-08-03", "2026-08-03"));
        assertOk(recalcMonth(emp, 2026, 8));
        return emp;
    }

    private void confirmMonth(long empId, int year, int month) {
        assertOk(post("/api/attendance/monthly/confirm", ymOf(empId, year, month)));
    }

    private void sealAugust(long empId) {
        confirmMonth(empId, 2026, 8);
        pin("2026-09-01 09:00:00");
        assertOk(seal(groupId, 2026, 8));
    }

    @Test
    @DisplayName("MR08 整组封账后: 补录打卡 / 重算日结 / 重算月报 全拒 ATT-1082; 解封后放行")
    void sealLocksDailyAndMonthly() {
        long emp = withAugustMonthly();
        pin("2026-09-01 09:00:00");
        confirmMonth(emp, 2026, 8);
        assertOk(seal(groupId, 2026, 8));
        assertThat(code(post("/api/attendance/punch/record", Map.of("employeeId", String.valueOf(emp),
                "punchType", 1, "punchedAt", "2026-08-04 09:00:00")))).isEqualTo("ATT-1082");
        assertThat(code(recalc(emp, "2026-08-03", "2026-08-03"))).isEqualTo("ATT-1082");
        assertThat(code(recalcMonth(emp, 2026, 8))).isEqualTo("ATT-1082");
        assertOk(unseal(groupId, 2026, 8, "补卡改判"));
        assertOk(recalc(emp, "2026-08-03", "2026-08-03"));
        assertOk(recalcMonth(emp, 2026, 8));
    }

    @Test
    @DisplayName("MR09 组封账读面: 行视图 sealed/sealedAt 与 nextActions (未封账四键含 confirm / 已封账仅 detail)")
    void groupSealStateReadSurface() {
        long emp = withAugustMonthly();
        Map<String, Object> draft = monthly(emp, 2026, 8);
        assertThat(JsonPath.parse(draft).read("$.sealed", Boolean.class)).isFalse();
        assertThat(JsonPath.parse(draft).read("$.nextActions", List.class))
                .containsExactly("detail", "recalc", "adjust", "confirm");
        pin("2026-09-01 09:00:00");
        confirmMonth(emp, 2026, 8);
        assertThat(JsonPath.parse(monthly(emp, 2026, 8)).read("$.nextActions", List.class))
                .containsExactly("detail", "recalc", "adjust");
        assertOk(seal(groupId, 2026, 8));
        Map<String, Object> sealed = monthly(emp, 2026, 8);
        assertThat(JsonPath.parse(sealed).read("$.sealed", Boolean.class)).isTrue();
        assertThat(String.valueOf(sealed.get("sealedAt"))).isNotEmpty();
        assertThat(JsonPath.parse(sealed).read("$.nextActions", List.class))
                .containsExactly("detail");
        Map<String, Object> confirmRow = rows(get("/api/attendance/monthly/confirms?year=2026&month=8"))
                .stream().filter(r -> String.valueOf(r.get("employeeId")).equals(String.valueOf(emp)))
                .findFirst().orElseThrow();
        assertThat(JsonPath.parse(confirmRow).read("$.sealed", Boolean.class)).isTrue();
        assertThat(code(recalcMonth(emp, 2026, 8))).isEqualTo("ATT-1082");
    }

    @Test
    @DisplayName("MR10 人事改判: 草稿态改 lateCount 并留痕; 理由缺 ATT-1086; 非法列 ATT-1085; 封账月拒 ATT-1082")
    void hrAdjustWithAuditTrail() {
        long emp = withAugustMonthly();
        assertThat(code(adjust(emp, 2026, 8, "lateCount", 2, ""))).isNotEqualTo("OK");
        assertThat(code(adjust(emp, 2026, 8, "confirmStatus", 1, "改判"))).isEqualTo("ATT-1085");
        assertOk(adjust(emp, 2026, 8, "lateCount", 2, "人事复核: 两次迟到有误计"));
        assertThat(num(monthly(emp, 2026, 8), "lateCount")).isEqualTo(2);
        List<Map<String, Object>> logs = jdbc.queryForList(
                "select action, field, old_value, new_value, remark from hros_att_monthly_adjust_log "
                        + "where employee_id = ? order by id", emp);
        assertThat(logs).hasSize(1);
        assertThat(logs.get(0).get("action")).isEqualTo(4);
        assertThat(logs.get(0).get("field")).isEqualTo("lateCount");
        assertThat(logs.get(0).get("old_value")).isEqualTo("0");
        assertThat(logs.get(0).get("new_value")).isEqualTo("2");
        sealAugust(emp);
        assertThat(code(adjust(emp, 2026, 8, "lateCount", 1, "再改"))).isEqualTo("ATT-1082");
    }

    @Test
    @DisplayName("V332 改判实出勤: 22.5 落库留痕去尾零; 负数/超 3 位小数/非实出勤小数拒 ATT-1087")
    void hrAdjustAttendDaysFraction() {
        long emp = withAugustMonthly();
        assertThat(code(adjust(emp, 2026, 8, "attendDays", new BigDecimal("-0.5"), "负数")))
                .isEqualTo("ATT-1087");
        assertThat(code(adjust(emp, 2026, 8, "attendDays", new BigDecimal("1.2345"), "超精度")))
                .isEqualTo("ATT-1087");
        assertThat(code(adjust(emp, 2026, 8, "lateCount", new BigDecimal("1.5"), "计数列小数")))
                .isEqualTo("ATT-1087");
        assertOk(adjust(emp, 2026, 8, "attendDays", new BigDecimal("22.5"), "半天假补记半天出勤"));
        Map<String, Object> m = monthly(emp, 2026, 8);
        assertThat(new BigDecimal(String.valueOf(m.get("attendDays")))).isEqualByComparingTo("22.5");
        List<Map<String, Object>> logs = jdbc.queryForList(
                "select field, old_value, new_value from hros_att_monthly_adjust_log "
                        + "where employee_id = ? order by id", emp);
        assertThat(logs).hasSize(1);
        assertThat(logs.get(0).get("field")).isEqualTo("attendDays");
        assertThat(logs.get(0).get("old_value")).isEqualTo("1");
        assertThat(logs.get(0).get("new_value")).isEqualTo("22.5");
    }

    @Test
    @DisplayName("OT11 整组封账: 调休余额 120 min 清零折钱; 解封后确认态保留, 重封账不重复折钱")
    void sealClearsCompensatoryIntoPayMinutes() {
        long emp = employee(fixedGroup());
        groupId = employeeGroupOf(emp);
        moveTo(emp, deptId);
        String session = account(emp);
        pin("2026-08-03 10:00:00");
        long form = apply(session, overtimeAt("2026-08-04", "18:00", "20:00"), approverUserId);
        pin("2026-08-05 09:00:00");
        day(emp, "2026-08-04", "09:00", "20:00");
        assertOk(approve(approverSession, form));
        assertThat(compMinutes(emp)).isEqualTo(120);
        assertOk(recalcMonth(emp, 2026, 8));
        assertThat(num(monthly(emp, 2026, 8), "overtimeMinutes")).isEqualTo(120);
        pin("2026-09-01 09:00:00");
        confirmMonth(emp, 2026, 8);
        assertOk(seal(groupId, 2026, 8));
        assertThat(num(monthly(emp, 2026, 8), "overtimePayMinutes")).isEqualTo(120);
        assertThat(compMinutes(emp)).isEqualTo(0);
        assertThat(rows(get("/api/attendance/leave-balance-logs?year=2026&leaveType=6&employeeId=" + emp)))
                .extracting(r -> ((Number) r.get("changeType")).intValue()).contains(7);
        // 解封: 确认状态保留 (D13); 新入账 60 min → 重算重确认后重封账: 折钱列不变, 新余额不再清零
        assertOk(unseal(groupId, 2026, 8, "复核"));
        assertThat(num(monthly(emp, 2026, 8), "confirmStatus")).isEqualTo(1);
        pin("2026-08-10 10:00:00");
        long form2 = apply(session, overtimeAt("2026-08-11", "18:00", "19:00"), approverUserId);
        pin("2026-08-12 09:00:00");
        day(emp, "2026-08-11", "09:00", "19:00");
        assertOk(approve(approverSession, form2));
        assertThat(compMinutes(emp)).isEqualTo(60);
        assertOk(recalcMonth(emp, 2026, 8));
        pin("2026-09-02 09:00:00");
        confirmMonth(emp, 2026, 8);
        assertOk(seal(groupId, 2026, 8));
        assertThat(num(monthly(emp, 2026, 8), "overtimePayMinutes")).isEqualTo(120);
        assertThat(compMinutes(emp)).isEqualTo(60);
    }

    @Test
    @DisplayName("E3-V222 封账闸: 当月/未来月拒 ATT-1094; 在册成员缺月报行封账拒 ATT-1108 (不再静默重算)")
    void sealMonthGateAndMissingMonthly() {
        long currentGroup = fixedGroup();
        YearMonth current = YearMonth.from(OaTime.today());
        assertThat(code(seal(currentGroup, current.getYear(), current.getMonthValue())))
                .isEqualTo("ATT-1094");
        assertThat(code(seal(currentGroup, current.getYear() + 1, 1))).isEqualTo("ATT-1094");
        // 再造一例: 有卡但未重算月报 → 封账前置点名缺月报 (先重算+确认再封)
        long lazyGroup = fixedGroup();
        long lazy = employee(lazyGroup);
        pin("2026-08-03 09:10:00");
        day(lazy, "2026-07-01", "09:10", "18:00");
        assertThat(code(seal(lazyGroup, 2026, 7))).isEqualTo("ATT-1108");
        assertOk(recalcGroup(lazyGroup, 2026, 7));
        confirmMonth(lazy, 2026, 7);
        pin("2026-08-03 09:10:00");
        assertOk(seal(lazyGroup, 2026, 7));
        Map<String, Object> m = monthly(lazy, 2026, 7);
        assertThat(num(m, "lateCount")).isEqualTo(1);
        assertThat(num(m, "lateMinutes")).isEqualTo(10);
    }

    @Test
    @DisplayName("E4 导出 xlsx: 两页 (N月 网格 + 年假统计), 下载路径受控形状")
    void exportXlsxTwoSheets() throws Exception {
        long emp = withAugustMonthly();
        String resp = post("/api/attendance/monthly/export", Map.of("year", "2026", "month", "8",
                "employeeId", String.valueOf(emp)));
        assertOk(resp);
        String url = dataValue(resp, "url");
        assertThat(url).contains("attendance-export").endsWith(".xlsx");
        String rel = URLDecoder.decode(url.substring(url.indexOf("path=") + 5), StandardCharsets.UTF_8);
        Path file = Paths.get(uploadDir()).resolve(rel);
        assertThat(file).exists();
        try (XSSFWorkbook wb = new XSSFWorkbook(Files.newInputStream(file))) {
            assertThat(wb.getNumberOfSheets()).isEqualTo(2);
            assertThat(wb.getSheetAt(0).getSheetName()).isEqualTo("8月");
            assertThat(wb.getSheetAt(1).getSheetName()).isEqualTo("年假统计");
            assertThat(wb.getSheetAt(0).getRow(0).getCell(0).getStringCellValue()).isEqualTo("2026年08月考勤加班统计表");
            assertThat(wb.getSheetAt(0).getRow(2).getCell(3 + 31).getStringCellValue()).isEqualTo("出勤");
            assertThat(wb.getSheetAt(0).getRow(4).getCell(3 + 2).getStringCellValue()).isEqualTo("√");
        }
    }

    /** 员工当前所在考勤组 id (OT11 造数先建员工后取组) */
    private long employeeGroupOf(long empId) {
        return idOf("select group_id from hros_att_group_member where employee_id = " + empId
                + " and deleted = false");
    }

    /** 上传根目录 (OaIntegrationTest 钉 oa.upload-dir=target/test-uploads) */
    private static String uploadDir() {
        return "target/test-uploads";
    }
}