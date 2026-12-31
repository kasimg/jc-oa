package com.jc.oa.system.auth.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.permission.RoleViewHolder;
import com.jc.oa.common.permission.UserPointsSource;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.system.entity.SysRoleEntity;
import com.jc.oa.system.entity.SysUserEntity;
import com.jc.oa.system.mapper.SysUserMapper;
import com.jc.oa.system.sysadmin.service.SysadminRoleQuery;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link UserPointsSource} 的实现: 树点 can ∪ 若依 perms, 写闸消费的唯一全集。
 *
 * <p>两套各有着落: 树点走 {@link RoleViewService} (sys_field_data 载体, 与 sysadmin/me 同源);
 * 若依 perms 走 {@link PermissionService#permissionsOf} (sys_role_menu → sys_menu.perms,
 * 实时查库保存即生效)。当前请求主体在 {@link RoleViewHolder} 请求生命周期内复用, 下一请求自然失效
 * (坚守 FA4「禁进程级缓存、改权即刻生效」)。</p>
 */
@Component
@RequiredArgsConstructor
public class UserPointsService implements UserPointsSource {

    private final RoleViewService roleViewService;
    private final PermissionService permissionService;
    private final SysUserMapper sysUserMapper;
    private final SysadminRoleQuery roleQuery;

    @Override
    @Transactional(readOnly = true)
    public List<String> pointsOf(Long userId) {
        if (userId == null) {
            return List.of();
        }
        boolean isCurrentActor = userId.equals(ActorUtils.idOrNull());
        if (isCurrentActor) {
            List<String> cached = RoleViewHolder.getPoints(userId);
            if (cached != null) {
                return cached;
            }
        }
        List<String> rolePoints = isCurrentActor
                ? roleViewService.current().points()
                : roleViewService.toView(userId).points();
        List<String> union = new ArrayList<>(rolePoints);
        union.addAll(permissionService.permissionsOf(userId));
        List<String> result = List.copyOf(new LinkedHashSet<>(union));
        if (isCurrentActor) {
            RoleViewHolder.setPoints(userId, result);
        }
        return result;
    }

    /**
     * 持点账号批量反查: 一次取启用用户、角色定义、全部用户-角色绑定与两轨持点角色集合,
     * 在内存求并集判定 (无进程级缓存, 改权下一请求即刻生效)。
     */
    @Override
    @Transactional(readOnly = true)
    public List<Long> holdersOf(String point) {
        if (!OaTexts.hasText(point)) {
            return List.of();
        }
        List<SysUserEntity> users = sysUserMapper.selectList(Wrappers.<SysUserEntity>lambdaQuery()
                .eq(SysUserEntity::getStatus, 0).orderByAsc(SysUserEntity::getId));
        if (users.isEmpty()) {
            return List.of();
        }
        Map<Long, SysRoleEntity> roleById = new LinkedHashMap<>();
        for (SysRoleEntity role : roleQuery.ordered()) {
            roleById.put(role.getId(), role);
        }
        Map<Long, List<Long>> roleIdsByUser = new LinkedHashMap<>();
        for (SysadminRoleQuery.RoleLink link : roleQuery.userRoleLinksOrdered()) {
            roleIdsByUser.computeIfAbsent(link.userId(), k -> new ArrayList<>()).add(link.roleId());
        }
        Set<Long> treeHolderRoles = new HashSet<>();
        for (SysRoleEntity role : roleById.values()) {
            if (roleQuery.resolved(role).can().contains(point)) {
                treeHolderRoles.add(role.getId());
            }
        }
        Set<Long> permHolderRoles = permissionService.roleIdsWithPerm(point);
        List<Long> out = new ArrayList<>();
        for (SysUserEntity user : users) {
            Long userId = user.getId();
            List<Long> userRoleIds = roleIdsByUser.get(userId);
            if (userRoleIds == null || userRoleIds.isEmpty()) {
                continue;
            }
            Long effectiveRoleId = userRoleIds.get(userRoleIds.size() - 1);
            if (treeHolderRoles.contains(effectiveRoleId)
                    || hasPermViaRoles(userRoleIds, roleById, permHolderRoles)) {
                out.add(userId);
            }
        }
        return List.copyOf(out);
    }

    private static boolean hasPermViaRoles(List<Long> userRoleIds, Map<Long, SysRoleEntity> roleById,
            Set<Long> permHolderRoles) {
        if (permHolderRoles.isEmpty()) {
            return false;
        }
        for (Long roleId : userRoleIds) {
            if (permHolderRoles.contains(roleId)) {
                return true;
            }
            SysRoleEntity role = roleById.get(roleId);
            if (role != null && role.getParentId() != null && permHolderRoles.contains(role.getParentId())) {
                return true;
            }
        }
        return false;
    }
}
