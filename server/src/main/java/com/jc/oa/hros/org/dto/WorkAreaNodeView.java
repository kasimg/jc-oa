package com.jc.oa.hros.org.dto;

import java.util.List;

/**
 * 工作区域树节点视图 (GET /api/org/work-areas, 原站 work_area/tree 行形态)。
 * 空数据时读口回单个虚拟根 {id:unknown_group,name:未分类} (虚拟节点不入库);
 * workAreaDetails 为原站明细子表占位 (本轮无观测字段), 恒空。
 */
public record WorkAreaNodeView(
        String id,
        String name,
        String parentId,
        Integer level,
        String serialNo,
        String sortText,
        List<Object> workAreaDetails,
        Integer empCount,
        Integer childrenCount,
        List<WorkAreaNodeView> children) {
}
