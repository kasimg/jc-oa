package com.jc.oa.system.sysadmin.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.system.SystemConstants;
import com.jc.oa.system.entity.SysUserEntity;
import com.jc.oa.system.entity.SysUserScopeNodeEntity;
import com.jc.oa.system.mapper.SysUserMapper;
import com.jc.oa.system.mapper.SysUserScopeNodeMapper;
import com.jc.oa.system.sysadmin.SysadminConstants;
import com.jc.oa.system.sysadmin.SysadminErrorCode;
import com.jc.oa.system.sysadmin.dto.SysadminReadView;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 账号组织数据域·写 (permission-governance §12, 方案 D: 数据域挂账号):
 * 档位列 + 清单表物理删重写 (append-only 形态)。勾选节点不做存在性校验
 * (跨域查组织表违 19b; 勾错 id = 看不到数据, fail-closed 无害)。
 * scope≠2 时清单清空 —— 档位与清单始终一致。
 */
@Service
@RequiredArgsConstructor
public class SysadminUserDataScopeWriteService {

    /** 合法档位词表 (语义单源 hros OrgScopeConstants / governance §12.1; 就地 1..6 免跨域引常量类) */
    private static final Set<Integer> LEGAL_SCOPES = Set.of(1, 2, 3, 4, 5, 6);

    private final SysadminUserQuery userQuery;
    private final SysUserMapper sysUserMapper;
    private final SysUserScopeNodeMapper scopeNodeMapper;
    private final SysadminStore store;
    private final SysadminUserDataScopeQuery userDataScopeQuery;

    @Transactional
    public SysadminReadView.UserDataScope save(long userId, Integer scope, List<Long> nodeIds) {
        var user = userQuery.require(userId);
        if (scope == null || !LEGAL_SCOPES.contains(scope)) {
            throw SysadminErrorCode.DATA_SCOPE_INVALID.of();
        }
        List<Long> cleanNodes = scope == 2 ? distinct(nodeIds) : List.of();
        if (scope == 2 && cleanNodes.isEmpty()) {
            throw SysadminErrorCode.DATA_SCOPE_NODES_REQUIRED.of();
        }
        Integer from = user.getDataScope() == null ? 1 : user.getDataScope();
        SysUserEntity patch = new SysUserEntity();
        patch.setId(user.getId());
        patch.setDataScope(scope);
        sysUserMapper.updateById(patch);
        // append-only-ok: 数据域节点整组重建 (先清后插, 保留旧节点 = 收缩数据域后仍可见老部门)
        scopeNodeMapper.delete(Wrappers.<SysUserScopeNodeEntity>lambdaQuery()
                .eq(SysUserScopeNodeEntity::getUserId, userId));
        for (Long nodeId : cleanNodes) {
            SysUserScopeNodeEntity row = new SysUserScopeNodeEntity();
            row.setUserId(userId);
            row.setDeptId(nodeId);
            scopeNodeMapper.insert(row);
        }
        log(userId, String.valueOf(from), String.valueOf(scope));
        return userDataScopeQuery.view(userId);
    }

    private static List<Long> distinct(List<Long> nodeIds) {
        if (nodeIds == null) {
            return List.of();
        }
        return List.copyOf(new LinkedHashSet<>(
                nodeIds.stream().filter(Objects::nonNull).toList()));
    }

    private void log(long userId, String from, String to) {
        String who = ActorUtils.nicknameOrSystem();
        store.appendAccountLog(userId, new SysadminReadView.UserLog(
                SysadminFormat.nowMinute(), who, SystemConstants.LABEL_DATA_SCOPE, from, to));
        store.appendOperLog(SysadminConstants.USER_DATA_SCOPE_URL, 2,
                SysadminFormat.operParam(SystemConstants.LABEL_DATA_SCOPE, from, to));
    }
}
