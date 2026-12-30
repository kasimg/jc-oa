package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.OaTime;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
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
 * 员工工龄/司龄集成测试 (计划 §3.1): 司龄按入职日、工龄按工作经历最早开始日 (忽略空/未来,
 * 无经历回退 first_work_date)、手改冻结/恢复自动、缺省键不误清、离职定格离职日、无权限 403。
 * 基准日钉 2026-12-23 (OaTime.pinForTest, 例后复位)。
 */
class PersonnelAgeFlowTest extends PersonnelFlowTestSupport {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 23);

    @BeforeEach
    void pinToday() {
        OaTime.pinForTest(LocalDateTime.of(2026, 12, 23, 12, 0));
    }

    @AfterEach
    void resetToday() {
        OaTime.pinForTest(null);
    }

    @Test
    @DisplayName("✓1~✓6: 司龄按入职日三档; 工龄取工作经历最早开始日, 无经历回退参加工作时间")
    void autoAgesSourcesAndFallbackPriority() {
        long id = onboard("FLOW-AGE-A1", "工龄自动甲", 0, LocalDate.of(2026, 12, 3));
        Map<String, Object> ages = agesOf(id);
        assertThat(ages.get("workAge")).isEqualTo("20天");
        assertThat(ages.get("workAgeAuto")).isEqualTo("20天");
        assertThat(ages.get("workAgeManual")).isEqualTo(false);
        assertThat(ages.get("serviceAge")).isEqualTo("");
        assertThat(ages.get("serviceAgeManual")).isEqualTo(false);

        saveWorkExp(id, "前公司一", "2025-12-23");
        saveWorkExp(id, "前公司二", "2024-12-23");
        saveWorkExp(id, "前公司无起始日", null);
        ages = agesOf(id);
        assertThat(ages.get("serviceAgeAuto")).isEqualTo("2年");
        assertThat(ages.get("serviceAge")).isEqualTo("2年");

        long fallbackId = onboard("FLOW-AGE-B1", "工龄回退乙", 0, LocalDate.of(2025, 12, 23));
        putUpdate(Map.of("id", String.valueOf(fallbackId), "first_work_date", "2024-12-23"));
        ages = agesOf(fallbackId);
        assertThat(ages.get("workAge")).isEqualTo("1年");
        assertThat(ages.get("serviceAgeAuto")).isEqualTo("2年");
        // 有工作经历后优先用最早开始日 (2025-12-23 → 1年), 不回退 first_work_date
        saveWorkExp(fallbackId, "前公司丙", "2025-12-23");
        assertThat(agesOf(fallbackId).get("serviceAgeAuto")).isEqualTo("1年");

        long futureId = onboard("FLOW-AGE-C1", "工龄未来丙", 0, LocalDate.of(2025, 12, 23));
        saveWorkExp(futureId, "未来公司", "2027-01-01");
        ages = agesOf(futureId);
        assertThat(ages.get("serviceAgeAuto")).isEqualTo("");
        assertThat(ages.get("serviceAge")).isEqualTo("");
    }

    @Test
    @DisplayName("✓7/✓8/✓10: 手改冻结, 来源变更不覆盖自动值字段, 空串清覆写, 缺省键不误清")
    void manualOverrideFreezesAndClears() {
        long id = onboard("FLOW-AGE-M1", "工龄手改男", 0, LocalDate.of(2026, 12, 3));
        saveWorkExp(id, "前公司甲", "2025-12-23");
        saveAge(id, "工龄手改男", Map.of("workAge", "3年6个月", "serviceAge", "8年"));
        Map<String, Object> ages = agesOf(id);
        assertThat(ages.get("workAge")).isEqualTo("3年6个月");
        assertThat(ages.get("serviceAge")).isEqualTo("8年");
        assertThat(ages.get("workAgeManual")).isEqualTo(true);
        assertThat(ages.get("serviceAgeManual")).isEqualTo(true);
        assertThat(ages.get("workAgeAuto")).isEqualTo("20天");
        assertThat(ages.get("serviceAgeAuto")).isEqualTo("1年");

        // 改入职日期: 自动值刷新, 手改展示值冻结
        saveAge(id, "工龄手改男", Map.of("hireDate", "2025-12-23"));
        ages = agesOf(id);
        assertThat(ages.get("workAge")).isEqualTo("3年6个月");
        assertThat(ages.get("workAgeAuto")).isEqualTo("1年");
        assertThat(ages.get("serviceAge")).isEqualTo("8年");

        // 只清司龄: 传空串; 工龄键缺省 = 不动
        saveAge(id, "工龄手改男", Map.of("workAge", ""));
        ages = agesOf(id);
        assertThat(ages.get("workAge")).isEqualTo("1年");
        assertThat(ages.get("workAgeManual")).isEqualTo(false);
        assertThat(ages.get("serviceAge")).isEqualTo("8年");
        assertThat(ages.get("serviceAgeManual")).isEqualTo(true);

        // 清工龄
        saveAge(id, "工龄手改男", Map.of("serviceAge", ""));
        ages = agesOf(id);
        assertThat(ages.get("serviceAge")).isEqualTo("1年");
        assertThat(ages.get("serviceAgeManual")).isEqualTo(false);
    }

    @Test
    @DisplayName("✓9: 已离职员工司龄定格到最近一张已确认离职单 leave_date")
    void leftEmployeeFreezesAtLeaveDate() {
        long id = onboard("FLOW-AGE-L1", "工龄离职丁", 0, LocalDate.of(2025, 12, 1));
        String applied = post("/api/personnel/leave/apply", Map.of(
                "employeeId", String.valueOf(id), "leaveType", 4, "leaveReason", 19,
                "leaveDate", "2025-12-20"));
        assertThat(code(applied)).isEqualTo("OK");
        long slipId = Long.parseLong(dataValue(applied, "id"));
        assertThat(code(post("/api/personnel/leave/confirm",
                Map.of("id", String.valueOf(slipId))))).isEqualTo("OK");
        assertThat(workStatusOf(id)).isEqualTo(4);

        Map<String, Object> ages = agesOf(id);
        assertThat(ages.get("workAge")).isEqualTo("19天");
        assertThat(ages.get("workAgeAuto")).isEqualTo("19天");
    }

    @Test
    @DisplayName("✗1/✗2: 无 personnel.employee.edit 的账号 403; 手改值超 50 字校验拒")
    void permissionAndLengthGates() {
        long id = onboard("FLOW-AGE-P1", "工龄越权戊", 0, LocalDate.of(2025, 12, 23));
        Long bizId = ensureUser("age_biz", "工龄无点账号", "AgeBiz123");
        jdbc.update("delete from sys_user_role where user_id = ?", bizId);
        jdbc.update("""
                insert into sys_user_role (user_id, role_id)
                select ?, r.id from sys_role r where r.role_key = 'business'
                """, bizId);
        String bizCookie = loginSession("age_biz", "AgeBiz123");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", String.valueOf(id));
        body.put("empName", "工龄越权戊");
        body.put("sex", 1);
        body.put("workAge", "99年");
        ResponseEntity<String> denied = rest.exchange("/api/personnel/employee/save",
                HttpMethod.POST, new HttpEntity<>(body, cookieHeader(bizCookie)), String.class);
        assertThat(denied.getStatusCode().value()).isEqualTo(403);
        assertThat(denied.getBody()).contains("AUTH-403");
        assertThat(agesOf(id).get("workAgeManual")).isEqualTo(false);

        Map<String, Object> tooLong = new LinkedHashMap<>(body);
        tooLong.remove("workAge");
        tooLong.put("workAge", "年".repeat(51));
        String rejected = post("/api/personnel/employee/save", tooLong);
        assertThat(code(rejected)).isEqualTo("COMMON-0001");
        assertThat(agesOf(id).get("workAgeManual")).isEqualTo(false);
    }

    // ---- 夹具 ----

    @SuppressWarnings("unchecked")
    private Map<String, Object> agesOf(long employeeId) {
        String json = get("/api/personnel/employee/full-detail?id=" + employeeId);
        assertThat(code(json)).isEqualTo("OK");
        Map<String, Object> row = JsonPath.parse(json).read("$.data.rows", Map.class);
        return (Map<String, Object>) row.get("ages");
    }

    private void saveWorkExp(long employeeId, String companyName, String startDate) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("employeeId", String.valueOf(employeeId));
        body.put("companyName", companyName);
        if (startDate != null) {
            body.put("startDate", startDate);
        }
        assertThat(code(post("/api/personnel/employee/work-exp/save", body))).isEqualTo("OK");
    }

    private void saveAge(long employeeId, String name, Map<String, Object> extra) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", String.valueOf(employeeId));
        body.put("empName", name);
        body.put("sex", 1);
        body.putAll(extra);
        assertThat(code(post("/api/personnel/employee/save", body))).isEqualTo("OK");
    }

    private void putUpdate(Map<String, Object> body) {
        ResponseEntity<String> resp = rest.exchange("/api/personnel/employee/update",
                HttpMethod.PUT, new HttpEntity<>(body, cookieHeader(cookie)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        assertThat(code(resp.getBody())).isEqualTo("OK");
    }
}