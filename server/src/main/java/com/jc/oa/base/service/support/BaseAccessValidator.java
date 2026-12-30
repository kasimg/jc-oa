package com.jc.oa.base.service.support;

import com.jc.oa.base.BaseErrorCode;
import com.jc.oa.base.entity.BaseTaskEntity;
import com.jc.oa.base.mapper.BaseEmployeeRefMapper;
import com.jc.oa.hros.datascope.OrgScopeConstants;
import com.jc.oa.base.mapper.BaseProjectRefMapper;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.security.ActorUtils;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 基地域身份闸 (当事人业务闸, 「谁的活」域内判; 照 ScopeRules.People.mine 显示名口径,
 * 重名由 SYS-0118 建号闸兜唯一): admin 角色恒通 (同 OrgDataScopeService 先例)。
 * 项目侧 = 显示名 ∈ pm/pms; 任务负责人侧 = base_task.leader_emp_id = 本人员工 id。
 */
@Component
@RequiredArgsConstructor
public class BaseAccessValidator {

    /** 角色键单源 = OrgScopeConstants.ADMIN_ROLE_KEY (数据域同源, 字面量金矩阵钉) */
    private static final String ADMIN_ROLE_KEY = OrgScopeConstants.ADMIN_ROLE_KEY;

    private final BaseProjectRefMapper projectRefMapper;
    private final BaseEmployeeRefMapper employeeRefMapper;
    private final RoleViewSource roles;

    /** 项目编号 → 内部序号 (接口收发编号, 表存序号; 查无 BASE-1007) */
    public long projectIdOf(String projectCode) {
        return BaseErrorCode.PROJECT_NOT_FOUND.require(projectRefMapper.findIdByCode(OaTexts.trim(projectCode)));
    }

    /** 项目侧动作 (建/编/完成/终止/换负责人): 项目负责人 (pm/pms) 或 admin */
    public void requireProjectOwner(long projectId) {
        if (isAdmin()) {
            return;
        }
        BaseProjectRefMapper.ProjectRow project = projectRefMapper.findProject(projectId);
        if (project == null) {
            throw BaseErrorCode.PROJECT_NOT_FOUND.of();
        }
        String me = displayName();
        Set<String> owners = new HashSet<>();
        if (OaTexts.hasText(project.pm())) {
            owners.add(OaTexts.trim(project.pm()));
        }
        owners.addAll(OaJsonb.readStrList(project.pms()));
        if (!owners.contains(me)) {
            throw BaseErrorCode.NOT_PROJECT_OWNER.of();
        }
    }

    /** 任务负责人侧动作 (成员/方案/月结/代改日报): leader_emp_id = 本人员工 id, admin 免 */
    public void requireTaskLeader(BaseTaskEntity task) {
        if (isAdmin()) {
            return;
        }
        Long empId = currentEmpIdOrNull();
        if (empId == null || !Objects.equals(task.getLeaderEmpId(), empId)) {
            throw BaseErrorCode.NOT_TASK_LEADER.of();
        }
    }

    /** 日报填写: 在册成员自填 (empId 空 = 自己) 或任务负责人代改; admin 免 (在册与否由 checkDaily 判) */
    public void requireDailyAuthor(BaseTaskEntity task, Long targetEmpId) {
        if (isAdmin()) {
            return;
        }
        Long empId = currentEmpIdOrNull();
        if (empId == null) {
            throw BaseErrorCode.NOT_TASK_LEADER.of();
        }
        if (targetEmpId == null
                || Objects.equals(targetEmpId, empId)
                || Objects.equals(task.getLeaderEmpId(), empId)) {
            return;
        }
        throw BaseErrorCode.NOT_TASK_LEADER.of();
    }

    /** 登录人员工 id (可空: 无员工档案 = 非 task 负责人轨; 调用方自行兜) */
    public Long currentEmpIdOrNull() {
        Long userId = ActorUtils.idOrNull();
        return userId == null ? null : employeeRefMapper.findEmployeeIdBySysUserId(userId);
    }

    /** 总览清单轨 (V238): admin 回 null = 全部任务可见; 非 admin 回本人员工 id,
     *  无员工档案 = 非任务负责人轨, 拒 NOT_TASK_LEADER (规则外置, service 一行调用) */
    public Long overviewLeaderEmpIdOrNull() {
        if (isAdmin()) {
            return null;
        }
        Long empId = currentEmpIdOrNull();
        if (empId == null) {
            throw BaseErrorCode.NOT_TASK_LEADER.of();
        }
        return empId;
    }

    /** 登录人显示名 (姓名快照口径, 照 task 域) */
    public String displayName() {
        var actor = ActorUtils.require();
        return OaTexts.text(OaTexts.firstNonBlank(actor.nickname(), actor.username()));
    }

    /** 员工姓名快照取数 (成员绑定/换负责人落名; 可用性由调用方校验在前) */
    public String employeeNameOf(long empId) {
        return OaTexts.text(employeeRefMapper.activeEmployees().stream()
                .filter(row -> row.employeeId() == empId)
                .map(BaseEmployeeRefMapper.EmployeeRow::empName)
                .findFirst().orElse(null));
    }

    /** admin 角色判定 (读侧总览清单分流也消费; 单源 OrgScopeConstants.ADMIN_ROLE_KEY) */
    public boolean isAdmin() {
        RoleView view = roles.current();
        return view != null && ADMIN_ROLE_KEY.equals(view.roleKey());
    }
}
