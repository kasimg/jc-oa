package com.jc.oa.system.auth.service;

import com.jc.oa.common.permission.UserPointsSource;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.system.entity.SysUserEntity;
import com.jc.oa.system.mapper.SysUserMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link UserPointsSource} 的实现: 树点 can ∪ 若依 perms, 写闸消费的唯一全集。
 *
 * <p>两套各有着落: 树点走 {@link RoleViewService} (sys_field_data 载体, 与 sysadmin/me 同源);
 * 若依 perms 走 {@link PermissionService#permissionsOf} (sys_role_menu → sys_menu.perms,
 * 实时查库保存即生效)。每次写请求现查 —— 写频率低, 换「改权限不要求重新登录」语义。</p>
 */
@Component
@RequiredArgsConstructor
public class UserPointsService implements UserPointsSource {

    private final RoleViewService roleViewService;
    private final PermissionService permissionService;
    private final SysUserMapper sysUserMapper;

    @Override
    @Transactional(readOnly = true)
    public List<String> pointsOf(Long userId) {
        if (userId == null) {
            return List.of();
        }
        List<String> union = new ArrayList<>(roleViewService.toView(userId).points());
        union.addAll(permissionService.permissionsOf(userId));
        return List.copyOf(new LinkedHashSet<>(union));
    }

    /**
     * 持点账号: 逐个启用账号现算有效点集。账号量级小 (系统管理单页), 且权限变更即时生效;
     * 不引入「角色→人」反查缓存, 免得改权限后通知还发给旧持有人。
     */
    @Override
    @Transactional(readOnly = true)
    public List<Long> holdersOf(String point) {
        if (!OaTexts.hasText(point)) {
            return List.of();
        }
        List<Long> out = new ArrayList<>();
        for (SysUserEntity user : sysUserMapper.selectList(Wrappers.<SysUserEntity>lambdaQuery()
                .eq(SysUserEntity::getStatus, 0).orderByAsc(SysUserEntity::getId))) {
            if (pointsOf(user.getId()).contains(point)) {
                out.add(user.getId());
            }
        }
        return List.copyOf(out);
    }
}
