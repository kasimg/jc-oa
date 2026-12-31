package com.jc.oa.system.sysadmin.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.system.entity.SysUserEntity;
import com.jc.oa.system.mapper.SysUserMapper;
import com.jc.oa.system.sysadmin.SysadminConstants;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 供应商门户账号窗口 (数据域清欠期④包A): sys_user 供应商账号读写收进本域的唯一开口 ——
 * 门户开户 (激活 upsert)、改密、登录失败计数/锁定都在窗口内做, 消费域 supplier 只注入本窗口,
 * 不再直触 SysUserEntity/SysUserMapper/SysadminUserService/SysadminRoleQuery (总纲 19b/19d)。
 * 窄窗口: 不开放管理员建号与任意改密; 密码哈希不出本域 (比对在窗口内做, 消费域只传明文)。
 * 锁定策略 (阈值/时长/告警) 单源在消费域 SupplierPortalProps, 窗口只按算好的值落列。
 */
@Service
@RequiredArgsConstructor
public class SysPortalAccountWriteService {

    private final SysUserMapper sysUserMapper;
    private final SysadminUserService sysadminUserService;
    private final SysadminRoleQuery roleQuery;
    private final PasswordEncoder passwordEncoder;
    private final SysUserStatusWriteService statusWriteService;

    /** 门户账号行投影 (只给门户用得到的列; 不放密码哈希) */
    public record PortalAccount(long id, String username, String nickname, Integer status,
            Integer pwdWrongCount, LocalDateTime lockedUntil, Boolean mustChangePassword) {
    }

    /** 账号行是否已存在 (inviteInfo 的「已激活」判定: 激活 upsert 与管理员建号/重置都落此表, 有行即密码已设) */
    @Transactional(readOnly = true)
    public boolean exists(String username) {
        return sysUserMapper.selectCount(Wrappers.<SysUserEntity>lambdaQuery()
                .eq(SysUserEntity::getUsername, username)) > 0;
    }

    /** 按 username 取账号行; 查不到返回 null */
    @Transactional(readOnly = true)
    public PortalAccount find(String username) {
        SysUserEntity user = sysUserMapper.selectOne(Wrappers.<SysUserEntity>lambdaQuery()
                .eq(SysUserEntity::getUsername, username));
        return user == null ? null : toAccount(user);
    }

    /** 密码比对在窗口内做 (BCrypt 哈希不出本域); 行已不存在 = 不匹配 */
    @Transactional(readOnly = true)
    public boolean passwordMatches(long userId, String rawPassword) {
        SysUserEntity user = sysUserMapper.selectById(userId);
        return user != null && passwordEncoder.matches(rawPassword, user.getPassword());
    }

    /** 登录失败落列结果: 已锁定(不改计数/锁时点) / 本次触发锁定 / 仅累加 */
    public enum FailureOutcome {
        RECORDED,
        LOCKED_NOW,
        ALREADY_LOCKED
    }

    /**
     * 并发安全登录失败落列: 事务内 FOR UPDATE 锁定目标账号行后重读错密次数与锁定时点。
     * 若账号已处于锁定期内则原样保留 locked_until 与计数, 不覆盖解锁。
     */
    @Transactional
    public FailureOutcome recordLoginFailureLocked(long userId, int maxWrongCount, long lockMinutes,
            LocalDateTime now) {
        SysUserEntity locked = sysUserMapper.selectByIdForUpdate(userId);
        if (locked == null) {
            return FailureOutcome.RECORDED;
        }
        if (locked.getLockedUntil() != null && locked.getLockedUntil().isAfter(now)) {
            return FailureOutcome.ALREADY_LOCKED;
        }
        int wrong = locked.getPwdWrongCount() == null ? 1 : locked.getPwdWrongCount() + 1;
        boolean lock = wrong >= maxWrongCount;
        sysUserMapper.update(null, new LambdaUpdateWrapper<SysUserEntity>()
                .eq(SysUserEntity::getId, userId)
                .set(SysUserEntity::getPwdWrongCount, lock ? 0 : wrong)
                .set(SysUserEntity::getLockedUntil, lock ? now.plusMinutes(lockMinutes) : null));
        return lock ? FailureOutcome.LOCKED_NOW : FailureOutcome.RECORDED;
    }

