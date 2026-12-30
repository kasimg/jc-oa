package com.jc.oa.hros.org.factory;

import com.jc.oa.hros.org.entity.OrgDataScopeObjectEntity;
import com.jc.oa.hros.org.entity.OrgDataScopeSettingEntity;
import org.springframework.stereotype.Component;

/**
 * 数据范围写路径实体造行单源 (红线 E20: new + set 住 factory/)。
 * 开关表只读不造行; 本段写路径只造「全选开关行」与「勾选明细行」两类。
 */
@Component
public class OrgScopeFactory {

    /** 全选开关行 (四类各一行, 主键即范围类型) */
    public OrgDataScopeSettingEntity scopeSetting(String scopeType, boolean selectAll) {
        OrgDataScopeSettingEntity entity = new OrgDataScopeSettingEntity();
        entity.setScopeType(scopeType);
        entity.setSelectAll(selectAll);
        return entity;
    }

    /** 勾选明细行 (整类覆盖时按去重后的对象 id 批量造行) */
    public OrgDataScopeObjectEntity scopeObject(String scopeType, Long objectId) {
        OrgDataScopeObjectEntity entity = new OrgDataScopeObjectEntity();
        entity.setScopeType(scopeType);
        entity.setObjectId(objectId);
        return entity;
    }
}
