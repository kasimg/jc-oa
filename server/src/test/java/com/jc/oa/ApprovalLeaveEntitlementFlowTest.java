package com.jc.oa;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 配给刀⑤ 验收 · 假种资格规则 (任务计划-假期配额补给-2026-11-03 §2, APR-1109~1122):
 * 婚假 (在职结婚/一年内/一次休满 早3晚13再婚3)/产假 (子类型+多胞胎自动核算)/陪产假 15/
 * 丧假 (亲属+去世 1 月内/≤6 天/同事件一笔)/产检假月度 1 天/必填附件闸 (病假 ≥1 天医院证明)/
 * 调休半日精算门槛 (固定班上午 180/下午 270 分钟)/请假流程定义天数分支 ([1,3] → 部门负责人,
 * >3 → 部门负责人+总经办复审, V210 种子)。
 */
class ApprovalLeaveEntitlementFlowTest extends AttendanceTestSupport {

    /** 标准班: 上班 09:00–18:00 + 午休 12:00–13:30 → 上午 180 min / 下午 270 min, 半天不等值 */
    private static final Map<String, Object> SPLIT_SHIFT = Map.of(
            "workStart", "09:00", "workEnd", "18:00", "restStart", "12:00", "restEnd", "13:30",
            "graceMinutes", 0);
    private static final String APR_PASSWORD = "Approve2026";

    private long leaderEmp;
    private String leaderSession;
    private long deptId;
    private Who who;

    private record Who(long emp, String session) {
    }

    @BeforeEach
    void setup() {
        leaderEmp = employee(null);
        leaderSession = account(leaderEmp);
        deptId = deptLedBy(leaderEmp);
        long emp = employeeHired(fixedGroup(), LocalDate.of(2026, 1, 5));
        moveTo(emp, deptId);
        who = new Who(emp, account(emp));
    }

    /** 发起请假 (带 ext/附件); 返回响应原文 */
    private String apply(int leaveType, String from, String to, Integer startSlot, Integer endSlot,
            String ext, List<Map<String, Object>> attachments) {
        Map<String, Object> body = new HashMap<>();
        body.put("formType", 9);
        body.put("reason", "资格规则集成测试");
        body.put("leaveType", leaveType);
        body.put("startDate", from);
        body.put("endDate", to);
        if (startSlot != null) {
            body.put("startSlot", startSlot);
        }
        if (endSlot != null) {
            body.put("endSlot", endSlot);
        }
        if (ext != null) {
            body.put("ext", ext);
        }
        body.put("attachments", attachments == null ? List.of() : attachments);
        body.put("approverUserIds", List.of());
        return postAs(who.session(), "/api/approval/form/apply", body);
    }

    private String applyWithCert(int leaveType, String from, String to, String ext, String certName) {
        return apply(leaveType, from, to, null, null, ext, List.of(uploadCert(certName)));
    }

