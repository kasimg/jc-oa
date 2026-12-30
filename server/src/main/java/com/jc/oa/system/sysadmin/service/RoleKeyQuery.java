package com.jc.oa.system.sysadmin.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.common.role.RoleKeySource;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link RoleKeySource} system 域实现 ({@code RoleKeyQuery}): 角色解析与账号列表同源
 * ({@link SysadminRoleQuery} effectiveRoleByUser + keyById + ordered, 同一件事实一个载体,
 * {@code DirectoryQuery} 同款拼法)。消费方 = 审批候选端点 (V162 行扩 role/roleName)。
 */
@Component
@RequiredArgsConstructor
public class RoleKeyQuery implements RoleKeySource {

    private final SysadminRoleQuery roleQuery;

    @Override
    @Transactional(readOnly = true)
    public RoleKeysSnapshot snapshot() {
        Map<Long, String> keyById = roleQuery.keyById();
        Map<Long, String> nameById = new LinkedHashMap<>();
        roleQuery.ordered().forEach(role -> nameById.put(role.getId(), role.getName()));
        Map<Long, String> keys = new LinkedHashMap<>();
        Map<Long, String> names = new LinkedHashMap<>();
        roleQuery.effectiveRoleByUser().forEach((userId, roleId) -> {
            keys.put(userId, keyById.getOrDefault(roleId, EMPTY));
            names.put(userId, nameById.getOrDefault(roleId, EMPTY));
        });
        return new RoleKeysSnapshot(keys, names);
    }
}
