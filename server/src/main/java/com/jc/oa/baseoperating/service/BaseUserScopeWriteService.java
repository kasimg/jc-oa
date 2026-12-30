package com.jc.oa.baseoperating.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.baseoperating.entity.BaseUserScopeEntity;
import com.jc.oa.baseoperating.entity.BaseUserScopeItemEntity;
import com.jc.oa.baseoperating.factory.BaseOperatingFactory;
import com.jc.oa.baseoperating.mapper.BaseUserScopeItemMapper;
import com.jc.oa.baseoperating.mapper.BaseUserScopeMapper;
import com.jc.oa.baseoperating.mapping.BaseOperatingMapping.BaseUserScopeView;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 账号基地访问范围写服务（总部兼管指定基地/全部基地授权，或恢复默认所属基地）。
 */
@Service
@RequiredArgsConstructor
public class BaseUserScopeWriteService {

    private final BaseUserScopeValidator validator;
    private final BaseUserScopeMapper userScopeMapper;
    private final BaseUserScopeItemMapper userScopeItemMapper;
    private final BaseOperatingQueryService queryService;

    @Transactional
    public BaseUserScopeView save(long userId, String scopeMode, List<Long> rawBaseIds) {
        List<Long> cleanBaseIds = validator.checkSave(userId, scopeMode, rawBaseIds);
        BaseUserScopeEntity existing = userScopeMapper.selectOne(Wrappers.<BaseUserScopeEntity>lambdaQuery()
                .eq(BaseUserScopeEntity::getUserId, userId)
                .last("limit 1"));
        if (existing == null) {
            userScopeMapper.insert(BaseOperatingFactory.userScope(userId, scopeMode));
        } else {
            existing.setScopeMode(scopeMode);
            userScopeMapper.updateById(existing);
        }
        userScopeItemMapper.delete(Wrappers.<BaseUserScopeItemEntity>lambdaQuery()
                .eq(BaseUserScopeItemEntity::getUserId, userId));
        for (Long baseId : cleanBaseIds) {
            userScopeItemMapper.insert(BaseOperatingFactory.userScopeItem(userId, baseId));
        }
        return queryService.userScope(userId);
    }
}
