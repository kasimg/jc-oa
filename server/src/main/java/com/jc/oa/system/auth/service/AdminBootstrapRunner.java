package com.jc.oa.system.auth.service;

import com.jc.oa.system.SystemConstants;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.system.entity.SysRoleEntity;
import com.jc.oa.system.entity.SysUserEntity;
import com.jc.oa.system.entity.SysUserRoleEntity;
import com.jc.oa.system.mapper.SysRoleMapper;
import com.jc.oa.system.mapper.SysUserMapper;
import com.jc.oa.system.mapper.SysUserRoleMapper;
import java.security.SecureRandom;
import com.jc.oa.common.config.OaProps;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 初始管理员引导 (工程细化 §11.4): 管理员账号不进迁移 (防公开仓固定凭证);
 * sys_user 空表首次启动 → 生成一次性随机密码 (ADMIN_INIT_PASSWORD env 可覆盖),
 * 密码仅打印启动日志一次, 首登强制改密。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AdminBootstrapRunner implements ApplicationRunner {

    /** 字符表单源 {@link SystemConstants#PWD_ALPHABET} */
    private static final String ALPHABET = SystemConstants.PWD_ALPHABET;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final SysUserMapper sysUserMapper;
    private final SysRoleMapper sysRoleMapper;
    private final SysUserRoleMapper sysUserRoleMapper;
    private final PasswordEncoder passwordEncoder;
    private final OaProps oaProps;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (sysUserMapper.selectCount(null) > 0) {
            bindAdminRole();
            return;
        }
        String configured = oaProps.adminInitPassword();
        boolean generated = configured.isBlank();
        String rawPassword = generated ? randomPassword() : configured;
        if (!AuthService.PASSWORD_RULE.matcher(rawPassword).matches()) {
            throw new IllegalStateException(SystemConstants.ERR_ADMIN_PWD_WEAK);
        }
        SysUserEntity admin = new SysUserEntity();
        admin.setUsername(SystemConstants.ADMIN);
        admin.setNickname(SystemConstants.ADMIN_NICKNAME);
        admin.setUserType(0);
        admin.setStatus(0);
        admin.setPassword(passwordEncoder.encode(rawPassword));
        admin.setMustChangePassword(true);
        sysUserMapper.insert(admin);
        bindAdminRole();
        if (generated) {
            log.warn(SystemConstants.LOG_ADMIN_CREATED, rawPassword);
        } else {
            log.info(SystemConstants.LOG_ADMIN_CREATED_CONFIGURED);
        }
    }

    /** 管理员关联预置管理员角色 (V4 种子; 幂等自愈, 兼容种子晚于账号落地的库) */
    private void bindAdminRole() {
        SysUserEntity admin = sysUserMapper.selectOne(
                Wrappers.<SysUserEntity>lambdaQuery().eq(SysUserEntity::getUsername, SystemConstants.ADMIN));
        SysRoleEntity adminRole = sysRoleMapper.selectOne(
                Wrappers.<SysRoleEntity>lambdaQuery().eq(SysRoleEntity::getRoleKey, SystemConstants.ADMIN));
        if (admin == null || adminRole == null) {
            return;
        }
        Long linked = sysUserRoleMapper.selectCount(Wrappers.<SysUserRoleEntity>lambdaQuery()
                .eq(SysUserRoleEntity::getUserId, admin.getId())
                .eq(SysUserRoleEntity::getRoleId, adminRole.getId()));
        if (linked == 0) {
            SysUserRoleEntity link = new SysUserRoleEntity();
            link.setUserId(admin.getId());
            link.setRoleId(adminRole.getId());
            sysUserRoleMapper.insert(link);
        }
    }

    private String randomPassword() {
        StringBuilder sb = new StringBuilder(16);
        for (int i = 0; i < 16; i++) {
            sb.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }
}
