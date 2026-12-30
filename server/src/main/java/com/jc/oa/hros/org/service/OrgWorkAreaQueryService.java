package com.jc.oa.hros.org.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.hros.org.OrgErrorCode;
import com.jc.oa.hros.org.dto.WorkAreaHistoryView;
import com.jc.oa.hros.org.dto.WorkAreaNodeView;
import com.jc.oa.hros.org.dto.WorkAreaView;
import com.jc.oa.hros.org.entity.OrgWorkAreaEntity;
import com.jc.oa.hros.org.entity.OrgWorkAreaHistoryEntity;
import com.jc.oa.hros.org.mapper.OrgWorkAreaHistoryMapper;
import com.jc.oa.hros.org.mapper.OrgWorkAreaMapper;
import com.jc.oa.hros.org.mapping.OrgWorkAreaMapping;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 工作区域读服务: 区域树 (空数据回 unknown_group 虚拟根) + 变更留痕。
 * 树按 parent_id 内存组层 (层级上限 3, 递归深度有界)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class OrgWorkAreaQueryService {

    private final OrgWorkAreaMapper areaMapper;
    private final OrgWorkAreaHistoryMapper historyMapper;

    /** GET /api/org/work-areas: 全量未删区域组树; 空数据回单个虚拟根 */
    public List<WorkAreaNodeView> tree() {
        List<OrgWorkAreaEntity> rows = allSorted();
        if (rows.isEmpty()) {
            return List.of(OrgWorkAreaMapping.virtualRoot());
        }
        Map<Long, List<OrgWorkAreaEntity>> byParent = new LinkedHashMap<>();
        for (OrgWorkAreaEntity row : rows) {
            byParent.computeIfAbsent(row.getParentId(), key -> new ArrayList<>()).add(row);
        }
        return childrenOf(byParent, null);
    }

    /** GET /api/org/work-area/history: 按区域 id 时间倒序; 虚拟根/非数字回空集, 查无即 ORG-1073 */
    public List<WorkAreaHistoryView> history(String rawAreaId) {
        Long areaId = OrgIdUtils.parseOrNull(rawAreaId);
        if (areaId == null) {
            return List.of();
        }
        OrgErrorCode.WORK_AREA_NOT_FOUND.require(findOrNull(areaId));
        return historyMapper.selectList(Wrappers.<OrgWorkAreaHistoryEntity>lambdaQuery()
                        .eq(OrgWorkAreaHistoryEntity::getAreaId, areaId)
                        .orderByDesc(OrgWorkAreaHistoryEntity::getCreatedAt)
                        .orderByDesc(OrgWorkAreaHistoryEntity::getId))
                .stream().map(OrgWorkAreaMapping::historyView).toList();
    }

    /** 全量未删行 (sort + id 升序) */
    public List<OrgWorkAreaEntity> allSorted() {
        return areaMapper.selectList(Wrappers.<OrgWorkAreaEntity>lambdaQuery()
                .orderByAsc(OrgWorkAreaEntity::getSort)
                .orderByAsc(OrgWorkAreaEntity::getId));
    }

    /** 单行 (可空语义方法: null = 不存在/已删) */
    public OrgWorkAreaEntity findOrNull(Long id) {
        return id == null ? null : areaMapper.selectById(id);
    }

    /** 平铺视图 (写端点回显; 调用方保证行存在) */
    public WorkAreaView toView(OrgWorkAreaEntity entity) {
        return OrgWorkAreaMapping.areaView(
                OrgErrorCode.WORK_AREA_NOT_FOUND.require(entity));
    }

    /** 递归组层 (根 = parentId null; 深度 ≤ 层级上限) */
    private static List<WorkAreaNodeView> childrenOf(
            Map<Long, List<OrgWorkAreaEntity>> byParent, Long parentId) {
        List<WorkAreaNodeView> out = new ArrayList<>();
        for (OrgWorkAreaEntity row : byParent.getOrDefault(parentId, List.of())) {
            out.add(OrgWorkAreaMapping.node(row, childrenOf(byParent, row.getId())));
        }
        return List.copyOf(out);
    }
}
