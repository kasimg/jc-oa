package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.system.entity.SysUserEntity;
import com.jc.oa.system.mapper.SysUserMapper;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 审批刀0 集成测试 (V162): 催办 / 驳回重提 (resubmit_from_id + 双闸) / 审批人候选可读 /
 * 离职回写 (本人发起建单 + 人事侧幂等跳过)。会话: 发起人 = 人事冒烟, 审批人 = 自建 admin 基线账号。
 */
class ApprovalFormFlowTest extends PersonnelFlowTestSupport {

    private static final String APPROVER_USER = "approval_flow_appr";
    private static final String APPROVER_NAME = "流程审批人";
    private static final String APPROVER_PASSWORD = "ApprovalFlow123";

    @Autowired
    private SysUserMapper sysUserMapper;

    private String approverCookie;
    private long approverId;

    @BeforeEach
    void establishApprover() {
        SysUserEntity existing = sysUserMapper.selectOne(Wrappers.<SysUserEntity>lambdaQuery()
                .eq(SysUserEntity::getUsername, APPROVER_USER).last(OaConstants.SQL_LIMIT_ONE));
        if (existing == null) {
            SysUserEntity user = new SysUserEntity();
            user.setUsername(APPROVER_USER);
            user.setNickname(APPROVER_NAME);
            user.setUserType(0);
            user.setStatus(0);
            user.setPassword(passwordEncoder.encode(APPROVER_PASSWORD));
            user.setMustChangePassword(false);
            sysUserMapper.insert(user);
        }
        approverId = idOf("select id from sys_user where username = '" + APPROVER_USER + "'");
        approverCookie = loginAs(APPROVER_USER, APPROVER_PASSWORD);
        seedCandidateSupplierPeg();
    }

    /** SYS_ACCOUNTS 退役刀: 供应商候选桩 (user_type=1 + sup_contact 绑定; 幂等同 approver) */
    private void seedCandidateSupplierPeg() {
        SysUserEntity supExisting = sysUserMapper.selectOne(Wrappers.<SysUserEntity>lambdaQuery()
                .eq(SysUserEntity::getUsername, "cand_sup").last(OaConstants.SQL_LIMIT_ONE));
        if (supExisting == null) {
            SysUserEntity sup = new SysUserEntity();
            sup.setUsername("cand_sup");
            sup.setNickname("候选钉供应商号");
            sup.setUserType(1);
            sup.setStatus(0);
            sup.setPassword(passwordEncoder.encode(APPROVER_PASSWORD));
            sup.setMustChangePassword(false);
            sysUserMapper.insert(sup);
        }
        jdbc.update("""
                insert into sup_supplier (id, name, team_type, overseas, category, legal_name,
                    register_country, register_address, registered_capital, founded_on,
                    revenue_share_pct, vat_rate, special_invoice, coop_agreement,
                    person_id_type, person_id_no, person_id_expiry, status, headcount)
                OVERRIDING SYSTEM VALUE values (991001, '候选钉供应商', 1, false, '数据标注', '法人甲',
                    '成都市', '高新区天府三街', 100, DATE '2020-01-01', 30, 6, true, true,
                    '居民身份证', 'IDNO991001', DATE '2030-12-31', 0, 5)
                on conflict (id) do nothing
                """);
        // 手机号用套件未占用值 (uk_sup_contact_phone 全局唯一; '13800000000' 被 SettleTestSupport
        // 桩与 EntityOptionsFlowTest 候选共用, 全量跑撞唯一键 —— 跨类污染同债, 2026-11-12)
        jdbc.update("""
                insert into sup_contact (supplier_id, user_id, name, phone, contact_role, is_main)
                select 991001, ?, '候选钉联系人', '13809910001', 1, true
                where not exists (select 1 from sup_contact where supplier_id = 991001 and user_id = ?)
                """, idOf("select id from sys_user where username = 'cand_sup'"),
                idOf("select id from sys_user where username = 'cand_sup'"));
        // 密闭夹具 (2026-11-07, 照 ApprovalAssignedAuthFlowTest 同款): 公出单钉「无定义无路由自选链兜底」路径;
        // 同 fork 兄弟类 (如 ApprovalDeptLeaderFlowTest 的 dept_leader 默认路由) 留下的 formType 10 定义/路由
        // 会让 apply 改走路由解析, 申请人无部门负责人即空节点拒 APR-1079 —— 按 fork 分配顺序时隐时现, 两表一起清
        jdbc.update("delete from hros_approval_flow_def where form_type = 10");
        jdbc.update("delete from hros_approval_route where form_type = 10");
    }

