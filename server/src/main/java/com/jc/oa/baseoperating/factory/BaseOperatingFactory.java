package com.jc.oa.baseoperating.factory;

import com.jc.oa.baseoperating.entity.BaseUserScopeEntity;
import com.jc.oa.baseoperating.entity.BaseUserScopeItemEntity;

/**
 * 基地经营域造行 Factory。
 */
public final class BaseOperatingFactory {

    private BaseOperatingFactory() {
    }

    public static BaseUserScopeEntity userScope(long userId, String scopeMode) {
        BaseUserScopeEntity entity = new BaseUserScopeEntity();
        entity.setUserId(userId);
        entity.setScopeMode(scopeMode);
        return entity;
    }

    public static BaseUserScopeItemEntity userScopeItem(long userId, long baseId) {
        BaseUserScopeItemEntity entity = new BaseUserScopeItemEntity();
        entity.setUserId(userId);
        entity.setBaseId(baseId);
        return entity;
    }
}
