package com.jc.oa;

import com.jc.oa.hros.attendance.service.AttendanceLeaveAutoGrantRunner;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 请假流程发起 × 在途假期 × 额度扣减 (表单回写策略化刀·用户测试要求②; 刀B 2026-11-06 翻案):
 * 额度种 (年假/调休) 发起闸计**在途占用** —— 同假种审批中 (status=1) 单逐笔按统一精算口折算,
 * 可用 = 流水余额 − 在途, 第二笔发起即拒 APR-1105 (驳回/撤销单 3/4 即释放, 不占);
 * 回写口 ATT-1071/1083 兜底只余并发窗口可达 (两笔预检同刻通过) —— 用 mapper 直插模拟
 * 赢得窗口的第二单, 钉「后批回写撞不透支整单回滚留审批中」不变;
 * 资格闸「仅一笔/月度上限」显式含在途 (婚 APR-1112 / 产检 APR-1121)。
 */
class AttendanceLeaveInflightFlowTest extends AttendanceLeaveFormTestSupport {

    @Autowired
    private AttendanceLeaveAutoGrantRunner runner;

    private String leaderSession;
    private long leaderEmp;
    private long deptId;

    @BeforeEach
    void leaderAndDept() {
        leaderEmp = employee(null);
        leaderSession = account(leaderEmp);
        deptId = deptLedBy(leaderEmp);
    }

    private record Who(long emp, String session) {
    }

    private Who applicant(LocalDate hireDate) {
        long emp = employeeHired(fixedGroup(), hireDate);
        moveTo(emp, deptId);
        return new Who(emp, account(emp));
    }

    /** 年假流水合计 (发放-扣减) */
    private BigDecimal annualDays(long empId) {
        return jdbc.queryForObject(
                "select coalesce(sum(days), 0) from hros_leave_balance_log "
                        + "where deleted = false and employee_id = ? and leave_type = 5 and stat_year = 2026",
                BigDecimal.class, empId);
    }

    /** 调休分钟流水合计 (Σminutes 带符号; 基类 compMinutes 是余额读数, 在途断言要流水面) */
    private BigDecimal compLogMinutes(long empId) {
        return jdbc.queryForObject(
                "select coalesce(sum(minutes), 0) from hros_leave_balance_log "
                        + "where deleted = false and employee_id = ? and leave_type = 6",
                BigDecimal.class, empId);
    }

    /** 发起请假 (带 ext/附件), 返回响应原文 */
    private String apply(Who who, int leaveType, String from, String to, String ext,
            List<Map<String, Object>> attachments) {
        Map<String, Object> body = new HashMap<>();
        body.put("formType", 9);
        body.put("reason", "在途额度集成测试");
        body.put("leaveType", leaveType);
        body.put("startDate", from);
        body.put("endDate", to);
        if (ext != null) {
            body.put("ext", ext);
        }
        body.put("attachments", attachments == null ? List.of() : attachments);
        body.put("approverUserIds", List.of());
        return postAs(who.session(), "/api/approval/form/apply", body);
    }

    private long latestFormId(Who who) {
        return jdbc.queryForObject("select id from hros_approval_form where applicant_user_id = ? "
                + "and deleted = false order by id desc limit 1", Long.class, userIdOf(who.emp()));
    }

    /** 真上传一件附件 → 附件元数据 (须先以目标员工会话为 {@code cookie}) */
    private Map<String, Object> uploadCert(String fileName) {
        HttpHeaders part = new HttpHeaders();
        part.setContentType(MediaType.APPLICATION_OCTET_STREAM);
        MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("file", new HttpEntity<>(
                new ByteArrayResource("在途测试附件内容".getBytes(StandardCharsets.UTF_8)) {
                    @Override
                    public String getFilename() {
                        return fileName;
                    }
                }, part));
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        ResponseEntity<String> up = rest.exchange("/api/file/upload-approval", HttpMethod.POST,
                new HttpEntity<>(form, cookieHeader(cookie)), String.class);
        assertOk(up.getBody());
        return Map.of("name", dataValue(up.getBody(), "name"), "path", dataValue(up.getBody(), "path"));
    }

