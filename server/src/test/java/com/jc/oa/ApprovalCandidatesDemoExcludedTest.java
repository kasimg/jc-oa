package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.hros.approval.dto.ApprovalCandidateView;
import com.jc.oa.hros.approval.service.ApprovalQueryService;
import com.jc.oa.system.entity.SysUserEntity;
import com.jc.oa.system.mapper.SysUserMapper;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 审批人候选的演示种子排除钉 (2026-11-13 生产修复): V105 演示账号 (seed_apr01..03,
 * 启用内部 + remark「演示: 」前缀) 不进选人候选 —— 候选是下拉选真人的面, 演示行不该
 * 被选中入审批链; 普通账号照发不受影响。
 * 拼名/选人闸 (activeUsers) 不在此射程 —— 已入链的演示行仍要能显示名与过校验。
 * 沙箱库 V105 只播演示种子无 admin (同 DirectoryBootstrapTest 口径), 「普通在池」面
 * 由夹具自备探针账号钉。
 * 刀1 选人统一·切片1: candidates 表驱动钉计划 3.1 例子表全行 (sys_user 主表
 * left join hros_employee 出档案三列 + displayName 三级兜底 SQL 单源)。
 */
class ApprovalCandidatesDemoExcludedTest extends OaIntegrationTest {

    @Autowired
    ApprovalQueryService queryService;

    @Autowired
    SysUserMapper userMapper;

    @Test
    void demoSeedAccountsAreExcludedFromCandidates() {
        SysUserEntity probe = new SysUserEntity();
        probe.setUsername("apr_demo_probe");
        probe.setNickname("审批候选探针");
        probe.setUserType(0);
        probe.setStatus(0);
        probe.setPassword("x");
        probe.setMustChangePassword(false);
        probe.setCreatedAt(LocalDateTime.now());
        probe.setUpdatedAt(LocalDateTime.now());
        userMapper.insert(probe);
        List<String> usernames = queryService.candidates().stream().map(ApprovalCandidateView::username).toList();
        assertThat(usernames).doesNotContain("seed_apr01", "seed_apr02", "seed_apr03").contains("apr_demo_probe");
    }

    /** 计划刀1 3.1 例子表全行 (后端射程; PERSON_ACCOUNTS/PERSON_ARCHIVE 派生一致属 web 切片) */
    @Test
    void candidateRowsFollowPlanExampleTable() {
        // 行1「演示人事丙」形: nickname 空 + 在册档案 (work_status=2) → displayName 走 emp_name 兜底, 档案三列出全
        long boundId = insertCandidateUser("cand_bind", 0);
        long boundEmpId = insertEmployee("CAND-BIND", "档名兜底甲", 2, boundId);
        // 行2「gongyingshang」形: nickname 空 + 无档案绑定 → displayName 走 username 兜底, 档案三列 null
        insertCandidateUser("cand_unbound", 0);
        // 行4: deleted=true → 不出
        jdbc.update("update sys_user set deleted = true where id = ?", insertCandidateUser("cand_deleted", 0));
        // 行5: status≠0 停用未删 → 行出 enabled=false (口径不变, 前端滤)
        insertCandidateUser("cand_disabled", 1);
        // 行6: 档案 work_status=4 离职 + 账号启用 → 全账号视图含 (档案三列照出)
        long leftId = insertCandidateUser("cand_left", 0);
        insertEmployee("CAND-LEFT", "离职档名乙", 4, leftId);

        Map<String, ApprovalCandidateView> rows = queryService.candidates().stream()
                .collect(Collectors.toMap(ApprovalCandidateView::username, r -> r, (a, b) -> a));

        // 行3: 演示前缀 (V105 seed_apr01..03 = 未删启用) 不出; 行4: deleted 不出
        assertThat(rows).doesNotContainKeys("seed_apr01", "seed_apr02", "seed_apr03", "cand_deleted");

        ApprovalCandidateView bound = rows.get("cand_bind");
        assertThat(bound.displayName()).isEqualTo("档名兜底甲");
        assertThat(bound.employeeId()).isEqualTo(boundEmpId);
        assertThat(bound.empName()).isEqualTo("档名兜底甲");
        assertThat(bound.workStatus()).isEqualTo(2);
        assertThat(bound.enabled()).isTrue();

        ApprovalCandidateView unbound = rows.get("cand_unbound");
        assertThat(unbound.displayName()).isEqualTo("cand_unbound");
        assertThat(unbound.employeeId()).isNull();
        assertThat(unbound.empName()).isNull();
        assertThat(unbound.workStatus()).isNull();

        assertThat(rows.get("cand_disabled").enabled()).isFalse();

        ApprovalCandidateView left = rows.get("cand_left");
        assertThat(left.enabled()).isTrue();
        assertThat(left.employeeId()).isNotNull();
        assertThat(left.workStatus()).isEqualTo(4);
    }

    /** 职务两键: 档案绑职务的候选行出职务 id + 字典反查名; 无档案绑定行两键均 null */
    @Test
    void candidateRowsCarryJobPositionKeys() {
        long jobPositionId = insertJobPosition("候选职务甲");
        long userId = insertCandidateUser("cand_jobpos", 0);
        insertEmployee("CAND-JOBPOS", "职务档名丙", 2, userId, jobPositionId);
        insertCandidateUser("cand_nojobpos", 0);

        Map<String, ApprovalCandidateView> rows = queryService.candidates().stream()
                .collect(Collectors.toMap(ApprovalCandidateView::username, r -> r, (a, b) -> a));

        ApprovalCandidateView bound = rows.get("cand_jobpos");
        assertThat(bound.jobPositionId()).isEqualTo(jobPositionId);
        assertThat(bound.jobPositionName()).isEqualTo("候选职务甲");

        ApprovalCandidateView unbound = rows.get("cand_nojobpos");
        assertThat(unbound.jobPositionId()).isNull();
        assertThat(unbound.jobPositionName()).isNull();
    }

    /** 造候选账号 (nickname 留空串驱动兜底链; status 0 启用 / 1 停用), 返回 id */
    private long insertCandidateUser(String username, int status) {
        SysUserEntity user = new SysUserEntity();
        user.setUsername(username);
        user.setNickname("");
        user.setUserType(0);
        user.setStatus(status);
        user.setPassword("x");
        user.setMustChangePassword(false);
        user.setCreatedAt(LocalDateTime.now());
        user.setUpdatedAt(LocalDateTime.now());
        userMapper.insert(user);
        return user.getId();
    }

    /** 造绑定档案 (绑定链 e.sys_user_id; 职务可空, 候选投影只取 job_position_id), 返回档案 id */
    private long insertEmployee(String empNo, String empName, int workStatus, long userId) {
        return insertEmployee(empNo, empName, workStatus, userId, null);
    }

    private long insertEmployee(String empNo, String empName, int workStatus, long userId, Long jobPositionId) {
        jdbc.update("""
                insert into hros_employee (emp_no, emp_name, sex, work_status, hire_date, sys_user_id,
                                           job_position_id)
                values (?, ?, 1, ?, current_date - 90, ?, ?)
                """, empNo, empName, workStatus, userId, jobPositionId);
        return jdbc.queryForObject("select id from hros_employee where emp_no = ?", Long.class, empNo);
    }

    /** 造职务字典行 (name 必填, 其余列有库默认), 返回 id */
    private long insertJobPosition(String name) {
        jdbc.update("insert into hros_job_position (name, sort) values (?, 1)", name);
        return jdbc.queryForObject("select id from hros_job_position where name = ?", Long.class, name);
    }
}
