package com.jc.oa.system.sysadmin.service;

import com.jc.oa.system.SystemConstants;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.system.auth.SysManageErrorCode;
import com.jc.oa.system.entity.SysRoleEntity;
import com.jc.oa.system.entity.SysUserEntity;
import com.jc.oa.system.entity.SysUserRoleEntity;
import com.jc.oa.system.mapper.SysUserMapper;
import com.jc.oa.system.mapper.SysUserRoleMapper;
import com.jc.oa.system.sysadmin.SysadminErrorCode;
import com.jc.oa.system.sysadmin.dto.SysadminReadView;
import com.jc.oa.system.sysadmin.dto.SysadminReadView.UserRow;
import com.jc.oa.system.sysadmin.dto.SysadminRequest.UserCreate;
import com.jc.oa.system.sysadmin.dto.SysadminRequest.UserResetPassword;
import com.jc.oa.system.sysadmin.dto.SysadminRequest.UserToggle;
import com.jc.oa.system.sysadmin.dto.SysadminRequest.UserUpdate;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;

/**
 * 账号写动作 (契约 §2 user-create / update / toggle / reset-password)。
 *
 * <p>三条不变量:
 * ① 校验语义权威在服务端, 文案与前端 {@code SysAccountDrawer} 逐字一致 (SYS-01xx);
 * ② 每次字段变更同时落两处 —— sys_field_data 载体 logs (抓包要的字段级 from/to)
 * 与 sys_oper_log (append-only 兜底审计);
 * ③ 操作人一律取会话 (OperatorHolder), 前端不传 who。</p>
 */
@Service
@RequiredArgsConstructor
public class SysadminUserService {

    /** 前端 SysAccountDrawer USER_RE */
    private static final Pattern USERNAME = Pattern.compile(SystemConstants.RE_USERNAME);

    private static final Pattern PHONE = Pattern.compile(SystemConstants.RE_PHONE);

    private static final int MIN_INIT_PASSWORD = 6;

    private static final String MASK = SystemConstants.MASK_PASSWORD;

    private static final String NONE = OaConstants.DASH;

    private final SysUserMapper sysUserMapper;
    private final SysUserRoleMapper sysUserRoleMapper;
    private final SysadminUserQuery userQuery;
    private final SysadminRoleQuery roleQuery;
    private final SysadminStore store;
    private final PasswordEncoder passwordEncoder;

    /** 建号: 首登强制改密 (§11.4; mustChangePwd 显式 false 才免, 缺省仍强制), 留痕 创建账号;
     * 默认数据域档随角色基线 (F7, 见 SysadminRoleQuery.defaultDataScopeOf)。
     * 校验顺序照前端单源 (SRC SysAdmin.vue:250-259 / mock createAccount):
     */
    @Transactional
    public UserRow create(UserCreate req) {
        requireName(req.name());
        String nickname = OaTexts.trim(req.name());
        userQuery.requireNameFree(nickname, null);
        validatePhone(req.phone());
        if (!OaTexts.hasText(req.user())) {
            throw SysadminErrorCode.USERNAME_REQUIRED.of();
        }
        validateInitPassword(req.password());
        if (!OaTexts.hasText(req.role())) {
            throw SysadminErrorCode.ROLE_REQUIRED.of();
        }
        if (!USERNAME.matcher(req.user()).matches()) {
            throw SysadminErrorCode.USERNAME_FORMAT.of();
        }
        if (userQuery.usernameTaken(req.user())) {
            // 文案对齐前端 SysAccountDrawer.vue:69 (契约 §2 校验表)
            throw SysManageErrorCode.USERNAME_EXISTS.of();
        }
        SysRoleEntity role = roleQuery.requireByKey(req.role());
        SysUserEntity user = new SysUserEntity();
        user.setUsername(req.user());
        user.setNickname(nickname);
        user.setUserType(0);
        user.setEmail(OaTexts.blankToNull(req.email()));
        user.setPhone(OaTexts.blankToNull(req.phone()));
        user.setStatus(0);
        user.setPassword(passwordEncoder.encode(req.password()));
        // 缺省强制首登改密 (jc-oa 现行契约与 oa-src d216db5 的 opt-in 相反: jc-oa 基线本就恒强制)
        user.setMustChangePassword(!Boolean.FALSE.equals(req.mustChangePwd()));
        user.setPwdWrongCount(0);
        user.setDataScope(roleQuery.defaultDataScopeOf(role));
        sysUserMapper.insert(user);
        bindRole(user.getId(), role.getId());
        String who = store.operatorName();
        store.markAccountCreator(user.getId(), who);
        log(user.getId(), who, SystemConstants.USER_LOG_CREATE, NONE,
                req.user() + SystemConstants.SEP_SLASH + OaTexts.trim(req.name()) + SystemConstants.SEP_SLASH + role.getName(), 1);
        return userQuery.rowOf(user.getId());
    }

