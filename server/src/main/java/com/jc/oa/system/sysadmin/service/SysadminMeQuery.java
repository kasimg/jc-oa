package com.jc.oa.system.sysadmin.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.system.entity.SysRoleEntity;
import com.jc.oa.system.sysadmin.SysadminConstants;
import com.jc.oa.system.sysadmin.dto.SysadminReadView.EntryResponse;
import com.jc.oa.system.sysadmin.dto.SysadminReadView.SysadminMeView;
import com.jc.oa.system.sysadmin.dto.SysadminReadView.MeRole;
import com.jc.oa.system.sysadmin.dto.SysadminReadView.MeUser;
import com.jc.oa.system.sysadmin.dto.SysadminReadView.Resolved;
import java.util.List;
import java.util.Map;
import com.jc.oa.common.config.OaProps;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import com.jc.oa.system.SystemConstants;
import com.jc.oa.common.base.OaTexts;

/**
 * 权限上下文读映射 (契约 §1-D me / §1-E entry) —— 原站把这一坨塞在 {@code POST /api/login} 里,
 * 本仓登录链已由底座冻结为「建会话 + 最小身份」, 故权限上下文单开 {@code GET /api/sysadmin/me} (§5-B1)。
 *
 * <p>抓包要点: {@code user.mustChangePwd} (非底座 me 的 mustChangePassword)、
 * {@code role.menus=["*"]} 仅管理员、{@code custVisible} = 有效点集含 {@code page:customers}、
 * {@code writable} 是代码级写目录 (其余 8 基线待裁决返回 [])。</p>
 */
@Component
@RequiredArgsConstructor
public class SysadminMeQuery {

    private static final String PAGE_CUSTOMERS = SystemConstants.PAGE_PREFIX + SystemConstants.KEY_CUSTOMERS;

    private final SysadminUserQuery userQuery;
    private final SysadminRoleQuery roleQuery;
    private final OaProps oaProps;

    public SysadminMeView me(Long userId) {
        var user = userQuery.require(userId);
        Long roleId = roleQuery.effectiveRoleByUser().get(userId);
        SysRoleEntity role = roleId == null ? null : roleQuery.ordered().stream()
                .filter(x -> x.getId().equals(roleId)).findFirst().orElse(null);
        MeRole meRole = role == null ? emptyRole() : toMeRole(role);
        return new SysadminMeView(
                new MeUser(user.getId().intValue(), user.getUsername(),
                        OaTexts.text(user.getNickname()),
                        role == null ? EMPTY : role.getRoleKey(),
                        user.getUserType() != null && user.getUserType() == 1 ? SystemConstants.USER_TYPE_SUPPLIER : SystemConstants.USER_TYPE_INTERNAL,
                        null, SysadminFormat.isoUtc(user.getLoginAt()),
                        Boolean.TRUE.equals(user.getMustChangePassword())),
                meRole, roleQuery.menuMatrix(), roleQuery.roleNames(),
                writableOf(meRole.code()), visibleCustomers(role));
    }

    /** 原站前后端同端口, 本仓分离; 端口仅诊断回显用, 前端不消费 (§5-B6) */
    public EntryResponse entry() {
        return new EntryResponse(false, oaProps.apiPort(), oaProps.apiPort());
    }

    private boolean visibleCustomers(SysRoleEntity role) {
        return role != null && roleQuery.effectivePoints(role).contains(PAGE_CUSTOMERS);
    }

    private MeRole toMeRole(SysRoleEntity role) {
        Resolved resolved = roleQuery.resolved(role);
        return new MeRole(resolved.code(), resolved.base(), resolved.name(), resolved.money(),
                resolved.scope(), resolved.can(), resolved.menus());
    }

    private MeRole emptyRole() {
        return new MeRole(EMPTY, EMPTY, EMPTY, false, PermissionConstants.SCOPE_SELF, List.of(), List.of());
    }

    private List<String> writableOf(String roleKey) {
        if (SysadminConstants.ADMIN_ROLE.equals(roleKey)) {
            return SysadminConstants.WRITABLE_ADMIN;
        }
        if (SysadminConstants.SUPPLIER_ROLE.equals(roleKey)) {
            return SysadminConstants.WRITABLE_SUPPLIER;
        }
        return SysadminConstants.WRITABLE_NONE;
    }

    /** menuMatrix 单角色视图 (集成测试逐键比对抓包 11 行用) */
    public Map<String, List<String>> matrix() {
        return roleQuery.menuMatrix();
    }
}
