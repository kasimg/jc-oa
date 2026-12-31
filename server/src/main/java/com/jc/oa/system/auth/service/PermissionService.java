package com.jc.oa.system.auth.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.system.entity.SysMenuEntity;
import com.jc.oa.system.entity.SysRoleEntity;
import com.jc.oa.system.entity.SysRoleMenuEntity;
import com.jc.oa.system.entity.SysUserRoleEntity;
import com.jc.oa.system.mapper.SysMenuMapper;
import com.jc.oa.system.mapper.SysRoleMapper;
import com.jc.oa.system.mapper.SysRoleMenuMapper;
import com.jc.oa.system.mapper.SysUserRoleMapper;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 权限点计算 (BR-SYS-5/8): 用户→角色→(父角色并集, 单级)→菜单权限点。
 * 每次鉴权实时查库 (保存即生效, 不要求重新登录); 操作人上下文由 AuthContextFilter 提供。
 * bean 名 "perm" 供 @PreAuthorize("@perm.has('xxx')") 使用。
 */
@Component("perm")
@RequiredArgsConstructor
public class PermissionService {

    private final SysUserRoleMapper sysUserRoleMapper;
    private final SysRoleMapper sysRoleMapper;
    private final SysRoleMenuMapper sysRoleMenuMapper;
    private final SysMenuMapper sysMenuMapper;

    @Transactional(readOnly = true)
    public List<String> permissionsOf(Long userId) {
        List<SysUserRoleEntity> links = sysUserRoleMapper.selectList(
                Wrappers.<SysUserRoleEntity>lambdaQuery().eq(SysUserRoleEntity::getUserId, userId));
        if (links.isEmpty()) {
            return List.of();
        }
        Set<Long> roleIds = new HashSet<>();
        for (SysUserRoleEntity link : links) {
            roleIds.add(link.getRoleId());
        }
        // BR-SYS-8 单级继承: 父角色权限并入 (父不再上溯)
        for (Long roleId : new ArrayList<>(roleIds)) {
            SysRoleEntity role = sysRoleMapper.selectById(roleId);
            if (role != null && role.getParentId() != null) {
                roleIds.add(role.getParentId());
            }
        }
        List<SysRoleMenuEntity> roleMenus = sysRoleMenuMapper.selectList(
                Wrappers.<SysRoleMenuEntity>lambdaQuery().in(SysRoleMenuEntity::getRoleId, roleIds));
        if (roleMenus.isEmpty()) {
            return List.of();
        }
        Set<Long> menuIds = new HashSet<>();
        for (SysRoleMenuEntity rm : roleMenus) {
            menuIds.add(rm.getMenuId());
        }
        List<SysMenuEntity> menus = sysMenuMapper.selectBatchIds(menuIds);
        return menus.stream()
                .filter(m -> m.getStatus() == null || m.getStatus() == 0)
                .map(SysMenuEntity::getPerms)
                .filter(p -> p != null && !p.isBlank())
                .distinct()
                .toList();
    }

    /** @PreAuthorize("@perm.has('system:user:list')") 入口 */
    public boolean has(String perm) {
        Long userId = ActorUtils.idOrNull();
        return userId != null && permissionsOf(userId).contains(perm);
    }

    /** 用户角色 key 集 (含父角色并入, BR-SYS-8 单级; 与 permissionsOf 同一遍角色解析) —
     */
    @Transactional(readOnly = true)
    public List<String> roleKeysOf(Long userId) {
        List<SysUserRoleEntity> links = sysUserRoleMapper.selectList(
                Wrappers.<SysUserRoleEntity>lambdaQuery().eq(SysUserRoleEntity::getUserId, userId));
        if (links.isEmpty()) {
            return List.of();
        }
        Set<Long> roleIds = new HashSet<>();
        for (SysUserRoleEntity link : links) {
            roleIds.add(link.getRoleId());
        }
        for (Long roleId : new ArrayList<>(roleIds)) {
            SysRoleEntity role = sysRoleMapper.selectById(roleId);
            if (role != null && role.getParentId() != null) {
                roleIds.add(role.getParentId());
            }
        }
        return sysRoleMapper.selectBatchIds(roleIds).stream()
                .map(SysRoleEntity::getRoleKey)
                .filter(k -> k != null && !k.isBlank())
                .distinct()
                .toList();
    }

    /** 批量反查: 直接挂载指定启用菜单权限点的角色 ID 集合 (供 UserPointsService.holdersOf 批量判定) */
    @Transactional(readOnly = true)
    public Set<Long> roleIdsWithPerm(String perm) {
        if (perm == null || perm.isBlank()) {
            return Set.of();
        }
        List<SysMenuEntity> menus = sysMenuMapper.selectList(
                Wrappers.<SysMenuEntity>lambdaQuery()
                        .eq(SysMenuEntity::getPerms, perm)
                        .and(w -> w.isNull(SysMenuEntity::getStatus).or().eq(SysMenuEntity::getStatus, 0)));
        if (menus.isEmpty()) {
            return Set.of();
        }
        Set<Long> menuIds = new HashSet<>();
        for (SysMenuEntity menu : menus) {
            menuIds.add(menu.getId());
        }
        List<SysRoleMenuEntity> roleMenus = sysRoleMenuMapper.selectList(
                Wrappers.<SysRoleMenuEntity>lambdaQuery().in(SysRoleMenuEntity::getMenuId, menuIds));
        Set<Long> roleIds = new HashSet<>();
        for (SysRoleMenuEntity rm : roleMenus) {
            roleIds.add(rm.getRoleId());
        }
        return roleIds;
    }
}
