package com.jc.oa.system.sysadmin.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.system.entity.SysPostRoleEntity;
import com.jc.oa.system.entity.SysRoleEntity;
import com.jc.oa.system.entity.SysUserRoleEntity;
import com.jc.oa.system.mapper.SysPostRoleMapper;
import com.jc.oa.system.mapper.SysUserRoleMapper;
import com.jc.oa.system.sysadmin.SysadminConstants;
import com.jc.oa.system.sysadmin.dto.SysadminReadView;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 岗位→角色联动写门面 (刀2, 2026-11-01): sys_post_role 一岗一角色映射的维护与消费。
 * hros 域 (岗位主档维护 + 岗位变更钩子) 只调本门面, sys_user_role / sys_oper_log /
 * 载体 logs 的写入全收在本域 —— hros→system 单向依赖 (供应商门户 → ensureRole 先例方向)。
 *
 * <p>映射维护: 岗位主档页「对应角色」(写闸 {@code act:org.position.role}, 仅管理员+总经办),
 * 校验红线 = 预置角色 (SYS-0119) / 停用角色 (SYS-0120) 不可映射; 留痕 sys_oper_log 授权面
 * (type 4, 字段词自含岗位名)。</p>
 *
 * <p>联动换绑: 人事岗位变更 (异动确认/花名册编辑/办理入职/岗位合并/账号绑定) 后调
 * {@link #syncPostChanged} —— 新岗位无映射 = 保持现状不动 (设计点 3); 有映射 = 照
 * {@code SysadminUserService.rebindRole} 同款物理删 sys_user_role 再插一 (同角色幂等),
 * ±diff 双落 sys_oper_log (type 2, user-update 换绑先例) + sysadmin.account 载体 logs;
 * 无账号员工只记日志不换绑 (设计点 5, 目标角色词后缀标注, 建号绑定钩子随后补上)。</p>
 */
@Service
@RequiredArgsConstructor
public class PostRoleLinkWriteService {

    private final SysPostRoleMapper postRoleMapper;
    private final SysUserRoleMapper sysUserRoleMapper;
    private final SysadminRoleQuery roleQuery;
    private final SysadminStore store;
    private final PostRoleLinkValidator validator;

    /** 映射维护结果 (岗位 history 由 org 调用方落, 需要新旧角色名拼中文句) */
    public record MappingChange(boolean changed, String fromName, String toName) {
    }

    /**
     * 保存岗位对应角色 (岗位主档页「对应角色」): roleKey 空 = 清映射。
     * 集合语义无变化 (同角色/清空空映射) 幂等零留痕; 校验失败写库前整体拒绝。
     */
    @Transactional
    public MappingChange saveMapping(long postId, String postName, String roleKey) {
        SysRoleEntity target = null;
        if (OaTexts.hasText(roleKey)) {
            target = requireMappableRole(roleQuery.requireByKey(OaTexts.trim(roleKey)));
        }
        SysPostRoleEntity current = currentOf(postId);
        String fromName = roleNameOf(current == null ? null : current.getRoleId());
        String toName = target == null ? EMPTY : OaTexts.text(target.getName());
        Long targetId = target == null ? null : target.getId();
        if (current == null && target == null) {
            return new MappingChange(false, fromName, toName);
        }
        if (current != null && eq(current.getRoleId(), targetId)) {
            return new MappingChange(false, fromName, toName);
        }
        if (current == null) {
            SysPostRoleEntity row = new SysPostRoleEntity();
            row.setPostId(postId);
            row.setRoleId(targetId);
            postRoleMapper.insert(row);
        } else if (target == null) {
            postRoleMapper.deleteById(current.getId());
        } else {
            current.setRoleId(targetId);
            postRoleMapper.updateById(current);
        }
        store.appendOperLog(SysadminConstants.POST_ROLE_URL, 4, SysadminFormat.operParam(
                String.format(SysadminConstants.FMT_POST_ROLE_MAP_FIELD, OaTexts.text(postName)),
                fromName, toName));
        return new MappingChange(true, fromName, toName);
    }

    /** 映射资格红线外置 (PostRoleLinkValidator, 红线 I 节 24): 非预置 + 未停用 */
    private SysRoleEntity requireMappableRole(SysRoleEntity role) {
        validator.requireMappable(role);
        return role;
    }

    /**
     * 联动钩子唯一入口: 员工岗位变更后按新岗位换绑角色。
     * userId 空 = 无账号, 只落 sys_oper_log 一行 (员工资源口径 url); 同角色幂等零行。
     */
    @Transactional
    public void syncPostChanged(Long userId, long employeeId, Long newPostId, String source) {
        if (newPostId == null) {
            return;
        }        SysPostRoleEntity mapping = currentOf(newPostId);
        if (mapping == null) {
            return;
        }
        SysRoleEntity target = requireLiveRole(mapping.getRoleId());
        if (target == null) {
            return;
        }
        String field = String.format(SysadminConstants.FMT_POST_ROLE_FIELD, source);
        String targetName = OaTexts.text(target.getName());
        if (userId == null) {
            store.appendOperLog(String.format(SysadminConstants.FMT_POST_ROLE_EMP_URL, employeeId),
                    2, SysadminFormat.operParam(field, EMPTY,
                            String.format(SysadminConstants.FMT_POST_ROLE_NO_ACCOUNT, targetName)));
            return;
        }
        Long currentRoleId = currentBoundRole(userId);
        if (eq(currentRoleId, target.getId())) {
            return;
        }
        bindRole(userId, target.getId());
        String fromName = roleNameOf(currentRoleId);
        store.appendAccountLog(userId, new SysadminReadView.UserLog(SysadminFormat.nowMinute(),
                store.operatorName(), field, fromName, targetName));
        store.appendOperLog(String.format(SysadminConstants.FMT_POST_ROLE_USER_URL, userId), 2,
                SysadminFormat.operParam(field, fromName, targetName));
    }

    /**
     * 花名册编辑便捷口 (键未传/清岗位/同值 = 零动作, 真换岗才联动): 调用方一行接入,
     * 判定收门面 — 编辑服务文件贴 Checkstyle 300 行上限。
     */
    @Transactional
    public void syncIfPostMoved(Long userId, long employeeId, Long oldPostId, Long newPostId,
            String source) {
        if (newPostId != null && !newPostId.equals(oldPostId)) {
            syncPostChanged(userId, employeeId, newPostId, source);
        }
    }

    /** 岗位当前映射行 (可空; @TableLogic 自动滤已删) */
    private SysPostRoleEntity currentOf(long postId) {
        return postRoleMapper.selectOne(Wrappers.<SysPostRoleEntity>lambdaQuery()
                .eq(SysPostRoleEntity::getPostId, postId));
    }

    /** 联动防御: 映射角色已删/停用/预置 = 视同无映射 (维护面已拦新增, 残留不放大) */
    private SysRoleEntity requireLiveRole(long roleId) {
        SysRoleEntity role = roleQuery.ordered().stream()
                .filter(r -> r.getId() == roleId).findFirst().orElse(null);
        if (role == null || Boolean.TRUE.equals(role.getIsPreset())
                || (role.getStatus() != null && role.getStatus() != 0)) {
            return null;
        }
        return role;
    }

    /** 账号当前绑定角色 id (一期单选, 多行防御取首行; 无绑定 = null) */
    private Long currentBoundRole(long userId) {
        List<SysUserRoleEntity> rows = sysUserRoleMapper.selectList(
                Wrappers.<SysUserRoleEntity>lambdaQuery().eq(SysUserRoleEntity::getUserId, userId));
        return rows.isEmpty() ? null : rows.get(0).getRoleId();
    }

    /** 换绑: 先清该账号既有绑定再插一行 (SysadminUserService.bindRole 同款, 物理删是唯一自洽解) */
    private void bindRole(long userId, long roleId) {
        // append-only-ok: 换绑物理删 (SysadminUserService.bindRole 同款, 物理删是唯一自洽解)
        sysUserRoleMapper.delete(Wrappers.<SysUserRoleEntity>lambdaQuery()
                .eq(SysUserRoleEntity::getUserId, userId));
        SysUserRoleEntity link = new SysUserRoleEntity();
        link.setUserId(userId);
        link.setRoleId(roleId);
        sysUserRoleMapper.insert(link);
    }

    /** 角色名 (ordered 全量小表线性找, 联动单次调用频度低; 无绑定/查无 = 空串) */
    private String roleNameOf(Long roleId) {
        if (roleId == null) {
            return EMPTY;
        }
        return roleQuery.ordered().stream().filter(r -> eq(r.getId(), roleId))
                .map(r -> OaTexts.text(r.getName())).findFirst().orElse(EMPTY);
    }

    private static boolean eq(Long a, Long b) {
        return a == null ? b == null : a.equals(b);
    }
}
