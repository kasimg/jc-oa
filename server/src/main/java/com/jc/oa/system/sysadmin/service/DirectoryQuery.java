package com.jc.oa.system.sysadmin.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.bootstrap.DirectorySource;
import com.jc.oa.system.SystemConstants;
import com.jc.oa.system.entity.SysUserEntity;
import com.jc.oa.system.mapper.SysUserMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * directory 目录键装配 (批次 0.5/D1) — 全员通讯录: 启用内部账号的
 * username/显示名/角色 key/角色名。角色解析与账号列表同源
 * ({@link SysadminRoleQuery} effectiveRoleByUser + keyById + ordered,
 * 同一件事实一个载体); 只发内部启用账号, 供应商账号、停用账号与演示种子账号 (remark
 * 「演示: 」前缀) 不进目录。
 */
@Component
@RequiredArgsConstructor
public class DirectoryQuery implements DirectorySource {

    /** userType=0 内部 (BR-SYS-1); 启用态引 SystemConstants.USER_STATUS_ENABLED */
    private static final int USER_TYPE_INTERNAL = 0;

    private final SysUserMapper userMapper;
    private final SysadminRoleQuery roleQuery;

    @Override
    @Transactional(readOnly = true)
    public List<Row> rows() {
        Map<Long, Long> roleByUser = roleQuery.effectiveRoleByUser();
        Map<Long, String> keyById = roleQuery.keyById();
        Map<Long, String> nameById = new LinkedHashMap<>();
        roleQuery.ordered().forEach(role -> nameById.put(role.getId(), role.getName()));
        List<Row> rows = new ArrayList<>();
        for (SysUserEntity user : internalEnabled()) {
            Long roleId = roleByUser.get(user.getId());
            rows.add(new Row(user.getUsername(), OaTexts.text(user.getNickname()),
                    roleId == null ? EMPTY : keyById.getOrDefault(roleId, EMPTY),
                    roleId == null ? EMPTY : nameById.getOrDefault(roleId, EMPTY)));
        }
        rows.sort((a, b) -> a.username().compareTo(b.username()));
        return rows;
    }

    private List<SysUserEntity> internalEnabled() {
        return userMapper.selectList(Wrappers.<SysUserEntity>lambdaQuery()
                .eq(SysUserEntity::getUserType, USER_TYPE_INTERNAL)
                .eq(SysUserEntity::getStatus, SystemConstants.USER_STATUS_ENABLED)
                // 演示种子账号不进用户可见通讯录 (2026-11-13 生产修复: remark 前缀判据单源 OaConstants)
                .and(w -> w.isNull(SysUserEntity::getRemark)
                        .or().notLikeRight(SysUserEntity::getRemark, OaConstants.DEMO_REMARK_PREFIX))
                .orderByAsc(SysUserEntity::getId));
    }
}
