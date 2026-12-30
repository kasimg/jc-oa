package com.jc.oa.hros.org.factory;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.entity.OrgWorkAreaEntity;
import com.jc.oa.hros.org.entity.OrgWorkAreaHistoryEntity;
import org.springframework.stereotype.Component;

/**
 * 工作区域写路径实体造行单源 (红线 E20: new + set 住 factory/)。
 * 层级由调用方按上级推导并已过上限闸; 名称 trim, 排序缺省 0。
 */
@Component
public class OrgWorkAreaFactory {

    /** 区域实体 (parentId 空 = 根; level 1..3 已由写服务校验) */
    public OrgWorkAreaEntity area(String name, Long parentId, int level) {
        OrgWorkAreaEntity e = new OrgWorkAreaEntity();
        e.setParentId(parentId);
        e.setName(OaTexts.text(OaTexts.trim(name)));
        e.setLevel(level);
        e.setSort(OrgConstants.DEFAULT_SORT);
        return e;
    }

    /** 留痕行 (append-only; 操作人显示名写时快照) */
    public OrgWorkAreaHistoryEntity history(Long areaId, String content,
            String actionType, String actionName) {
        OrgWorkAreaHistoryEntity e = new OrgWorkAreaHistoryEntity();
        e.setAreaId(areaId);
        e.setContent(content);
        e.setActionType(actionType);
        e.setActionName(actionName);
        return e;
    }
}
