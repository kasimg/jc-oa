package com.jc.oa.baseoperating.service;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.BaseOperatingErrorCode;
import com.jc.oa.baseoperating.entity.BaseInternalSettlementEntity;
import com.jc.oa.baseoperating.mapper.BaseOperatingBaseRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingBaseRefMapper.BaseRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.ProjectRow;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.security.ActorUtils;
import java.util.HashSet;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 基地内部结算双轨权限校验器:
 * 1) 项目侧: 本项目负责人(pm/pms)或商务负责人(bizOwners)且持有项目/结算相关权限，仅可读写本人项目;
 * 2) 基地侧: baseoperating.view 读 / baseoperating.task 写 + BaseAccessScopeService 基地范围隔离;
 * 3) 管理员基线豁免。
 */
@Component
@RequiredArgsConstructor
public class BaseOperatingInternalSettleAccessValidator {

    /** 读范围裁决结果 (allowedBaseIds 为 null 表示不按基地集过滤，仅限项目本人/管理员视角) */
    public record ReadScope(Long projectId, Set<Long> allowedBaseIds, boolean projectSideAuthorized) {
    }

    private final BaseAccessScopeService accessScope;
    private final PointGate pointGate;
    private final RoleViewSource roles;
    private final BaseOperatingTaskRefMapper taskRefMapper;
    private final BaseOperatingBaseRefMapper baseRefMapper;

    public boolean isAdmin() {
        RoleView view = roles.current();
        return view != null && BaseOperatingConstants.ROLE_ADMIN.equals(view.roleKey());
    }

    public boolean isProjectOwnerOrBizOwner(ProjectRow project) {
        if (isAdmin()) {
            return true;
        }
        if (project == null) {
            return false;
        }
        String me = currentDisplayName();
        if (!OaTexts.hasText(me)) {
            return false;
        }
        Set<String> owners = new HashSet<>();
        if (OaTexts.hasText(project.pm())) {
            owners.add(OaTexts.trim(project.pm()));
        }
        owners.addAll(OaJsonb.readStrList(project.pms()));
        owners.addAll(OaJsonb.readStrList(project.bizOwners()));
        return owners.contains(me);
    }

    public boolean hasProjectSidePoint() {
        return pointGate.holds(
                BaseOperatingConstants.POINT_PROJECT_PRICE,
                BaseOperatingConstants.POINT_PROJECT_PARTY,
                BaseOperatingConstants.POINT_SETTLE_APPLY,
                BaseOperatingConstants.POINT_SETTLE_BIZ_APPROVE);
    }

    public ReadScope resolveReadScope(Long baseId, String projectCode) {
        if (isAdmin()) {
            return resolveAdminReadScope(baseId, projectCode);
        }
        if (OaTexts.hasText(projectCode)) {
            return resolveProjectReadScope(baseId, projectCode);
        }
        accessScope.requireAnyPoint(BaseOperatingConstants.POINT_VIEW, BaseOperatingConstants.POINT_TASK);
        long verifiedBaseId = accessScope.requireBaseAccess(baseId);
        return new ReadScope(null, Set.of(verifiedBaseId), false);
    }

    public void assertCanReadSettlement(BaseInternalSettlementEntity settlement) {
        if (isAdmin()) {
            return;
        }
        ProjectRow project = taskRefMapper.findProjectById(settlement.getProjectId());
        if (isProjectOwnerOrBizOwner(project) && hasProjectSidePoint()) {
            return;
        }
        if (pointGate.holds(BaseOperatingConstants.POINT_VIEW, BaseOperatingConstants.POINT_TASK)) {
            accessScope.requireBaseAccess(settlement.getBaseId());
            return;
        }
        throw BaseOperatingErrorCode.INTERNAL_SETTLE_ACCESS_DENIED.of();
    }

    public void assertCanWrite(ProjectRow project, long baseId) {
        if (isAdmin()) {
            return;
        }
        boolean projectSide = isProjectOwnerOrBizOwner(project) && hasProjectSidePoint();
        boolean baseSide = pointGate.holds(BaseOperatingConstants.POINT_TASK)
                && accessScope.current().allows(baseId);
        if (projectSide || baseSide) {
            return;
        }
        if (pointGate.holds(BaseOperatingConstants.POINT_TASK)) {
            throw BaseOperatingErrorCode.NO_BASE_ACCESS.of();
        }
        throw BaseOperatingErrorCode.INTERNAL_SETTLE_ACCESS_DENIED.of();
    }

    public boolean canEditQuietly(ProjectRow project, long baseId) {
        if (isAdmin()) {
            return true;
        }
        boolean projectSide = isProjectOwnerOrBizOwner(project) && hasProjectSidePoint();
        boolean baseSide = pointGate.holds(BaseOperatingConstants.POINT_TASK)
                && accessScope.current().allows(baseId);
        return projectSide || baseSide;
    }

    private ReadScope resolveAdminReadScope(Long baseId, String projectCode) {
        Long projectId = OaTexts.hasText(projectCode)
                ? requireProjectByCode(projectCode).id()
                : null;
        if (baseId != null) {
            requireOperatingBase(baseId);
            return new ReadScope(projectId, Set.of(baseId), true);
        }
        return new ReadScope(projectId, null, true);
    }

    private ReadScope resolveProjectReadScope(Long baseId, String projectCode) {
        ProjectRow project = requireProjectByCode(projectCode);
        boolean projectSide = isProjectOwnerOrBizOwner(project) && hasProjectSidePoint();
        if (projectSide) {
            if (baseId != null) {
                requireOperatingBase(baseId);
                return new ReadScope(project.id(), Set.of(baseId), true);
            }
            return new ReadScope(project.id(), null, true);
        }
        accessScope.requireAnyPoint(BaseOperatingConstants.POINT_VIEW, BaseOperatingConstants.POINT_TASK);
        if (baseId != null) {
            return new ReadScope(project.id(), Set.of(accessScope.requireBaseAccess(baseId)), false);
        }
        Set<Long> visible = accessScope.visibleBaseIds();
        if (visible.isEmpty()) {
            throw BaseOperatingErrorCode.NO_BASE_ACCESS.of();
        }
        return new ReadScope(project.id(), visible, false);
    }

    private ProjectRow requireProjectByCode(String projectCode) {
        return BaseOperatingErrorCode.TASK_PROJECT_NOT_FOUND
                .require(taskRefMapper.findProjectByCode(OaTexts.trim(projectCode)));
    }

    private BaseRow requireOperatingBase(long baseId) {
        BaseRow base = baseRefMapper.findBaseById(baseId);
        if (base == null || base.status() != 1 || !base.operatingEnabled()) {
            throw BaseOperatingErrorCode.BASE_NOT_ENABLED.of();
        }
        return base;
    }

    private static String currentDisplayName() {
        var actor = ActorUtils.require();
        return OaTexts.text(OaTexts.firstNonBlank(actor.nickname(), actor.username()));
    }
}