    /** 另开会话 (审批人侧); grantAdminRole 过功能点闸, 业务闸仍只认节点指派人 */
    private String loginAs(String username, String password) {
        grantAdminRole(username);
        return loginSession(username, password);
    }

    /** 指定会话 POST (业务失败也恒 200, 断言交给 envelope code) */
    private String postAs(String sessionCookie, String path, Object body) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.COOKIE, sessionCookie);
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, headers), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    /** 指定会话 GET (读端点) */
    private String getAs(String sessionCookie, String path) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.COOKIE, sessionCookie);
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.GET,
                new HttpEntity<>(headers), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    /** 公出发起 (无路由型, 请求自选链兜底): 链单节点 = 审批人账号, 回新单 id */
    private long applyOuting(String applicantCookie) {
        String applied = postAs(applicantCookie, "/api/approval/form/apply", Map.of(
                "formType", 10,
                "approverUserIds", List.of(String.valueOf(approverId)),
                "reason", "刀0冒烟公出一天",
                "startDate", OaTime.DATE.format(OaTime.today().plusDays(3))));
        assertThat(code(applied)).isEqualTo("OK");
        return Long.parseLong(dataValue(applied, "form.id"));
    }

    @Test
    @DisplayName("催办: 发起人催当前节点 (站内信落库) / 非发起人 APR-1089 / 通过后 APR-1032")
    void urgeOnlyApplicantAndLeavesMessage() {
        long formId = applyOuting(cookie);

        // 审批人能看待办; 非发起人催办拒
        assertThat(code(postAs(approverCookie, "/api/approval/form/urge",
                Map.of("id", String.valueOf(formId))))).isEqualTo("APR-1089");

        // 发起人催办 → 回提醒人数 1, sys_message 落一条「催办 ·」标题
        String urged = postAs(cookie, "/api/approval/form/urge",
                Map.of("id", String.valueOf(formId)));
        assertThat(code(urged)).isEqualTo("OK");
        assertThat(JsonPath.parse(urged).<Integer>read("$.data")).isEqualTo(1);
        Integer msgs = jdbc.queryForObject(
                "select count(*) from sys_message where receiver_id = ? and title like '催办 ·%'",
                Integer.class, approverId);
        assertThat(msgs).isEqualTo(1);

        // 终局后催办拒 (审批中闸优先于发起人闸)
        assertThat(code(postAs(approverCookie, "/api/approval/form/approve",
                Map.of("id", String.valueOf(formId))))).isEqualTo("OK");
        assertThat(code(postAs(cookie, "/api/approval/form/urge",
                Map.of("id", String.valueOf(formId))))).isEqualTo("APR-1032");
    }

    @Test
    @DisplayName("驳回重提: 新单指回旧单 + 旧单留痕终局不变; 非发起人 APR-1091 / 非驳回单 APR-1092")
    void resubmitCreatesLinkedFormAndKeepsOldTrace() {
        long oldId = applyOuting(cookie);
        String rejected = postAs(approverCookie, "/api/approval/form/reject",
                Map.of("id", String.valueOf(oldId), "comment", "事由写清楚点"));
        assertThat(code(rejected)).isEqualTo("OK");

        // 非驳回单拒
        long runningId = applyOuting(cookie);
        assertThat(code(postAs(cookie, "/api/approval/form/resubmit", Map.of(
                "id", String.valueOf(runningId),
                "reason", "x", "startDate", OaTime.DATE.format(OaTime.today().plusDays(3)))))
        ).isEqualTo("APR-1092");
        // 非发起人拒 (旧单发起人 = 冒烟账号, 审批人会话重提)
        assertThat(code(postAs(approverCookie, "/api/approval/form/resubmit", Map.of(
                "id", String.valueOf(oldId),
                "reason", "y", "startDate", OaTime.DATE.format(OaTime.today().plusDays(3)))))
        ).isEqualTo("APR-1091");

        // 发起人改单重提: 新单审批中 + resubmit_from_id 指回; 旧单仍「已驳回」原样
        String resubmitted = postAs(cookie, "/api/approval/form/resubmit", Map.of(
                "id", String.valueOf(oldId),
                "reason", "刀0冒烟公出一天 (已补事由)",
                "startDate", OaTime.DATE.format(OaTime.today().plusDays(4)),
                "approverUserIds", List.of(String.valueOf(approverId))));
        assertThat(code(resubmitted)).isEqualTo("OK");
        long newId = Long.parseLong(dataValue(resubmitted, "form.id"));
        assertThat(newId).isNotEqualTo(oldId);
        assertThat(dataValue(resubmitted, "form.resubmitFromId")).isEqualTo(String.valueOf(oldId));
        assertThat(number(resubmitted, "form.status")).isEqualTo(1);

        Map<String, Object> old = jdbc.queryForMap(
                "select status, resubmit_from_id from hros_approval_form where id = ?", oldId);
        assertThat(old.get("status")).isEqualTo(3);
        assertThat(old.get("resubmit_from_id")).isNull();
        // 链轨迹仍在 (旧单留痕: 驳回动作行未动)
        Integer actions = jdbc.queryForObject(
                "select count(*) from hros_approval_step where form_id = ? and action = 3",
                Integer.class, oldId);
        assertThat(actions).isEqualTo(1);
    }

    @Test
    @DisplayName("审批人候选: 登录即可读, 行带 id/displayName/enabled 且含未删账号")
    void candidatesReadableByAnySession() {
        String body = getAs(approverCookie, "/api/approval/candidates");
        assertThat(code(body)).isEqualTo("OK");
        List<Map<String, Object>> rows = plainRows(body);
        assertThat(rows).isNotEmpty();
        Map<String, Object> mine = rows.stream()
                .filter(r -> String.valueOf(r.get("id")).equals(String.valueOf(approverId)))
                .findFirst().orElseThrow();
        assertThat(mine.get("displayName")).isEqualTo(APPROVER_NAME);
        assertThat(mine.get("enabled")).isEqualTo(true);
        // 2026-11-08 SYS_ACCOUNTS 退役刀行扩: 角色代理与供应商归属字段 (biz 选人单源依据)
        assertThat(String.valueOf(mine.get("username"))).isEqualTo(APPROVER_USER);
        assertThat(mine.get("type")).isEqualTo("internal");
        assertThat(String.valueOf(mine.get("role"))).isNotEmpty();
        assertThat(String.valueOf(mine.get("roleName"))).isNotEmpty();
        assertThat(mine.get("supplierId")).isNull();
        Map<String, Object> supRow = rows.stream()
                .filter(r -> "cand_sup".equals(r.get("username"))).findFirst().orElseThrow();
        assertThat(supRow.get("type")).isEqualTo("supplier");
        assertThat(String.valueOf(supRow.get("supplierId"))).isEqualTo("S-991001");
        assertThat(rows).allSatisfy(r ->
                assertThat(String.valueOf(r.get("type"))).isIn("internal", "supplier"));
    }

    @Test
    @DisplayName("离职审批回写: 本人发起 (刀⑤) 通过后自动建待确认离职单, 类别空/说明与备注照存")
    void resignApprovalWriteBackCreatesPendingLeave() {
        long empId = onboard("FLOW-RESIGN", "回写离职", 0, OaTime.today().minusDays(30));
        String lastDay = OaTime.DATE.format(OaTime.today().plusDays(7));
        // 刀⑤ D28: 离职单必须本人发起 —— 冒烟账号绑到该员工, 离职员工由服务器权威写成本人
        jdbc.update("update hros_employee set sys_user_id = ? where id = ?", selfId(), empId);
        String applied = postAs(cookie, "/api/approval/form/apply", Map.of("formType", 3,
                "approverUserIds", List.of(String.valueOf(approverId)), "reason", "回写试点: 个人原因离职",
                "startDate", lastDay,
                "ext", "{\"employeeId\":\"" + empId + "\",\"leaveReasonDesc\":\"个人原因\",\"remark\":\"交接完成\"}"));
        assertThat(code(applied)).isEqualTo("OK");
        long formId = Long.parseLong(dataValue(applied, "form.id"));
        // V216 起离职型走默认流程定义, 自选链不消费 —— 按指针逐节点推到终局 (口令 Approve2026)
        approveThroughChain(formId);
        // 通过 → 待确认离职单自动落 + 回挂审批 id + 员工置 3 待离职
        Map<String, Object> slip = jdbc.queryForMap(
                "select id, confirm_status, approval_form_id, leave_date, leave_reason, "
                        + "leave_reason_desc, remark from hros_employee_leave where approval_form_id = ?",
                formId);
        assertThat(slip.get("confirm_status")).isEqualTo(0);
        assertThat(String.valueOf(slip.get("leave_date"))).isEqualTo(lastDay);
        assertThat(slip.get("leave_reason")).isNull();
        assertThat(slip.get("leave_reason_desc")).isEqualTo("个人原因");
        assertThat(slip.get("remark")).isEqualTo("交接完成");
        assertThat(workStatusOf(empId)).isEqualTo(3);
    }

    @Test
    @DisplayName("离职审批回写幂等: 人事侧发起路径 (单据先行) 通过后不另建第二张离职单")
    void resignApprovalWriteBackSkipsLinkedPath() {
        long empId = onboard("FLOW-RESIGN2", "回写对照", 0, OaTime.today().minusDays(30));
        String linked = postAs(cookie, "/api/personnel/leave/apply", Map.of(
                "employeeId", String.valueOf(empId), "leaveType", 3, "leaveReason", 31,
                "leaveDate", OaTime.DATE.format(OaTime.today().plusDays(10)),
                "submitApproval", true, "approverUserIds", List.of(String.valueOf(approverId))));
        assertThat(code(linked)).isEqualTo("OK");
        Long linkedFormId = jdbc.queryForObject(
                "select approval_form_id from hros_employee_leave where employee_id = ?",
                Long.class, empId);
        assertThat(linkedFormId).isPositive();
        approveThroughChain(linkedFormId);

        Integer slips = jdbc.queryForObject(
                "select count(*) from hros_employee_leave where employee_id = ?",
                Integer.class, empId);
        assertThat(slips).isEqualTo(1);
    }

    /** 沿 current_approver_user_id 指针逐节点审到终局 (V216 起人事型走默认链, 链长不敏感); 口令按账号: seed 三人组 Approve2026 / 本类夹具审批人 ApprovalFlow123 / 其余 admin (V241 起离职 3 型自选树) */
    private void approveThroughChain(long formId) {
        for (int i = 0; i < 12; i++) {
            Long uid = jdbc.queryForObject(
                    "select current_approver_user_id from hros_approval_form where id = ?",
                    Long.class, formId);
            if (uid == null) {
                return;
            }
            String approver = jdbc.queryForObject(
                    "select username from sys_user where id = ?", String.class, uid);
            String session = loginSession(approver, approver.startsWith("seed_apr") ? "Approve2026"
                    : approver.equals(APPROVER_USER) ? APPROVER_PASSWORD : ADMIN_INIT_PASSWORD);
            assertThat(code(postAs(session, "/api/approval/form/approve",
                    Map.of("id", String.valueOf(formId))))).isEqualTo("OK");
        }
        throw new AssertionError("审批链未在预期步数内终局: form " + formId);
    }

    /** 当前会话账号 id (刀⑤ 本人档案绑定桩用) */
    private long selfId() {
        return idOf("select id from sys_user where username = '" + SMOKE_USER + "'");
    }
}
