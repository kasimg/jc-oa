package com.jc.oa.hros.org.mapping;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.dto.WorkAreaHistoryView;
import com.jc.oa.hros.org.dto.WorkAreaNodeView;
import com.jc.oa.hros.org.dto.WorkAreaView;
import com.jc.oa.hros.org.entity.OrgWorkAreaEntity;
import com.jc.oa.hros.org.entity.OrgWorkAreaHistoryEntity;
import java.util.List;

/**
 * 工作区域读映射单源 (红线 E20: 纯函数). 树节点 id 转字符串:
 * 原站 id 是字符串口径, 虚拟根 unknown_group 也要能落进同一字段类型。
 */
public final class OrgWorkAreaMapping {

    /** 空树虚拟根层级 (原站 unknown_group 行 level=1) */
    private static final int VIRTUAL_LEVEL = 1;

    private OrgWorkAreaMapping() {
    }

    /** 平铺行视图 (写端点回显) */
    public static WorkAreaView areaView(OrgWorkAreaEntity e) {
        return new WorkAreaView(e.getId(), OaTexts.text(e.getName()), e.getParentId(),
                e.getLevel(), e.getSort());
    }

    /** 树节点 (children 已按层递归组好) */
    public static WorkAreaNodeView node(OrgWorkAreaEntity e, List<WorkAreaNodeView> children) {
        int sort = e.getSort() == null ? OrgConstants.DEFAULT_SORT : e.getSort();
        return new WorkAreaNodeView(String.valueOf(e.getId()), OaTexts.text(e.getName()),
                e.getParentId() == null ? null : String.valueOf(e.getParentId()),
                e.getLevel(), OaConstants.EMPTY,
                OaTexts.pad(sort, OrgConstants.WORK_AREA_SORT_WIDTH),
                List.of(), 0, children.size(), children);
    }

    /** 空树虚拟根 (unknown_group 不入库, 只读口现造) */
    public static WorkAreaNodeView virtualRoot() {
        return new WorkAreaNodeView(OrgConstants.WORK_AREA_UNKNOWN_ID,
                OrgConstants.WORK_AREA_UNKNOWN_NAME, null, VIRTUAL_LEVEL, OaConstants.EMPTY,
                OaTexts.pad(OrgConstants.DEFAULT_SORT, OrgConstants.WORK_AREA_SORT_WIDTH),
                List.of(), 0, 0, List.of());
    }

    /** 留痕行视图 (action_dt 由 created_at 折毫秒; action_by_id 取审计 created_by) */
    public static WorkAreaHistoryView historyView(OrgWorkAreaHistoryEntity e) {
        Long millis = e.getCreatedAt() == null ? null
                : e.getCreatedAt().atZone(OaTime.ZONE).toInstant().toEpochMilli();
        return new WorkAreaHistoryView(e.getId(), OaTexts.text(e.getContent()),
                OaTexts.text(e.getActionName()), e.getCreatedBy(),
                OaTexts.text(e.getActionType()), millis);
    }
}
