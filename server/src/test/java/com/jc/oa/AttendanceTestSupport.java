package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.system.entity.SysUserEntity;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 考勤域集成测试夹具 (2026-11-01 排班打卡联动测试刀·阶段 B): 在人事流程夹具 (admin 会话) 之上补
 * 班次 / 考勤组 / 员工 / 账号桥接 / 补录 / 重算 / 读日结月报 / 审批助手。
 * 员工工号走 ATT- 段 (不进人事夹具的 FLOW- 清理), 名称带序号防撞 (同 JVM 一库, 类间共享)。
 * 拨钟走 OaTime.pinForTest, 每例后复位。用例编号与期望口径见 docs/归档/任务计划-排班打卡联动测试-2026-11-01.md。
 */
public abstract class AttendanceTestSupport extends PersonnelFlowTestSupport {

    protected static final String PASSWORD = "AttFlow123";
    protected static final List<Integer> MON_TO_FRI = List.of(1, 2, 3, 4, 5);
    private static final AtomicInteger SEQ = new AtomicInteger();

    @AfterEach
    void releaseClock() {
        OaTime.pinForTest(null);
    }

    protected static String uniq(String prefix) {
        return prefix + "-" + Long.toString(System.nanoTime() % 1_000_000L, 36) + SEQ.incrementAndGet();
    }

    /** 钉住「现在」(yyyy-MM-dd HH:mm:ss) */
    protected static void pin(String dateTime) {
        OaTime.pinForTest(LocalDateTime.parse(dateTime.replace(' ', 'T')));
    }

    protected static void assertOk(String resp) {
        assertThat(code(resp)).as(resp).isEqualTo("OK");
    }

    /** 写接口返回的行 id: data 为标量 id, 或 data.id / data.group.id */
    protected static long idIn(String resp) {
        Object data = JsonPath.parse(resp).read("$.data", Object.class);
        if (data instanceof Map<?, ?> map) {
            Object id = map.containsKey("id") ? map.get("id") : ((Map<?, ?>) map.get("group")).get("id");
            return Long.parseLong(String.valueOf(id));
        }
        return Long.parseLong(String.valueOf(data));
    }

    // ------------------------------------------------------------ 配置

    protected long shift(Map<String, Object> fields) {
        Map<String, Object> body = new HashMap<>(fields);
        body.put("name", uniq("ATT-SHIFT"));
        body.putIfAbsent("shiftType", 1);
        String resp = post("/api/attendance/shift/save", body);
        assertOk(resp);
        return idIn(resp);
    }

    /** 公司标准班: 上班 09:00–18:00 + 午休 12:00–13:30 (7.5h), 宽限 0 */
    protected long stdShift() {
        return shift(Map.of("workStart", "09:00", "workEnd", "18:00", "restStart", "12:00", "restEnd", "13:30",
                "graceMinutes", 0));
    }

    protected long group(long shiftId, int attendanceType, List<Integer> workdays) {
        String resp = post("/api/attendance/group/save", Map.of("name", uniq("ATT-GROUP"),
                "shiftId", String.valueOf(shiftId), "attendanceType", attendanceType,
                "workdays", workdays, "enabled", true));
        assertOk(resp);
        return idIn(resp);
    }

    /** 固定班组 (标准班, 周一至五) */
    protected long fixedGroup() {
        return group(stdShift(), 1, MON_TO_FRI);
    }

    // ------------------------------------------------------------ 人与账号

    /** 建档 + 入职 (正式, 2026-01-05) + 可选挂组, 返回员工 id */
    protected long employee(Long groupId) {
        return employeeHired(groupId, LocalDate.of(2026, 1, 5));
    }

    /** 建档 + 入职 (指定入职日, 工资考勤全链刀② G7 在职截断用例) + 可选挂组 */
    protected long employeeHired(Long groupId, LocalDate hireDate) {
        long id = onboard(uniq("ATT"), "考勤测试员", 0, hireDate);
        if (groupId != null) {
            bind(groupId, id);
        }
        return id;
    }

    /** 建档 (指定姓名, 封账点名断言用) + 入职 2026-01-05 + 可选挂组 */
    protected long employeeNamed(Long groupId, String name) {
        long id = onboard(uniq("ATT"), name, 0, LocalDate.of(2026, 1, 5));
        if (groupId != null) {
            bind(groupId, id);
        }
        return id;
    }