    /** 登录失败落列: 计数与锁定时点由消费域按其策略算好传入 (locked_until 显式 SET NULL 的写法见 wrapper) */
    @Transactional
    public void recordLoginFailure(long userId, int wrongCount, LocalDateTime lockedUntil) {
        sysUserMapper.update(null, new LambdaUpdateWrapper<SysUserEntity>()
                .eq(SysUserEntity::getId, userId)
                .set(SysUserEntity::getPwdWrongCount, wrongCount)
                .set(SysUserEntity::getLockedUntil, lockedUntil));
    }

    /** 登录成功清零: locked_until 必须显式 SET NULL (MP NOT_NULL 策略会跳过实体 null 字段) */
    @Transactional
    public void clearLoginFailure(long userId) {
        sysUserMapper.update(null, new LambdaUpdateWrapper<SysUserEntity>()
                .eq(SysUserEntity::getId, userId)
                .set(SysUserEntity::getPwdWrongCount, 0)
                .set(SysUserEntity::getLockedUntil, null));
    }

    /** 停用门户账号 + 清全部在途会话 (V327 供应商删除; 窄口只放停不放启/建/改密) */
    @Transactional
    public void disable(long userId) {
        statusWriteService.disable(userId);
    }

    /** 建/更新 s00xx 门户账号 (BCrypt), 两分支都确保 supplier 角色绑定在位 (BP3,
     *  修 BP2 探明的 AUTH-403 洞: 零角色账号过不了 change-submit 写闸), 返回账号行供激活即登录 */
    @Transactional
    public PortalAccount upsertSupplierAccount(String username, String nickname, String rawPassword) {
        SysUserEntity existing = sysUserMapper.selectOne(Wrappers.<SysUserEntity>lambdaQuery()
                .eq(SysUserEntity::getUsername, username));
        SysUserEntity user;
        if (existing != null) {
            // 自设新密码即解锁: 与商务「重置密码」同口径 (前端文案承诺失败计数与锁定一并清零;
            // mustChange 同步清零 = 自设即完成改密, 商务重置残留的强制改密到此为止),
            // locked_until 需显式 SET NULL 故走 wrapper 而非 updateById
            sysUserMapper.update(null, new LambdaUpdateWrapper<SysUserEntity>()
                    .eq(SysUserEntity::getId, existing.getId())
                    .set(SysUserEntity::getPassword, passwordEncoder.encode(rawPassword))
                    .set(SysUserEntity::getPwdWrongCount, 0)
                    .set(SysUserEntity::getLockedUntil, null)
                    .set(SysUserEntity::getMustChangePassword, false));
            user = existing;
        } else {
            user = new SysUserEntity();
            user.setUsername(username);
            user.setNickname(nickname);
            user.setUserType(1);
            user.setStatus(0);
            user.setPassword(passwordEncoder.encode(rawPassword));
            user.setMustChangePassword(false);
            // 默认数据域档随角色基线 (2026-11-01 考勤缺陷 F7: 供应商基线 self → 仅个人, 与建号接口同源)
            user.setDataScope(roleQuery.defaultDataScopeOf(
                    roleQuery.requireByKey(SysadminConstants.SUPPLIER_ROLE)));
            sysUserMapper.insert(user);
        }
        sysadminUserService.ensureRole(user.getId(), SysadminConstants.SUPPLIER_ROLE);
        return toAccount(user);
    }

    private static PortalAccount toAccount(SysUserEntity user) {
        return new PortalAccount(user.getId(), user.getUsername(), user.getNickname(),
                user.getStatus(), user.getPwdWrongCount(), user.getLockedUntil(),
                user.getMustChangePassword());
    }
}
