package com.jc.oa.system.sysadmin.service;

import com.jc.oa.system.SystemConstants;
import com.jc.oa.system.entity.SysUserEntity;
import com.jc.oa.system.mapper.SysUserMapper;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 登录账号停启写服务 (审批完结联动刀 2026-11-04): 离职终态停账号 + 清在途会话, 撤销恢复。
 * sys_user 写权单源在本域 (人事域只传 userId, 总纲 19b 跨域数据访问闸) ——
 * session 不每请求查库 (LoginPrincipal 常驻 spring_session, principal_name=username),
 * 停用须逐个 deleteById 才对已登录会话即时生效; 恢复不动 session。
 * @Transactional(REQUIRED): 恒 join 调用方事务 (人事 confirm/日巡/回写 handler 均同事务), 失败随调用方回滚;
 * 裸调兜底自开 (事务边界刀 2026-11-07, 红线 19c)。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SysUserStatusWriteService {

    private final SysUserMapper sysUserMapper;
    private final SysUserStatusValidator statusValidator;
    private final FindByIndexNameSessionRepository<? extends Session> sessionRepository;

    /** 停用账号 + 清全部在途会话 (下次请求 401, 重登被 ACCOUNT_DISABLED 拒); 已停用幂等不动 */
    @Transactional
    public void disable(long userId) {
        SysUserEntity user = statusValidator.requireUser(userId);
        if (!isEnabled(user)) {
            return;
        }
        user.setStatus(SystemConstants.USER_STATUS_DISABLED);
        sysUserMapper.updateById(user);
        purgeSessions(user.getUsername());
        log.info(SystemConstants.LOG_STATUS_DISABLED, user.getUsername());
    }

    /** 恢复账号 status=0 (幂等; 已启用不动) */
    @Transactional
    public void enable(long userId) {
        SysUserEntity user = statusValidator.requireUser(userId);
        if (isEnabled(user)) {
            return;
        }
        user.setStatus(SystemConstants.USER_STATUS_ENABLED);
        sysUserMapper.updateById(user);
        log.info(SystemConstants.LOG_STATUS_ENABLED, user.getUsername());
    }

    private static boolean isEnabled(SysUserEntity user) {
        return user.getStatus() == null || user.getStatus() == SystemConstants.USER_STATUS_ENABLED;
    }

    /** 清该账号全部在途会话 (spring_session 按 principal_name 索引; principal=LoginPrincipal.username) */
    private void purgeSessions(String username) {
        Map<String, ? extends Session> sessions =
                sessionRepository.findByPrincipalName(username);
        sessions.keySet().forEach(sessionRepository::deleteById);
        log.info(SystemConstants.LOG_STATUS_SESSIONS_PURGED, username, sessions.size());
    }
}