    protected String bind(long groupId, long empId) {
        return post("/api/attendance/member/bind",
                Map.of("groupId", String.valueOf(groupId), "employeeIds", List.of(String.valueOf(empId))));
    }

    /** 建登录账号 (approval_staff), empId 非空则桥到员工 (桥接列全仓无写接口, 见缺陷 F8), 返回会话 Cookie */
    protected String account(Long empId) {
        String username = uniq("att").replace("-", "");
        SysUserEntity user = new SysUserEntity();
        user.setUsername(username);
        user.setNickname(username);
        user.setUserType(0);
        user.setStatus(0);
        user.setPassword(passwordEncoder.encode(PASSWORD));
        user.setMustChangePassword(false);
        sysUserMapper.insert(user);
        long userId = idOf("select id from sys_user where username = '" + username + "'");
        jdbc.update("insert into sys_user_role (user_id, role_id) select ?, id from sys_role "
                + "where role_key = 'approval_staff' on conflict (user_id, role_id) do nothing", userId);
        if (empId != null) {
            jdbc.update("update hros_employee set sys_user_id = ? where id = ?", userId, empId);
        }
        ResponseEntity<String> login = rest.postForEntity("/api/auth/login",
                Map.of("username", username, "password", PASSWORD), String.class);
        assertThat(login.getBody()).contains("\"code\":\"OK\"");
        return login.getHeaders().get(HttpHeaders.SET_COOKIE).get(0).split(";", 2)[0];
    }

    protected long userIdOf(long empId) {
        return idOf("select sys_user_id from hros_employee where id = " + empId);
    }

    /** 建部门并以给定员工为负责人 (请假路由「部门负责人」), 员工随之调入 */
    protected long deptLedBy(long leaderEmpId) {
        String name = uniq("考勤测试部");
        jdbc.update("insert into hros_department (name, status, created_at, updated_at) values (?, 2, now(), now())", name);
        long deptId = idOf("select id from hros_department where name = '" + name + "'");
        jdbc.update("update hros_department set leader_emp_id = ? where id = ?", leaderEmpId, deptId);
        moveTo(leaderEmpId, deptId);
        return deptId;
    }

    protected void moveTo(long empId, long deptId) {
        jdbc.update("update hros_employee set department_id = ? where id = ?", deptId, empId);
    }

