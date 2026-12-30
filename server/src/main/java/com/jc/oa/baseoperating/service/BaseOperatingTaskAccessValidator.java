package com.jc.oa.baseoperating.service;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.BaseOperatingErrorCode;
import com.jc.oa.baseoperating.mapper.BaseOperatingEmpRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingEmpRefMapper.EmpRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.OperatingTaskRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.PricingDetailRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.ProjectRow;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.security.ActorUtils;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 基地经营任务权限校验器 (红线 I-24):
 * 负责项目侧 vs 基地侧双轨鉴权、任务负责人判定、详情/列表可读范围校验。
 */
@Component
@RequiredArgsConstructor
public class BaseOperatingTaskAccessValidator {

    private final BaseAccessScopeService accessScope;
    private final PointGate pointGate;
    private final RoleViewSource roles;
    private final BaseOperatingEmpRefMapper empRefMapper;
    private final BaseOperatingTaskRefMapper taskRefMapper;

    public boolean isAdmin() {
        RoleView view = roles.current();
        return view != null && BaseOperatingConstants.ROLE_ADMIN.equals(view.roleKey());
    }

    public String currentDisplayName() {
        var actor = ActorUtils.require();
        return OaTexts.text(OaTexts.firstNonBlank(actor.nickname(), actor.username()));
    }

    public Long currentEmpIdOrNull() {
        Long userId = ActorUtils.idOrNull();
        if (userId == null) {
            return null;
        }
        return empRefMapper.allEmployees().stream()
                .filter(e -> Objects.equals(e.sysUserId(), userId))
                .map(EmpRow::employeeId)
                .findFirst()
                .orElse(null);
    }

    public boolean isProjectOwner(ProjectRow project) {
        if (isAdmin()) {
            return true;
        }
        if (project == null) {
            return false;
        }
        String me = currentDisplayName();
        Set<String> owners = new HashSet<>();
        if (OaTexts.hasText(project.pm())) {
            owners.add(OaTexts.trim(project.pm()));
        }
        owners.addAll(OaJsonb.readStrList(project.pms()));
        return owners.contains(me);
    }

    public boolean isProjectParticipant(ProjectRow project) {
        if (isProjectOwner(project)) {
            return true;
        }
        if (project == null) {
            return false;
        }
        String me = currentDisplayName();
        return OaJsonb.readStrList(project.members()).contains(me)
                || OaJsonb.readStrList(project.assistants()).contains(me)
                || OaJsonb.readStrList(project.bizOwners()).contains(me);
    }

    public boolean hasProjectManagePoint() {
        return pointGate.holds(
                BaseOperatingConstants.POINT_PROJECT_PARTY,
                BaseOperatingConstants.POINT_PROJECT_PRICE,
                BaseOperatingConstants.POINT_LEGACY_TASK_MANAGE);
    }

    /** 校验创建任务双轨权限及基地仅可选挂载明细约束 */
    public void assertCanCreateTask(ProjectRow project, long baseId, PricingDetailRow detail) {
        boolean projectSide = isProjectOwner(project) && hasProjectManagePoint();
        boolean baseSide = pointGate.holds(BaseOperatingConstants.POINT_TASK)
                && accessScope.current().allows(baseId);
        if (!projectSide && !baseSide) {
            if (pointGate.holds(BaseOperatingConstants.POINT_TASK)) {
                throw BaseOperatingErrorCode.NO_BASE_ACCESS.of();
            }
            throw BaseOperatingErrorCode.TASK_PROJECT_ACCESS_DENIED.of();
        }
        if (!projectSide && !detail.mountedToBase()) {
            throw BaseOperatingErrorCode.TASK_PRICING_DETAIL_NOT_MOUNTED.of();
        }
    }

    /** 校验任务基础管理权限 (编辑/完成/终止/换负责人) */
    public void requireCanManageTask(OperatingTaskRow task) {
        if (isAdmin()) {
            return;
        }
        ProjectRow project = taskRefMapper.findProjectById(task.projectId());
        boolean projectSide = isProjectOwner(project) && hasProjectManagePoint();
        boolean baseSide = pointGate.holds(BaseOperatingConstants.POINT_TASK)
                && accessScope.current().allows(task.baseId());
        if (projectSide || baseSide) {
            return;
        }
        if (pointGate.holds(BaseOperatingConstants.POINT_TASK)) {
            throw BaseOperatingErrorCode.NO_BASE_ACCESS.of();
        }
        throw BaseOperatingErrorCode.TASK_PROJECT_ACCESS_DENIED.of();
    }

    /** 校验任务执行操作权限 (成员/代录日报/量结/解锁) */
    public void requireCanOperateTask(OperatingTaskRow task) {
        if (canOperateQuietly(task)) {
            return;
        }
        if (pointGate.holds(BaseOperatingConstants.POINT_TASK)) {
            accessScope.requireBaseAccess(task.baseId());
        }
        throw BaseOperatingErrorCode.TASK_PROJECT_ACCESS_DENIED.of();
    }

    /** 校验读任务列表范围 (支持基地视角与项目视角) */
    public Long resolveReadableProjectId(Long baseId, String projectCode) {
        if (!OaTexts.hasText(projectCode)) {
            accessScope.requireAnyPoint(BaseOperatingConstants.POINT_VIEW, BaseOperatingConstants.POINT_TASK);
            accessScope.requireBaseAccess(baseId);
            return null;
        }
        ProjectRow project = BaseOperatingErrorCode.TASK_PROJECT_NOT_FOUND
                .require(taskRefMapper.findProjectByCode(OaTexts.trim(projectCode)));
        if (baseId != null && hasReadTaskPoint()) {
            accessScope.requireBaseAccess(baseId);
            return project.id();
        }
        if (isProjectParticipant(project)) {
            return project.id();
        }
        if (hasReadTaskPoint()) {
            accessScope.requireBaseAccess(baseId);
            return project.id();
        }
        throw BaseOperatingErrorCode.TASK_PROJECT_ACCESS_DENIED.of();
    }

    /** 校验任务详情/对账/留痕读权限 */
    public void requireCanReadTask(OperatingTaskRow task) {
        if (isAdmin()) {
            return;
        }
        if (hasReadTaskPoint() && accessScope.current().allows(task.baseId())) {
            return;
        }
        if (Objects.equals(task.leaderEmpId(), currentEmpIdOrNull())) {
            return;
        }
        if (isProjectParticipant(taskRefMapper.findProjectById(task.projectId()))) {
            return;
        }
        if (hasReadTaskPoint()) {
            accessScope.requireBaseAccess(task.baseId());
        }
        throw BaseOperatingErrorCode.NO_BASE_ACCESS.of();
    }

    public boolean canManageQuietly(OperatingTaskRow task) {
        if (isAdmin()) {
            return true;
        }
        ProjectRow project = taskRefMapper.findProjectById(task.projectId());
        boolean projectSide = isProjectOwner(project) && hasProjectManagePoint();
        boolean baseSide = pointGate.holds(BaseOperatingConstants.POINT_TASK)
                && accessScope.current().allows(task.baseId());
        return projectSide || baseSide;
    }

    public boolean canOperateQuietly(OperatingTaskRow task) {
        if (isAdmin()) {
            return true;
        }
        if (pointGate.holds(BaseOperatingConstants.POINT_TASK)
                && accessScope.current().allows(task.baseId())) {
            return true;
        }
        return Objects.equals(task.leaderEmpId(), currentEmpIdOrNull());
    }

    private boolean hasReadTaskPoint() {
        return pointGate.holds(BaseOperatingConstants.POINT_VIEW, BaseOperatingConstants.POINT_TASK);
    }
}
