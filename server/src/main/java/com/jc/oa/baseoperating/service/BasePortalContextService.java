package com.jc.oa.baseoperating.service;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.mapper.BaseOperatingBaseRefMapper;
import com.jc.oa.baseoperating.mapping.BaseOperatingMapping;
import com.jc.oa.baseoperating.mapping.BaseOperatingMapping.BaseOptionView;
import com.jc.oa.baseoperating.service.BaseAccessScopeService.BaseAccessScope;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地门户上下文服务（ADR 0031）：
 * 返回当前账号在 (zone=2, base_id) 隔离口径下的已启用基地列表、是否多基地可切换、
 * 门户角色（employee / task_leader / base_manager / hq_multi）与权限点清单。
 *
 * <p>越权校验：若前端携带 requestedBaseId，强制经 {@link BaseAccessScopeService#requireBaseAccess(Long)}
 * 做服务端 fail-closed 拦截，绝不允许伪造或越权切换基地。</p>
 */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class BasePortalContextService {

    /** 基地门户上下文视图 */
    public record BasePortalContextView(String scopeMode, boolean canSwitchBase,
            Long defaultBaseId, String portalRole, List<BaseOptionView> bases,
            List<String> permissions, int zone) {
    }

    private final BaseAccessScopeService accessScope;
    private final BaseOperatingBaseRefMapper baseRefMapper;
    private final RoleViewSource roles;

    public BasePortalContextView context(Long requestedBaseId) {
        if (requestedBaseId != null) {
            accessScope.requireBaseAccess(requestedBaseId);
        }
        BaseAccessScope scope = accessScope.current();
        if (scope == null || scope.isEmpty()) {
            return new BasePortalContextView(
                    BaseOperatingConstants.SCOPE_NONE,
                    false,
                    null,
                    BaseOperatingConstants.PORTAL_ROLE_EMPLOYEE,
                    List.of(),
                    List.of(),
                    BaseOperatingConstants.PORTAL_ZONE);
        }

        Set<Long> allowed = scope.allowedBaseIds();
        List<BaseOptionView> bases = baseRefMapper.allBases().stream()
                .filter(b -> b.operatingEnabled() && allowed.contains(b.id()))
                .map(BaseOperatingMapping::baseOption)
                .toList();

        boolean canSwitch = scope.allEnabledBases() || bases.size() > 1;
        Long defaultBaseId = resolveDefaultBaseId(requestedBaseId, scope.ownBaseId(), allowed, bases);

        RoleView roleView = roles.current();
        List<String> permissions = (roleView == null || roleView.points() == null)
                ? List.of()
                : List.copyOf(roleView.points());
        String portalRole = derivePortalRole(scope, permissions);

        return new BasePortalContextView(
                scope.scopeMode(),
                canSwitch,
                defaultBaseId,
                portalRole,
                bases,
                permissions,
                BaseOperatingConstants.PORTAL_ZONE);
    }

    private static Long resolveDefaultBaseId(Long requestedBaseId, Long ownBaseId,
            Set<Long> allowed, List<BaseOptionView> bases) {
        if (requestedBaseId != null && allowed.contains(requestedBaseId)) {
            return requestedBaseId;
        }
        if (ownBaseId != null && allowed.contains(ownBaseId)) {
            return ownBaseId;
        }
        return bases.isEmpty() ? null : bases.get(0).id();
    }

    private static String derivePortalRole(BaseAccessScope scope, List<String> permissions) {
        if (scope.allEnabledBases() || BaseOperatingConstants.SCOPE_SPECIFIED.equals(scope.scopeMode())) {
            return BaseOperatingConstants.PORTAL_ROLE_HQ_MULTI;
        }
        if (hasAny(permissions,
                BaseOperatingConstants.POINT_PAYROLL,
                BaseOperatingConstants.POINT_PAYCONFIRM,
                BaseOperatingConstants.POINT_EXPENSE,
                BaseOperatingConstants.POINT_PAYMENT)) {
            return BaseOperatingConstants.PORTAL_ROLE_BASE_MANAGER;
        }
        if (hasAny(permissions,
                BaseOperatingConstants.POINT_TASK,
                BaseOperatingConstants.POINT_LEGACY_TASK_MANAGE)) {
            return BaseOperatingConstants.PORTAL_ROLE_TASK_LEADER;
        }
        return BaseOperatingConstants.PORTAL_ROLE_EMPLOYEE;
    }

    private static boolean hasAny(List<String> permissions, String... targets) {
        for (String target : targets) {
            if (permissions.contains(target)) {
                return true;
            }
        }
        return false;
    }
}
