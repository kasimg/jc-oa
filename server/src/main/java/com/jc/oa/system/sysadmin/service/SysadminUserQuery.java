package com.jc.oa.system.sysadmin.service;

import com.jc.oa.common.base.OaTime;
import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.supplier.SupplierAccountSource;
import com.jc.oa.common.supplier.SupplierAccountSource.SupplierRef;
import com.jc.oa.system.entity.SysRoleEntity;
import com.jc.oa.system.entity.SysUserEntity;
import com.jc.oa.system.mapper.SysUserMapper;
import com.jc.oa.system.sysadmin.SysadminErrorCode;
import com.jc.oa.system.sysadmin.dto.SysadminReadView.RoleOption;
import com.jc.oa.system.sysadmin.dto.SysadminReadView.UserRow;
import com.jc.oa.system.sysadmin.dto.SysadminReadView.UsersResponse;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.system.SystemConstants;
import com.jc.oa.common.base.OaTexts;

/**
 * 账号读映射 (契约 §1-B) —— sys_user + 角色绑定 + sysadmin.account 载体 → 抓包 users 行。
 *
 * <p>行序 = id DESC (系统账号页「最新在前」, 与 {@code SYS_ACCOUNTS} mock 同序);
 * supplierId/supplierName 经 common 的 {@link SupplierAccountSource} 解析
 * (s00xx 编号约定 ∪ sup_contact.user_id 绑定, 与通知受众同源);
 * 留痕 logs 与 createdBy 显示名走 sys_field_data 载体 (无字段级留痕表 §5-C2)。</p>
 */
@Component
@RequiredArgsConstructor
public class SysadminUserQuery {

    private final SysUserMapper sysUserMapper;
    private final SysadminRoleQuery roleQuery;
    private final SysadminStore store;
    private final SupplierAccountSource supplierAccounts;

    /** §1-B 响应体 */
    public UsersResponse usersResponse() {
        Map<Long, SupplierRef> supplierRefs = supplierRefsByUser();
        List<UserRow> users = new ArrayList<>();
        for (SysUserEntity user : listAll()) {
            users.add(toRow(user, supplierRefs));
        }
        return new UsersResponse(users, roleOptions());
    }

    /** 单账号写动作后的回灌行 */
    public UserRow rowOf(Long userId) {
        return toRow(require(userId), supplierRefsByUser());
    }

    /** 行映射内部索引 (读侧具名行 → userId 键; 出参仍走 UserRow, 不走 Map) */
    private Map<Long, SupplierRef> supplierRefsByUser() {
        Map<Long, SupplierRef> refs = new LinkedHashMap<>();
        for (SupplierRef ref : supplierAccounts.supplierRefs()) {
            refs.put(ref.userId(), ref);
        }
        return refs;
    }

    @Transactional(readOnly = true)
    public SysUserEntity require(Long userId) {
        return SysadminErrorCode.USER_NOT_FOUND.require(sysUserMapper.selectById(userId));
    }

    @Transactional(readOnly = true)
    public SysUserEntity requireByUsername(String username) {
        return SysadminErrorCode.USER_NOT_FOUND.require(sysUserMapper.selectOne(
                Wrappers.<SysUserEntity>lambdaQuery().eq(SysUserEntity::getUsername, username)));
    }

    /** 登录账号查重 (落库唯一性由 partial 索引 uk_sys_user_username, V1 起即有, 兜并发窗口) */
    @Transactional(readOnly = true)
    public boolean usernameTaken(String username) {
        return sysUserMapper.selectCount(
                Wrappers.<SysUserEntity>lambdaQuery().eq(SysUserEntity::getUsername, username)) > 0;
    }

    /**
     * 显示名唯一闸 (2026-10-31 权限验收: 项目行 mine 谓词按显示名匹配, 同名账号互看对方项目)。
     * 比对面 = trim 后的 nickname; {@code excludeUserId} 非空时跳过本人 (改号场景)。
     * 无 DB 索引兜底: 存量已有同名活行, 补 partial 唯一索引须先清存量 (见 docs/校验矩阵.md)。
     */
    @Transactional(readOnly = true)
    public void requireNameFree(String nickname, Long excludeUserId) {
        var query = Wrappers.<SysUserEntity>lambdaQuery()
                .eq(SysUserEntity::getNickname, nickname);
        if (excludeUserId != null) {
            query.ne(SysUserEntity::getId, excludeUserId);
        }
        if (sysUserMapper.selectCount(query) > 0) {
            throw SysadminErrorCode.NICKNAME_EXISTS.of();
        }
    }

    /** 账号表单角色下拉 (与账号表同响应, 停用角色也出但带 enabled=false) */
    public List<RoleOption> roleOptions() {
        List<RoleOption> options = new ArrayList<>();
        for (SysRoleEntity role : roleQuery.ordered()) {
            options.add(new RoleOption(role.getRoleKey(), role.getName(),
                    SysadminRoleQuery.isEnabled(role)));
        }
        return options;
    }

    @Transactional(readOnly = true)
    private List<SysUserEntity> listAll() {
        return sysUserMapper.selectList(
                Wrappers.<SysUserEntity>lambdaQuery().orderByDesc(SysUserEntity::getId));
    }

    private UserRow toRow(SysUserEntity user, Map<Long, SupplierRef> supplierRefs) {
        Map<Long, Long> roleByUser = roleQuery.effectiveRoleByUser();
        String roleKey = EMPTY;
        Long roleId = roleByUser.get(user.getId());
        if (roleId != null) {
            roleKey = OaTexts.text(roleQuery.keyById().get(roleId));
        }
        SysadminStore.AccountCarrier carrier = store.accountCarrier(user.getId());
        String createdBy = carrier.createdBy();
        if (createdBy.isEmpty()) {
            createdBy = store.displayName(user.getCreatedBy());
        }
        boolean locked = user.getLockedUntil() != null && user.getLockedUntil().isAfter(OaTime.now());
        SupplierRef supplier = supplierRefs.get(user.getId());
        return new UserRow(user.getId().intValue(), user.getUsername(),
                OaTexts.text(user.getNickname()), roleKey,
                user.getUserType() != null && user.getUserType() == 1 ? SystemConstants.USER_TYPE_SUPPLIER : SystemConstants.USER_TYPE_INTERNAL,
                supplier == null ? null : supplier.code(),
                supplier == null ? null : supplier.name(),
                OaTexts.text(user.getPhone()), OaTexts.text(user.getEmail()),
                user.getStatus() == null || user.getStatus() == 0, locked,
                SysadminFormat.isoUtc(user.getLoginAt()), SysadminFormat.minute(user.getCreatedAt()),
                createdBy, carrier.logs());
    }
}