    /** 改号: 逐字段 diff 留痕 (姓名/角色/手机号/邮箱/状态); 姓名必填同建号 (SRC saveUser 首行两形态同拦) */
    @Transactional
    public UserRow update(UserUpdate req) {
        requireName(req.name());
        SysUserEntity user = userQuery.require(req.id().longValue());
        String who = store.operatorName();
        boolean changed = false;
        String name = OaTexts.trim(req.name());
        if (!Objects.equals(OaTexts.text(user.getNickname()), name)) {
            userQuery.requireNameFree(name, user.getId());
            logIfChanged(user.getId(), who, SystemConstants.LABEL_NICKNAME, user.getNickname(), name);
            user.setNickname(name);
            changed = true;
        }
        if (req.role() != null && !req.role().isBlank()) {
            changed |= rebindRole(user, req.role(), who);
        }
        String phone = OaTexts.blankToNull(req.phone());
        if (!Objects.equals(OaTexts.text(user.getPhone()), OaTexts.text(phone))) {
            logIfChanged(user.getId(), who, SystemConstants.LABEL_PHONE, user.getPhone(), phone);
            user.setPhone(phone);
            changed = true;
        }
        String email = OaTexts.blankToNull(req.email());
        if (!Objects.equals(OaTexts.text(user.getEmail()), OaTexts.text(email))) {
            logIfChanged(user.getId(), who, SystemConstants.LABEL_EMAIL, user.getEmail(), email);
            user.setEmail(email);
            changed = true;
        }
        boolean enabled = Boolean.TRUE.equals(req.enabled());
        if (enabled != isEnabled(user)) {
            logIfChanged(user.getId(), who, SystemConstants.STATUS_TEXT, stateLabel(!enabled), stateLabel(enabled));
            user.setStatus(enabled ? 0 : 1);
            changed = true;
        }
        if (changed) {
            saveUser(user);
        }
        return userQuery.rowOf(user.getId());
    }

    /** 启停: 显式传值幂等, 缺省取反 */
    @Transactional
    public UserRow toggle(UserToggle req) {
        SysUserEntity user = userQuery.require(req.id().longValue());
        boolean target = req.enabled() == null ? !isEnabled(user) : req.enabled();
        if (target != isEnabled(user)) {
            String who = store.operatorName();
            logIfChanged(user.getId(), who, SystemConstants.STATUS_TEXT, stateLabel(!target), stateLabel(target));
            user.setStatus(target ? 0 : 1);
            sysUserMapper.updateById(user);
            store.appendOperLog(url(user.getId()), 2, SysadminFormat.operParam(SystemConstants.STATUS_TEXT,
                    stateLabel(!target), stateLabel(target)));
        }
        return userQuery.rowOf(user.getId());
    }

    /** 管理员重置口令: 解锁定 + 清失败计数, 恒要求本人首登改密 (mustChangePwd 入参不参与判定) */
    @Transactional
    public UserRow resetPassword(UserResetPassword req) {
        SysUserEntity user = userQuery.require(req.id().longValue());
        // 文案照前端重置弹窗 (SRC doReset / mock resetAccountPassword), 与建号「初始密码」区分
        if (req.newPassword() == null || OaTexts.trim(req.newPassword()).length() < MIN_INIT_PASSWORD) {
            throw SysadminErrorCode.WEAK_RESET_PASSWORD.of();
        }
        user.setPassword(passwordEncoder.encode(req.newPassword()));
        // 恒置位: 重置成临时口令却不要求改 = 把「只有管理员知道」变成「永远共用」(oa-src d216db5 注)
        user.setMustChangePassword(true);
        user.setPwdWrongCount(0);
        user.setLockedUntil(null);
        // locked_until 要清成 NULL: MP NOT_NULL 策略会跳过实体 null 字段, 必须 wrapper 显式 SET
        sysUserMapper.update(user, Wrappers.<SysUserEntity>lambdaUpdate()
                .eq(SysUserEntity::getId, user.getId())
                .set(SysUserEntity::getLockedUntil, null));
        String who = store.operatorName();
        log(user.getId(), who, SystemConstants.USER_LOG_RESET_PWD, MASK, MASK, 2);
        return userQuery.rowOf(user.getId());
    }

    private boolean rebindRole(SysUserEntity user, String roleKey, String who) {
        SysRoleEntity role = roleQuery.requireByKey(roleKey);
        Long current = roleQuery.effectiveRoleByUser().get(user.getId());
        if (role.getId().equals(current)) {
            return false;
        }
        logIfChanged(user.getId(), who, SystemConstants.LABEL_ROLE, roleNameOf(current), role.getName());
        bindRole(user.getId(), role.getId());
        return true;
    }

    private String roleNameOf(Long roleId) {
        if (roleId == null) {
            return NONE;
        }
        List<SysRoleEntity> roles = roleQuery.ordered();
        return roles.stream().filter(r -> roleId.equals(r.getId()))
                .map(SysRoleEntity::getName).findFirst().orElse(NONE);
    }

