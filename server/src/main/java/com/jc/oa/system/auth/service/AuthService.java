package com.jc.oa.system.auth.service;

import com.jc.oa.common.base.OaTime;
import com.jc.oa.system.SystemConstants;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.web.BizException;
import com.jc.oa.system.auth.AuthProps;
import com.jc.oa.system.auth.SysAuthErrorCode;
import com.jc.oa.system.auth.dto.MeView;
import com.jc.oa.system.entity.SysLoginLogEntity;
import com.jc.oa.system.entity.SysUserEntity;
import com.jc.oa.system.mapper.SysLoginLogMapper;
import com.jc.oa.system.mapper.SysUserMapper;
import jakarta.servlet.http.HttpServletRequest;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 认证服务 (BR-SYS-2 登录 + 工程细化 §11.4/§11.5 技术条款)。
 * 防爆破: DB 计数 (sys_user.pwd_wrong_count), 失败 5 次锁 15min, 不引 Redis;
 * 凭证错误统一 SYS-0001, 不区分账号不存在/密码错误 (防账号枚举;
 * user==null 走 DUMMY_PASSWORD_HASH 桩, matches 照跑不短路泄账号存在性)。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    /** 密码规则: ≥8 位, 含字母+数字 (§11.5) */
    public static final Pattern PASSWORD_RULE = Pattern.compile(SystemConstants.RE_PASSWORD);

    private final SysUserMapper sysUserMapper;
    private final SysLoginLogMapper sysLoginLogMapper;
    private final PasswordEncoder passwordEncoder;
    private final PermissionService permissionService;
    private final AuthProps authProps;

    /** 登录 (BR-SYS-2): 校验 → 防爆破计数 → 会话主体由 controller 经 SecuritySessionService 建立。
     */
    @Transactional(noRollbackFor = BizException.class)
    public SysUserEntity login(String username, String rawPassword, HttpServletRequest request) {
        SysUserEntity user = sysUserMapper.selectOne(
                Wrappers.<SysUserEntity>lambdaQuery().eq(SysUserEntity::getUsername, username));
        if (user != null && isLocked(user)) {
            insertLoginLog(username, request, false, SystemConstants.LOGIN_LOCKED);
            throw SysAuthErrorCode.ACCOUNT_LOCKED.of();
        }
        String storedHash = user == null ? SystemConstants.DUMMY_PASSWORD_HASH : user.getPassword();
        if (!passwordEncoder.matches(rawPassword, storedHash)) {
            registerFailure(user, username, request);
            throw SysAuthErrorCode.BAD_CREDENTIALS.of();
        }
        if (user.getStatus() == null || user.getStatus() != SystemConstants.USER_STATUS_ENABLED) {
            insertLoginLog(username, request, false, SystemConstants.LOGIN_DISABLED);
            throw SysAuthErrorCode.ACCOUNT_DISABLED.of();
        }
        registerSuccess(user, request);
        return user;
    }

    /** 本人改密: 校验原密码与规则, 成功后清除首登标记 (§11.4/§11.5) */
    @Transactional
    public void changePassword(Long userId, String oldPassword, String newPassword) {
        SysUserEntity user = sysUserMapper.selectById(userId);
        if (user == null || !passwordEncoder.matches(oldPassword, user.getPassword())) {
            throw SysAuthErrorCode.WRONG_OLD_PASSWORD.of();
        }
        if (!PASSWORD_RULE.matcher(newPassword).matches()) {
            throw SysAuthErrorCode.WEAK_PASSWORD.of();
        }
        user.setPassword(passwordEncoder.encode(newPassword));
        user.setMustChangePassword(false);
        sysUserMapper.updateById(user);
        log.info(SystemConstants.LOG_PWD_CHANGED, userId);
    }

    /** 当前用户信息 (me): 按 id 重读, 保证停用/改密状态即时生效; 权限点含角色继承并集 */
    @Transactional(readOnly = true)
    public MeView me(Long userId) {
        SysUserEntity user = SysAuthErrorCode.BAD_CREDENTIALS.require(sysUserMapper.selectById(userId));
        return new MeView(user.getId(), user.getUsername(), user.getNickname(),
                Boolean.TRUE.equals(user.getMustChangePassword()),
                permissionService.permissionsOf(user.getId()));
    }

    private boolean isLocked(SysUserEntity user) {
        return user.getLockedUntil() != null && user.getLockedUntil().isAfter(OaTime.now());
    }

    private void registerFailure(SysUserEntity user, String username, HttpServletRequest request) {
        if (user == null) {
            insertLoginLog(username, request, false, SystemConstants.LOGIN_BAD_PASSWORD);
            return;
        }
        int wrong = user.getPwdWrongCount() == null ? 1 : user.getPwdWrongCount() + 1;
        user.setPwdWrongCount(wrong);
        if (wrong >= authProps.maxWrongCount()) {
            user.setLockedUntil(OaTime.now().plusMinutes(authProps.lockMinutes()));
            user.setPwdWrongCount(0);
            log.warn(SystemConstants.LOG_LOCKED_WARN, authProps.maxWrongCount(), username);
        }
        sysUserMapper.updateById(user);
        insertLoginLog(username, request, false,
                wrong >= authProps.maxWrongCount() ? SystemConstants.LOGIN_LOCKED_OUT : SystemConstants.LOGIN_BAD_PASSWORD);
    }

    private void registerSuccess(SysUserEntity user, HttpServletRequest request) {
        user.setPwdWrongCount(0);
        user.setLockedUntil(null);
        user.setLoginIp(request.getRemoteAddr());
        user.setLoginAt(OaTime.now());
        sysUserMapper.updateById(user);
        insertLoginLog(user.getUsername(), request, true, SystemConstants.LOGIN_OK);
    }

    private void insertLoginLog(String username, HttpServletRequest request, boolean ok, String msg) {
        SysLoginLogEntity row = new SysLoginLogEntity();
        row.setUsername(username);
        row.setOperIp(request.getRemoteAddr());
        row.setStatus(ok ? 0 : 1);
        row.setMsg(msg);
        sysLoginLogMapper.insert(row);
    }
}
