package com.jc.oa.system.sysadmin.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 人事域账号联动窄窗口 (2026-11-07 数据域清欠期④, 总纲 19d 门面清单制): 人事侧只用「岗位变更后换绑角色」
 * 与「离职停号/复职启号」四个动作, 不整类开放 {@link PostRoleLinkWriteService} (含岗位→角色映射维护)
 * 与 {@link SysUserStatusWriteService}。纯委托, 语义不变; 默认传播 = 与人事调用方同事务。
 */
@Service
@RequiredArgsConstructor
public class SysAccountLinkWriteService {

    private final PostRoleLinkWriteService postRoleLinkService;
    private final SysUserStatusWriteService userStatusWriteService;

    /** 员工岗位变更后按新岗位换绑角色 (口径见 PostRoleLinkWriteService#syncPostChanged) */
    @Transactional
    public void syncPostChanged(Long userId, long employeeId, Long newPostId, String source) {
        postRoleLinkService.syncPostChanged(userId, employeeId, newPostId, source);
    }

    /** 真换岗才联动的便捷口 (口径见 PostRoleLinkWriteService#syncIfPostMoved) */
    @Transactional
    public void syncIfPostMoved(Long userId, long employeeId, Long oldPostId, Long newPostId, String source) {
        postRoleLinkService.syncIfPostMoved(userId, employeeId, oldPostId, newPostId, source);
    }

    /** 离职停号 (口径见 SysUserStatusWriteService#disable) */
    @Transactional
    public void disableUser(long userId) {
        userStatusWriteService.disable(userId);
    }

    /** 复职启号 (口径见 SysUserStatusWriteService#enable) */
    @Transactional
    public void enableUser(long userId) {
        userStatusWriteService.enable(userId);
    }
}