    /**
     * 幂等补挂角色绑定 (供应商门户激活链入口, BP3): 绑定缺失才插 —— uk_sys_user_role
     * 保证重插必撞, 存量无角色账号 (BP2 前激活的) 重走激活即自愈, 不必人肉 UPDATE。
     * roleKey 查无 = 环境缺种子, 按「确认不了就拦」抛 SYS-0107, 不放零角色残废账号出去。
     * 写闸点集每写请求现查 (UserPointsSource), 授完无需重建会话。
     */
    @Transactional
    public void ensureRole(long userId, String roleKey) {
        Long roleId = roleQuery.ordered().stream()
                .filter(r -> roleKey.equals(r.getRoleKey()))
                .map(SysRoleEntity::getId).findFirst()
                .orElseThrow(() -> SysadminErrorCode.ROLE_NOT_FOUND.of());
        Long bound = sysUserRoleMapper.selectCount(Wrappers.<SysUserRoleEntity>lambdaQuery()
                .eq(SysUserRoleEntity::getUserId, userId)
                .eq(SysUserRoleEntity::getRoleId, roleId));
        if (bound == 0) {
            SysUserRoleEntity link = new SysUserRoleEntity();
            link.setUserId(userId);
            link.setRoleId(roleId);
            sysUserRoleMapper.insert(link);
        }
    }

    /**
     * 换绑角色: 先清该账号既有绑定再插一行 (一期单选, 契约 §2 末的本域例外)。
     * sys_user_role 名义 append-only, 但 uk_sys_user_role(user_id, role_id) 使「换回曾用角色」
     * 无法再插新批次行, 「最新批次胜出」不成立; 且 PermissionService 取全部绑定行的权限并集,
     * 保留旧行 = 换出的角色权限永远不回收。物理删是唯一自洽解, 回 S 线补 deleted 列 + 局部唯一索引后恢复逻辑删 (契约 §5-C5)。
     */
    private void bindRole(Long userId, Long roleId) {
        // append-only-ok: 换绑物理删 (上方 javadoc 已载: 保留旧行 = 换出角色权限永不回收)
        sysUserRoleMapper.delete(Wrappers.<SysUserRoleEntity>lambdaQuery().eq(SysUserRoleEntity::getUserId, userId));
        SysUserRoleEntity link = new SysUserRoleEntity();
        link.setUserId(userId);
        link.setRoleId(roleId);
        sysUserRoleMapper.insert(link);
    }

    /**
     * 存账号变更: MP 的 NOT_NULL 更新策略会跳过实体 null 字段, 而表单「清空手机号/邮箱」
     * 恰恰要落 NULL —— 实体非空字段照常走 SET, 被清空的列用 wrapper 显式 SET NULL。
     */
    private void saveUser(SysUserEntity user) {
        sysUserMapper.update(user, Wrappers.<SysUserEntity>lambdaUpdate()
                .eq(SysUserEntity::getId, user.getId())
                .set(user.getPhone() == null, SysUserEntity::getPhone, null)
                .set(user.getEmail() == null, SysUserEntity::getEmail, null));
    }

    private void log(Long userId, String who, String field, String from, String to, int businessType) {
        store.appendAccountLog(userId, new SysadminReadView.UserLog(
                SysadminFormat.nowMinute(), who, field, from, to));
        store.appendOperLog(url(userId), businessType, SysadminFormat.operParam(field, from, to));
    }

    private void logIfChanged(Long userId, String who, String field, String from, String to) {
        log(userId, who, field, display(from), display(to), 2);
    }

    private static String display(String value) {
        return OaTexts.firstNonBlank(value, NONE);
    }

    private static String stateLabel(boolean enabled) {
        return enabled ? SystemConstants.STATE_ENABLED : SystemConstants.STATE_DISABLED;
    }

    private static boolean isEnabled(SysUserEntity user) {
        return user.getStatus() == null || user.getStatus() == 0;
    }

    private static String url(Long userId) {
        return SystemConstants.PATH_USERS + userId;
    }

    private static void validatePhone(String phone) {
        String value = OaTexts.blankToNull(phone);
        if (value != null && !PHONE.matcher(value).matches()) {
            throw SysadminErrorCode.PHONE_FORMAT.of();
        }
    }

    /** 建号/重置口径宽松于本人改密 (≥8 位含字母+数字, §11.5) —— 照前端只要 ≥6 位;
     */
    private static void validateInitPassword(String password) {
        if (password == null || OaTexts.trim(password).length() < MIN_INIT_PASSWORD) {
            throw SysadminErrorCode.WEAK_INIT_PASSWORD.of();
        }
    }

    /** 姓名必填: 空串与 null 同拦 (SRC saveUser 首行 trim 后判空) */
    private static void requireName(String name) {
        if (!OaTexts.hasText(name)) {
            throw SysadminErrorCode.NAME_REQUIRED.of();
        }
    }
}
