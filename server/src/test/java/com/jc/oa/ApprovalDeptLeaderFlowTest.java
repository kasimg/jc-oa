package com.jc.oa;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.system.entity.SysUserEntity;
import com.jc.oa.system.mapper.SysUserMapper;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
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
 * dept_leader id 体系串号修复端到端 (V163): 路由 source=dept_leader / dept_leader_chain
 * 落链的 approver_user_id 必须是负责人经员工桥 (hros_employee.sys_user_id) 翻译后的
 * sys_user id —— 历史实现把 hros_department.leader_emp_id (hros_employee.id 域) 直落
 * sys_user id 列, 待办看不见/批了报越权/人名空, 配了部门负责人的单据全员卡死。
 * 断言两端: ①step 指派 = 桥接后 sys_user id; ②该 sys_user 能过 APR-1030 业务闸批掉单据。
 */
class ApprovalDeptLeaderFlowTest extends PersonnelFlowTestSupport {

    private static final String APPLICANT_USER = "dept_leader_appl";
    private static final String LEADER_USER = "dept_leader_appr";
    private static final String PASSWORD = "DeptLeader123";
    private static final String DEPT_NAME = "串号修复测试部";
    private static final String ROUTE_NAME = "串号修复-公出默认部门负责人链";

    @Autowired
    private SysUserMapper sysUserMapper;

    private String leaderCookie;
    private long leaderUserId;

    @BeforeEach
    void establishFixture() {
        long applicantUserId = ensureUser(APPLICANT_USER, "串号申请人");
        leaderUserId = ensureUser(LEADER_USER, "串号负责人");
        long deptId = ensureDepartment();
        long leaderEmpId = ensureEmployee("DL-LEADER", "串号负责人桥", deptId, leaderUserId);
        ensureEmployee("DL-APPL", "串号申请人桥", deptId, applicantUserId);
        jdbc.update("update hros_department set leader_emp_id = ? where id = ?", leaderEmpId, deptId);
        // V241 起公出 10 型有种入默认定义 (自选树), 定义优先于路由解析 —— 本类钉
        // 「路由 dept_leader 桥接」路径, 清定义让路由接管 (照 ApprovalFormFlowTest 公出密闭
        // 夹具同式; 钉种入形状的 FlowRealignmentFlowTest 例前自补缺, 不受本清场拖累)
        jdbc.update("delete from hros_approval_flow_def where form_type = 10");
        ensureRoute();
        leaderCookie = loginAs(LEADER_USER);
    }

    /** 例后撤本类的公出默认路由 (2026-11-07): 每 JVM 临时库同 fork 兄弟类共享, 不撤会把同 fork 后跑的
     *  公出用例 (ApprovalFormFlowTest 自选链兜底) 拖进 dept_leader 路由空节点拒 APR-1079 */
    @AfterEach
    void dropRoute() {
        jdbc.update("delete from hros_approval_route where name = ?", ROUTE_NAME);
    }

    @Test
    @DisplayName("dept_leader 落链 = 桥接后 sys_user id, 且该账号能过业务闸批掉单据")
    void deptLeaderNodeResolvesToBridgedSysUserAndApproves() {
        String applicantCookie = loginAs(APPLICANT_USER);
        String applied = postAs(applicantCookie, "/api/approval/form/apply", Map.of(
                "formType", 10,
                "approverUserIds", List.of(),
                "reason", "串号修复冒烟公出",
                "startDate", OaTime.DATE.format(OaTime.today().plusDays(3))));
        assertThat(code(applied)).isEqualTo("OK");
        long formId = Long.parseLong(dataValue(applied, "form.id"));

        // 落链断言: step 指派是负责人的 sys_user id (修复前 = hros_employee.id, 待办不可见)
        Long assignee = jdbc.queryForObject(
                "select approver_user_id from hros_approval_step where form_id = ? and node_kind = 1",
                Long.class, formId);
        assertThat(assignee).isEqualTo(leaderUserId);

        // 业务闸断言: 负责人 sys_user 会话能批 (APR-1030 只认节点指派人)
        assertThat(code(postAs(leaderCookie, "/api/approval/form/approve",
                Map.of("id", String.valueOf(formId))))).isEqualTo("OK");
        Integer status = jdbc.queryForObject(
                "select status from hros_approval_form where id = ?", Integer.class, formId);
        assertThat(status).isEqualTo(2);
    }

    /** 账号种法 (select-or-insert); grantAdminRole 过点闸, 业务闸仍只认节点指派人 */
    private long ensureUser(String username, String nickname) {
        SysUserEntity existing = sysUserMapper.selectOne(Wrappers.<SysUserEntity>lambdaQuery()
                .eq(SysUserEntity::getUsername, username).last(OaConstants.SQL_LIMIT_ONE));
        if (existing == null) {
            SysUserEntity user = new SysUserEntity();
            user.setUsername(username);
            user.setNickname(nickname);
            user.setUserType(0);
            user.setStatus(0);
            user.setPassword(passwordEncoder.encode(PASSWORD));
            user.setMustChangePassword(false);
            sysUserMapper.insert(user);
        }
        return idOf("select id from sys_user where username = '" + username + "'");
    }

    /** 单值查询, 0 行回 null (queryForObject 空行即炸 —— SysadminTestSupport 同款坑, 勿踩) */
    private Long idOrNull(String sql, Object... args) {
        List<Long> rows = jdbc.queryForList(sql, Long.class, args);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private long ensureDepartment() {
        Long existing = idOrNull("select id from hros_department where name = ?", DEPT_NAME);
        if (existing != null) {
            return existing;
        }
        jdbc.update("insert into hros_department (name, status, created_at, updated_at) "
                + "values (?, 2, now(), now())", DEPT_NAME);
        return idOrNull("select id from hros_department where name = ?", DEPT_NAME);
    }

    /** 员工行 + sys_user_id 桥 (select-or-insert by emp_no) */
    private long ensureEmployee(String empNo, String name, long deptId, long sysUserId) {
        Long existing = idOrNull("select id from hros_employee where emp_no = ?", empNo);
        if (existing == null) {
            jdbc.update("""
                insert into hros_employee (emp_no, emp_name, sex, department_id, work_status,
                    sys_user_id, created_at, updated_at)
                values (?, ?, 1, ?, 2, ?, now(), now())
                """, empNo, name, deptId, sysUserId);
        }
        return idOrNull("select id from hros_employee where emp_no = ?", empNo);
    }

    /** 公出型默认路由: 单节点 dept_leader / 无人拒 (桥断了测试红得响亮) */
    private void ensureRoute() {
        Integer count = jdbc.queryForObject(
                "select count(*) from hros_approval_route where name = ?", Integer.class, ROUTE_NAME);
        if (count == 0) {
            jdbc.update("""
                insert into hros_approval_route (form_type, name, priority, nodes,
                    empty_node_mode, is_default, enabled, created_at, updated_at)
                values (10, ?, 1, '[{"kind":"approver","mode":"any","source":"dept_leader"}]',
                    1, true, true, now(), now())
                """, ROUTE_NAME);
        }
    }

    private String loginAs(String username) {
        grantAdminRole(username);
        return loginSession(username, PASSWORD);
    }

    private String postAs(String sessionCookie, String path, Object body) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.COOKIE, sessionCookie);
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, headers), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }
}