    /** 真上传一件附件 (/api/file/upload-approval 登录口, biz=approval 不走通用口) → 附件元数据 */
    private Map<String, Object> uploadCert(String fileName) {
        HttpHeaders part = new HttpHeaders();
        part.setContentType(MediaType.APPLICATION_OCTET_STREAM);
        MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("file", new HttpEntity<>(
                new ByteArrayResource("配给测试附件内容".getBytes(StandardCharsets.UTF_8)) {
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
        Map<String, Object> meta = new HashMap<>();
        meta.put("name", dataValue(up.getBody(), "name"));
        meta.put("path", dataValue(up.getBody(), "path"));
        return meta;
    }

    private void assertOkApply(int leaveType, String from, String to, String ext, String certName) {
        assertOk(applyWithCert(leaveType, from, to, ext, certName));
    }

    @Test
    @DisplayName("婚假: 登记日期必填/在职结婚/一年内/一次休满 3 天/仅一笔 (APR-1109~1113)")
    void marriageRules() {
        assertThat(code(apply(3, "2026-03-02", "2026-03-04", null, null, null, null))).isEqualTo("APR-1109");
        assertThat(code(applyWithCert(3, "2027-03-02", "2027-03-04",
                "{\"marriageDate\":\"2025-01-01\"}", "结婚证.jpg"))).isEqualTo("APR-1110");
        assertThat(code(applyWithCert(3, "2026-03-02", "2026-03-04",
                "{\"marriageDate\":\"not-a-date\"}", "结婚证.jpg"))).isEqualTo("APR-1109");
        assertThat(code(applyWithCert(3, "2027-06-01", "2027-06-03",
                "{\"marriageDate\":\"2026-02-01\"}", "结婚证.jpg"))).isEqualTo("APR-1111");
        assertThat(code(applyWithCert(3, "2026-03-02", "2026-03-03",
                "{\"marriageDate\":\"2026-02-01\"}", "结婚证.jpg"))).isEqualTo("APR-1113");
        assertOkApply(3, "2026-03-02", "2026-03-04", "{\"marriageDate\":\"2026-02-01\"}", "结婚证.jpg");
        approve(leaderSession, latestFormId());
        assertThat(code(applyWithCert(3, "2026-04-01", "2026-04-03",
                "{\"marriageDate\":\"2026-02-01\"}", "结婚证.jpg"))).isEqualTo("APR-1112");
    }

    @Test
    @DisplayName("婚假晚婚: 女 ≥23 按登记日足岁 → 资格 13 天一次休满")
    void marriageLate13Days() {
        jdbc.update("update hros_employee set sex = 0, birthday = '2000-01-01' where id = ?", who.emp());
        assertThat(code(applyWithCert(3, "2026-03-02", "2026-03-10",
                "{\"marriageDate\":\"2026-02-01\",\"reMarried\":false}", "结婚证.jpg"))).isEqualTo("APR-1113");
        assertOkApply(3, "2026-03-02", "2026-03-14",
                "{\"marriageDate\":\"2026-02-01\",\"reMarried\":false}", "结婚证.jpg");
        approve(leaderSession, latestFormId());
    }

    @Test
    @DisplayName("产假: 子类型必填 + 天数按子类型/多胞胎自动核算且休满 (APR-1114/1115)")
    void maternityRules() {
        assertThat(code(applyWithCert(7, "2026-03-02", "2026-07-06", "{}", "出生证明.jpg"))).isEqualTo("APR-1114");
        String kind2Baby1 = "{\"maternityKind\":2,\"babies\":1}";
        assertThat(code(applyWithCert(7, "2026-03-02", "2026-07-06", kind2Baby1, "出院记录.jpg")))
                .isEqualTo("APR-1115");
        LocalDate end = LocalDate.of(2026, 3, 2).plusDays(158 - 1);
        assertOkApply(7, "2026-03-02", end.toString(), kind2Baby1, "出院记录.jpg");
        approve(leaderSession, latestFormId());
    }

    @Test
    @DisplayName("陪产假: 15 天休满 + 出生证明必填 (APR-1116/1122)")
    void paternityRules() {
        assertThat(code(apply(8, "2026-03-02", "2026-03-16", null, null, null, null))).isEqualTo("APR-1122");
        assertThat(code(apply(8, "2026-03-02", "2026-03-15", null, null, null,
                List.of(uploadCert("出生证明.jpg"))))).isEqualTo("APR-1116");
        assertOkApply(8, "2026-03-02", "2026-03-16", null, "出生证明.jpg");
        approve(leaderSession, latestFormId());
    }

    @Test
    @DisplayName("丧假: 亲属+去世日期必填/一个月内/≤6 天/同去世日期一笔 (APR-1117~1120)")
    void bereavementRules() {
        assertThat(code(apply(4, "2026-02-09", "2026-02-11", null, null, null, null))).isEqualTo("APR-1117");
        String ext = "{\"relativeType\":1,\"deathDate\":\"2026-01-10\"}";
        assertThat(code(apply(4, "2026-02-25", "2026-02-27", null, null, ext, null))).isEqualTo("APR-1118");
        assertThat(code(apply(4, "2026-02-09", "2026-02-15", null, null, ext, null))).isEqualTo("APR-1119");
        assertOk(apply(4, "2026-02-09", "2026-02-11", null, null, ext, null));
        approve(leaderSession, latestFormId());
        assertThat(code(apply(4, "2026-02-09", "2026-02-11", null, null, ext, null))).isEqualTo("APR-1120");
    }

    @Test
    @DisplayName("产检假: 自然月 1 天上限 (APR-1121, 已批+在途合计)")
    void prenatalMonthlyCap() {
        assertOk(apply(13, "2026-03-03", "2026-03-03", null, null, null, null));
        approve(leaderSession, latestFormId());
        assertThat(code(apply(13, "2026-03-10", "2026-03-10", null, null, null, null))).isEqualTo("APR-1121");
        assertOk(apply(13, "2026-04-07", "2026-04-07", null, null, null, null));
    }

    @Test
    @DisplayName("病假附件闸: 本单 ≥1 天须医院证明, 半天不触发 (APR-1122)")
    void sickAttachmentGate() {
        assertThat(code(apply(2, "2026-03-02", "2026-03-02", null, null, null, null))).isEqualTo("APR-1122");
        assertOk(apply(2, "2026-03-02", "2026-03-02", 2, 2, null, null));
        assertOkApply(2, "2026-03-02", "2026-03-02", null, "医院证明.jpg");
    }

    @Test
    @DisplayName("调休半日精算: 固定班下午半天 270min > 余额 225 拒, 上午半天 180 过并按 180 扣")
    void compensatoryHalfDayPrecision() {
        long groupId = group(shift(new HashMap<>(SPLIT_SHIFT)), 1, MON_TO_FRI);
        long emp = employeeHired(groupId, LocalDate.of(2026, 1, 5));
        moveTo(emp, deptId);
        Who comp = new Who(emp, account(emp));
        assertOk(post("/api/attendance/leave-balance/adjust", Map.of("employeeId", String.valueOf(emp),
                "leaveType", 6, "statYear", 2026, "action", 1, "days", 0.5, "remark", "测试折分钟")));
        assertThat(code(applyAs(comp, 6, "2026-03-02", "2026-03-02", 2, 2))).isEqualTo("APR-1105");
        assertOk(applyAs(comp, 6, "2026-03-02", "2026-03-02", 1, 1));
        approve(leaderSession, latestFormIdOf(comp.emp()));
        Integer minutes = jdbc.queryForObject("select coalesce(sum(minutes), 0) from hros_leave_balance_log "
                + "where deleted = false and employee_id = ? and leave_type = 6 and change_type = 2",
                Integer.class, emp);
        assertThat(minutes).isEqualTo(-180);
    }

    @Test
    @DisplayName("请假流程定义天数分支: ≤3 天部门负责人终审, >3 天总经办复审 (V210)")
    void leaveFlowDaysBranch() {
        grant(1, "2026-03-02", "2026-03-03");
        assertOk(approve(leaderSession, latestFormId()));
        assertThat(formStatus(latestFormId())).isEqualTo(2);
        grant(1, "2026-04-01", "2026-04-05");
        assertOk(approve(leaderSession, latestFormId()));
        assertThat(formStatus(latestFormId())).isEqualTo(1);
        // 总经办复审 = members 节点按 sequence 物化 (seed_apr01~03 依次)
        for (String officer : officerSessions()) {
            assertOk(approve(officer, latestFormId()));
        }
        assertThat(formStatus(latestFormId())).isEqualTo(2);
    }

    private String applyAs(Who applicant, int leaveType, String from, String to, Integer startSlot,
            Integer endSlot) {
        Who keep = who;
        who = applicant;
        try {
            return apply(leaveType, from, to, startSlot, endSlot, null, null);
        } finally {
            who = keep;
        }
    }

    private void grant(int leaveType, String from, String to) {
        // 事假小时制刀 (APR-1124): type=1 须带 ext.hours (2h, 粒度/容量双达标; 路由天数维 = 日历跨度不受影响)
        assertOk(apply(leaveType, from, to, null, null, leaveType == 1 ? "{\"hours\":2}" : null, null));
    }

    /** 总经办演示三人组复审会话 (V210 种子 members; sequence 物化 = 依次各批一手) */
    private List<String> officerSessions() {
        List<String> sessions = new ArrayList<>();
        for (String name : List.of("seed_apr01", "seed_apr02", "seed_apr03")) {
            var login = rest.postForEntity("/api/auth/login",
                    Map.of("username", name, "password", APR_PASSWORD), String.class);
            assertThat(login.getBody()).contains("\"code\":\"OK\"");
            sessions.add(login.getHeaders().getFirst("Set-Cookie"));
        }
        return sessions;
    }

    private long latestFormId() {
        return latestFormIdOf(who.emp());
    }

    private long latestFormIdOf(long empId) {
        Long sysUser = jdbc.queryForObject(
                "select sys_user_id from hros_employee where id = ?", Long.class, empId);
        return jdbc.queryForObject("select id from hros_approval_form where applicant_user_id = ? "
                + "and deleted = false order by id desc limit 1", Long.class, sysUser);
    }
}
