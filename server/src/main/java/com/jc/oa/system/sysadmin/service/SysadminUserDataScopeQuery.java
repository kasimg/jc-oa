package com.jc.oa.system.sysadmin.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.system.entity.SysUserScopeNodeEntity;
import com.jc.oa.system.mapper.SysUserScopeNodeMapper;
import com.jc.oa.system.sysadmin.dto.SysadminReadView;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 账号组织数据域·读 (V166; 档位 + 手动清单节点, 语义 governance §12) */
@Service
@RequiredArgsConstructor
public class SysadminUserDataScopeQuery {

    private final SysadminUserQuery userQuery;
    private final SysUserScopeNodeMapper scopeNodeMapper;

    @Transactional(readOnly = true)
    public SysadminReadView.UserDataScope view(long userId) {
        var user = userQuery.require(userId);
        List<Long> nodeIds = scopeNodeMapper.selectList(Wrappers.<SysUserScopeNodeEntity>lambdaQuery()
                        .eq(SysUserScopeNodeEntity::getUserId, userId)).stream()
                .map(SysUserScopeNodeEntity::getDeptId).toList();
        Integer scope = user.getDataScope() == null ? 1 : user.getDataScope();
        return new SysadminReadView.UserDataScope(userId, user.getUsername(), user.getNickname(),
                scope, nodeIds);
    }
}