    protected String postAs(String session, String path, Object body) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.COOKIE, session);
        return rest.exchange(path, HttpMethod.POST, new HttpEntity<>(body, headers), String.class).getBody();
    }

    protected String getAs(String session, String path) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.COOKIE, session);
        return rest.exchange(path, HttpMethod.GET, new HttpEntity<>(headers), String.class).getBody();
    }

    // ------------------------------------------------------------ 打卡 / 重算 / 读

    protected void punch(long empId, int type, String at) {
        assertOk(post("/api/attendance/punch/record",
                Map.of("employeeId", String.valueOf(empId), "punchType", type, "punchedAt", at)));
    }

    /** 补录一天上下班卡 (时刻 HH:mm[:ss], null = 不打) */
    protected void day(long empId, String date, String in, String out) {
        if (in != null) {
            punch(empId, 1, date + " " + (in.length() == 5 ? in + ":00" : in));
        }
        if (out != null) {
            punch(empId, 2, date + " " + (out.length() == 5 ? out + ":00" : out));
        }
    }

    protected String recalc(long empId, String from, String to) {
        return post("/api/attendance/daily/recalc",
                Map.of("employeeId", String.valueOf(empId), "startDate", from, "endDate", to));
    }

    protected String recalcMonth(long empId, int year, int month) {
        return post("/api/attendance/monthly/recalc", Map.of("employeeId", String.valueOf(empId),
                "year", String.valueOf(year), "month", String.valueOf(month)));
    }

    protected String recalcGroup(long groupId, int year, int month) {
        return post("/api/attendance/monthly/recalc-group", Map.of("groupId", String.valueOf(groupId),
                "year", String.valueOf(year), "month", String.valueOf(month)));
    }

    protected Map<String, Object> daily(long empId, String date) {
        List<Map<String, Object>> list = rows(get("/api/attendance/dailies?size=5&employeeId=" + empId
                + "&from=" + date + "&to=" + date));
        return list.isEmpty() ? null : list.get(0);
    }

    protected Integer statusOn(long empId, String date) {
        Map<String, Object> row = daily(empId, date);
        return row == null ? null : ((Number) row.get("status")).intValue();
    }

    protected Map<String, Object> monthly(long empId, int year, int month) {
        List<Map<String, Object>> list = rows(get("/api/attendance/monthlies?size=5&employeeId=" + empId
                + "&year=" + year + "&month=" + month));
        return list.isEmpty() ? null : list.get(0);
    }

    // ------------------------------------------------------------ 审批

    /** 员工发起审批 (无路由类型由 approverUserIds 指派), 断言成功并返回单据 id */
    protected long apply(String session, Map<String, Object> fields, long approverUserId) {
        Map<String, Object> body = new HashMap<>(fields);
        body.putIfAbsent("reason", "考勤集成测试");
        body.put("approverUserIds", List.of(String.valueOf(approverUserId)));
        String resp = postAs(session, "/api/approval/form/apply", body);
        assertOk(resp);
        return Long.parseLong(dataValue(resp, "form.id"));
    }

    protected String approve(String session, long formId) {
        return postAs(session, "/api/approval/form/approve", Map.of("id", String.valueOf(formId), "comment", "同意"));
    }

    protected int formStatus(long formId) {
        return jdbc.queryForObject("select status from hros_approval_form where id = ?", Integer.class, formId);
    }

    // ------------------------------------------------------------ 工资考勤全链刀② (封账 / 调休分钟账 / 带时刻加班)

    /** 加班单 (单日 + ext.startTime/endTime HH:mm; 工资考勤全链刀② C1 带时刻; 自带事由, 可直接 postAs) */
    protected static Map<String, Object> overtimeAt(String date, String start, String end) {
        return Map.of("formType", 12, "startDate", date, "endDate", date, "reason", "考勤集成测试",
                "ext", "{\"startTime\":\"" + start + "\",\"endTime\":\"" + end + "\"}");
    }

    protected Map<String, String> ymOf(long empId, int year, int month) {
        return Map.of("employeeId", String.valueOf(empId), "year", String.valueOf(year), "month", String.valueOf(month));
    }

    /** 组×年月请求体 (V292 整组封账/解封) */
    protected Map<String, String> gmOf(long groupId, int year, int month) {
        return Map.of("groupId", String.valueOf(groupId), "year", String.valueOf(year),
                "month", String.valueOf(month));
    }

    protected String seal(long groupId, int year, int month) {
        return post("/api/attendance/monthly/seal", gmOf(groupId, year, month));
    }

    protected String unseal(long groupId, int year, int month, String remark) {
        Map<String, String> body = new HashMap<>(gmOf(groupId, year, month));
        body.put("remark", remark);
        return post("/api/attendance/monthly/unseal", body);
    }

    protected String adjust(long empId, int year, int month, String field, Object value, String remark) {
        Map<String, Object> body = new HashMap<>(ymOf(empId, year, month));
        body.put("field", field);
        body.put("value", value);
        body.put("remark", remark);
        return post("/api/attendance/monthly/adjust", body);
    }

    /** 调休余额分钟 (余额读口 leaveType=6 行 remainingMinutes; 无行 = 0) */
    protected int compMinutes(long empId) {
        return rows(get("/api/attendance/leave-balances?year=2026&employeeId=" + empId)).stream()
                .filter(r -> ((Number) r.get("leaveType")).intValue() == 6)
                .map(r -> r.get("remainingMinutes") == null ? 0 : ((Number) r.get("remainingMinutes")).intValue())
                .findFirst().orElse(0);
    }

    /** 加班转入流水 (changeType=5) 的分钟列表 */
    protected List<Integer> creditedMinutes(long empId) {
        return rows(get("/api/attendance/leave-balance-logs?year=2026&leaveType=6&employeeId=" + empId)).stream()
                .filter(r -> ((Number) r.get("changeType")).intValue() == 5)
                .map(r -> ((Number) r.get("minutes")).intValue()).toList();
    }

    protected static int num(Map<String, Object> row, String key) {
        Object v = row.get(key);
        return v == null ? 0 : ((Number) v).intValue();
    }
}