    private List<String> topOfficerSessions() {
        return List.of("seed_apr01", "seed_apr02", "seed_apr03").stream().map(name -> {
            var login = rest.postForEntity("/api/auth/login",
                    Map.of("username", name, "password", "Approve2026"), String.class);
            assertThat(login.getBody()).contains("\"code\":\"OK\"");
            return login.getHeaders().getFirst("Set-Cookie");
        }).toList();
    }

    @Test
    @DisplayName("年假在途: 第二笔发起即拒 APR-1105 (可用 = 余额 − 在途 3), 驳回后释放可再发")
    void annualInflightBlocksAtLaunch() {
        Who who = applicant(LocalDate.of(2023, 6, 15));
        runner.grantYear(2026);
        assertThat(annualDays(who.emp())).isEqualByComparingTo("5");
        assertOk(apply(who, 5, "2026-07-01", "2026-07-03", null, null));
        String balance = getAs(who.session(), "/api/attendance/self/leave-balance");
        assertThat(dataValue(balance, "inflight[0].leaveType")).isEqualTo("5");
        assertThat(new BigDecimal(dataValue(balance, "inflight[0].days"))).isEqualByComparingTo("3");
        assertThat(code(apply(who, 5, "2026-07-08", "2026-07-10", null, null)))
                .isEqualTo("APR-1105");
        // 驳回第一笔 → 在途释放 → 同区间可再发并正常扣减
        long first = latestFormId(who);
        assertOk(postAs(leaderSession, "/api/approval/form/reject", Map.of("id",
                String.valueOf(first), "comment", "驳回释放在途")));
        assertOk(apply(who, 5, "2026-07-08", "2026-07-10", null, null));
        long second = latestFormId(who);
        assertOk(approve(leaderSession, second));
        assertThat(annualDays(who.emp())).isEqualByComparingTo("2");
        // 已批单扣过流水不再算在途: 余 2 还能再请 2 天, 第 3 天才超
        assertThat(code(apply(who, 5, "2026-07-13", "2026-07-15", null, null))).isEqualTo("APR-1105");
        assertOk(apply(who, 5, "2026-07-13", "2026-07-14", null, null));
    }

    @Test
    @DisplayName("年假并发窗口: 直插第二单 (预检同刻通过) → 先批扣 3 → 后批回写撞 ATT-1071 留在审批中")
    void annualInflightFailsAtFinal() {
        Who who = applicant(LocalDate.of(2023, 6, 15));
        runner.grantYear(2026);
        assertOk(apply(who, 5, "2026-07-01", "2026-07-03", null, null));
        long first = latestFormId(who);
        long race = insertLeaveForm(who.emp(), userIdOf(leaderEmp), 5, "2026-07-08", "2026-07-10");
        assertOk(approve(leaderSession, first));
        assertThat(annualDays(who.emp())).isEqualByComparingTo("2");
        assertThat(code(approve(leaderSession, race))).isEqualTo("ATT-1071");
        assertEquals(1, formStatus(race));
        assertThat(annualDays(who.emp())).isEqualByComparingTo("2");
    }

    @Test
    @DisplayName("调休在途: 第二笔发起即拒 APR-1105 (可用 = 450 − 在途 450 = 0)")
    void compensatoryInflightBlocksAtLaunch() {
        Who who = applicant(LocalDate.of(2024, 5, 1));
        assertOk(post("/api/attendance/leave-balance/adjust", Map.of("employeeId",
                String.valueOf(who.emp()), "leaveType", 6, "statYear", 2026, "action", 1,
                "days", 1, "remark", "在途测试调休")));
        assertOk(apply(who, 6, "2026-07-01", "2026-07-01", null, null));
        assertThat(code(apply(who, 6, "2026-07-08", "2026-07-08", null, null)))
                .isEqualTo("APR-1105");
        assertThat(compLogMinutes(who.emp())).isEqualByComparingTo("450");
    }

    @Test
    @DisplayName("调休并发窗口: 直插第二单 → 先批扣 450min → 后批回写撞 ATT-1083 留在审批中")
    void compensatoryInflightFailsAtFinal() {
        Who who = applicant(LocalDate.of(2024, 5, 1));
        assertOk(post("/api/attendance/leave-balance/adjust", Map.of("employeeId",
                String.valueOf(who.emp()), "leaveType", 6, "statYear", 2026, "action", 1,
                "days", 1, "remark", "在途测试调休")));
        assertOk(apply(who, 6, "2026-07-01", "2026-07-01", null, null));
        long first = latestFormId(who);
        long race = insertLeaveForm(who.emp(), userIdOf(leaderEmp), 6, "2026-07-08", "2026-07-08");
        assertThat(compLogMinutes(who.emp())).isEqualByComparingTo("450");
        assertOk(approve(leaderSession, first));
        assertThat(compLogMinutes(who.emp())).isEqualByComparingTo("0");
        assertThat(code(approve(leaderSession, race))).isEqualTo("ATT-1083");
        assertEquals(1, formStatus(race));
        assertThat(compLogMinutes(who.emp())).isEqualByComparingTo("0");
    }

    @Test
    @DisplayName("产检假在途: 月度上限含在途 —— 第一笔未批, 第二笔同月发起即拒 APR-1121")
    void prenatalInflightCountsTowardMonthlyCap() {
        Who who = applicant(LocalDate.of(2024, 3, 1));
        Map<String, Object> cert = uploadCert("产检记录.jpg");
        assertOk(apply(who, 13, "2026-07-01", "2026-07-01", null, List.of(cert)));
        assertThat(code(apply(who, 13, "2026-07-08", "2026-07-08", null, List.of(cert))))
                .isEqualTo("APR-1121");
    }

    @Test
    @DisplayName("婚假在途: 仅一笔闸含在途 —— 第一笔未批, 第二笔发起即拒 APR-1112")
    void marriageInflightCountsAsOne() {
        Who who = applicant(LocalDate.of(2024, 3, 1));
        Map<String, Object> cert = uploadCert("结婚证.jpg");
        String ext = "{\"marriageDate\":\"2026-02-01\"}";
        assertOk(apply(who, 3, "2026-07-01", "2026-07-03", ext, List.of(cert)));
        assertThat(code(apply(who, 3, "2026-08-03", "2026-08-05", ext, List.of(cert))))
                .isEqualTo("APR-1112");
    }

    @Test
    @DisplayName("驳回与撤销不占额度: 驳回单 (3)/撤销单 (4) 后同额度可再发起并正常扣减")
    void rejectedAndUndoNotHoldingQuota() {
        Who who = applicant(LocalDate.of(2023, 6, 15));
        runner.grantYear(2026);
        assertOk(apply(who, 5, "2026-07-01", "2026-07-03", null, null));
        long rejected = latestFormId(who);
        assertOk(postAs(leaderSession, "/api/approval/form/reject", Map.of("id",
                String.valueOf(rejected), "comment", "驳回测试")));
        assertEquals(3, formStatus(rejected));
        assertOk(apply(who, 5, "2026-07-06", "2026-07-09", null, null));
        long fourDays = latestFormId(who);
        // >3 天单 (V210 defaultNodes): 部门负责人首审 → 总经办 seed_apr01~03 依次复审
        assertOk(approve(leaderSession, fourDays));
        for (String officer : topOfficerSessions()) {
            assertOk(approve(officer, fourDays));
        }
        assertThat(annualDays(who.emp())).isEqualByComparingTo("1");
        assertOk(apply(who, 5, "2026-07-13", "2026-07-13", null, null));
        long undone = latestFormId(who);
        assertOk(postAs(who.session(), "/api/approval/form/undo", Map.of("id",
                String.valueOf(undone), "reason", "撤销测试")));
        assertEquals(4, formStatus(undone));
        assertOk(apply(who, 5, "2026-07-15", "2026-07-15", null, null));
        long last = latestFormId(who);
        assertOk(approve(leaderSession, last));
        assertThat(annualDays(who.emp())).isEqualByComparingTo("0");
    }
}
