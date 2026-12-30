package com.jc.oa.hros.org.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.OrgErrorCode;
import com.jc.oa.hros.org.dto.PositionRelationUpdateRequest;
import com.jc.oa.hros.org.dto.PositionRelationView;
import com.jc.oa.hros.org.entity.OrgPositionEntity;
import com.jc.oa.hros.org.entity.OrgPositionRelationEntity;
import com.jc.oa.hros.org.mapper.OrgPositionMapper;
import com.jc.oa.hros.org.mapper.OrgPositionRelationMapper;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

/**
 * 岗位汇报关系写服务 (原站 job_title/relation/update, §7.3 seq=152~155)。
 * 关系存边表 (子岗, 父岗) 一行, 从任一侧设置都在另一侧可见 (双向一致);
 * 环校验在落边后做一次全图拓扑检测 (A 挂到自己后代下 → ORG-1085), 失败整体回滚。
 * 文本快照列同步规则: 结构化关系优先写「名称逗号相连」; 结构化清空时, 手填的自由文本
 * (与旧结构化快照不一致的文本) 保留, 旧快照按新关系重写/清空。
 */
@Service
@RequiredArgsConstructor
public class OrgPositionRelationWriteService {

    private final OrgPositionRelationMapper relationMapper;
    private final OrgPositionMapper positionMapper;
    private final OrgPositionQueryService positionQueryService;
    private final OrgPositionRelationQueryService queryService;
    private final OrgPositionHistoryWriteService historyWriteService;

    /** 全量替换本岗父/子关系 + 同步双方文本快照 + 写一条留痕 */
    @Transactional
    public PositionRelationView update(PositionRelationUpdateRequest req) {
        Long id = OrgErrorCode.POSITION_NOT_FOUND.require(positionQueryService.findOrNull(
                OrgIdUtils.parseOrNull(req.id()))).getId();
        List<Long> newParents = resolveTargets(req.parentJobTitle(), id);
        List<Long> newChildren = resolveTargets(req.childrenJobTitle(), id);
        Set<Long> union = unionOf(id, newParents, newChildren);
        List<OrgPositionRelationEntity> oldEdges = edgesTouching(union);
        collectEndpoints(union, oldEdges);
        Map<Long, OrgPositionEntity> rows = loadRows(union);
        Map<Long, List<String>> oldParents = parentsByChild(oldEdges, rows);
        Map<Long, List<String>> oldChildren = childrenByParent(oldEdges, rows);
        applyEdges(id, oldEdges, newParents, newChildren);
        List<OrgPositionRelationEntity> newEdges = edgesTouching(union);
        syncSnapshots(id, union, rows, oldParents, oldChildren,
                parentsByChild(newEdges, rows), childrenByParent(newEdges, rows),
                req.parentJobTitleText(), req.childrenJobTitleText());
        assertNoCycle();
        historyWriteService.record(id, String.format(OrgConstants.HISTORY_POSITION_RELATION,
                ActorUtils.nicknameOrSystem()));
        return queryService.infoById(id);
    }

    /** 岗位删除/合并时摘掉全部关系边, 并刷新对方岗位的文本快照 (不留悬空父/子) */
    @Transactional
    public void detach(Long positionId) {
        Set<Long> union = unionOf(positionId, List.of(), List.of());
        List<OrgPositionRelationEntity> oldEdges = edgesTouching(union);
        collectEndpoints(union, oldEdges);
        Map<Long, OrgPositionEntity> rows = loadRows(union);
        Map<Long, List<String>> oldParents = parentsByChild(oldEdges, rows);
        Map<Long, List<String>> oldChildren = childrenByParent(oldEdges, rows);
        for (OrgPositionRelationEntity edge : oldEdges) {
            if (positionId.equals(edge.getJobTitleId())
                    || positionId.equals(edge.getParentJobTitleId())) {
                relationMapper.deleteById(edge.getId());
            }
        }
        List<OrgPositionRelationEntity> newEdges = edgesTouching(union);
        syncSnapshots(positionId, union, rows, oldParents, oldChildren,
                parentsByChild(newEdges, rows), childrenByParent(newEdges, rows), null, null);
    }

    /** 目标岗位解析: 非数字/查无 ORG-1021, 自己 ORG-1084, 去重保序 */
    private List<Long> resolveTargets(List<String> rawIds, Long selfId) {
        Set<Long> ids = new LinkedHashSet<>();
        for (String raw : rawIds == null ? List.<String>of() : rawIds) {
            OrgPositionEntity target = OrgErrorCode.POSITION_NOT_FOUND.require(
                    positionQueryService.findOrNull(OrgIdUtils.parseOrNull(raw)));
            if (target.getId().equals(selfId)) {
                throw OrgErrorCode.POSITION_RELATION_SELF.of();
            }
            ids.add(target.getId());
        }
        return List.copyOf(ids);
    }

    /** 按「新列表 = 全量真值」增删边: 移出不在新列表中的旧边, 补插新边 */
    private void applyEdges(Long id, List<OrgPositionRelationEntity> oldEdges,
            List<Long> newParents, List<Long> newChildren) {
        Set<Long> parentSet = new LinkedHashSet<>(newParents);
        Set<Long> childSet = new LinkedHashSet<>(newChildren);
        Set<Long> oldParentSet = new LinkedHashSet<>();
        Set<Long> oldChildSet = new LinkedHashSet<>();
        for (OrgPositionRelationEntity edge : oldEdges) {
            if (id.equals(edge.getJobTitleId())) {
                oldParentSet.add(edge.getParentJobTitleId());
                if (!parentSet.contains(edge.getParentJobTitleId())) {
                    relationMapper.deleteById(edge.getId());
                }
            } else if (id.equals(edge.getParentJobTitleId())) {
                oldChildSet.add(edge.getJobTitleId());
                if (!childSet.contains(edge.getJobTitleId())) {
                    relationMapper.deleteById(edge.getId());
                }
            }
        }
        for (Long parentId : newParents) {
            if (!oldParentSet.contains(parentId)) {
                insertEdge(id, parentId);
            }
        }
        for (Long childId : newChildren) {
            if (!oldChildSet.contains(childId)) {
                insertEdge(childId, id);
            }
        }
    }

    private void insertEdge(Long childId, Long parentId) {
        OrgPositionRelationEntity entity = new OrgPositionRelationEntity();
        entity.setJobTitleId(childId);
        entity.setParentJobTitleId(parentId);
        relationMapper.insert(entity);
    }

    /** 文本快照回写: 结构化非空以名称为准; 空则按「旧快照派生 vs 手填自由文本」分别处理 */
    private void syncSnapshots(Long subjectId, Set<Long> union, Map<Long, OrgPositionEntity> rows,
            Map<Long, List<String>> oldParents, Map<Long, List<String>> oldChildren,
            Map<Long, List<String>> newParents, Map<Long, List<String>> newChildren,
            String providedParentText, String providedChildText) {
        for (Long pid : union) {
            OrgPositionEntity row = rows.get(pid);
            if (row == null) {
                continue;
            }
            String oldParent = OaTexts.text(row.getParentJobTitleText());
            String oldChild = OaTexts.text(row.getChildrenJobTitleText());
            String parentText = resolveSnapshot(oldParent, oldParents.get(pid),
                    newParents.get(pid), pid.equals(subjectId) ? providedParentText : null);
            String childText = resolveSnapshot(oldChild, oldChildren.get(pid),
                    newChildren.get(pid), pid.equals(subjectId) ? providedChildText : null);
            if (parentText.equals(oldParent) && childText.equals(oldChild)) {
                continue;
            }
            positionMapper.update(null, Wrappers.<OrgPositionEntity>lambdaUpdate()
                    .eq(OrgPositionEntity::getId, pid)
                    .set(OrgPositionEntity::getParentJobTitleText, parentText)
                    .set(OrgPositionEntity::getChildrenJobTitleText, childText));
        }
    }

    /** 单侧快照: 结构化优先; 空列表时显式传入的文本覆盖, 否则旧派生快照重算、手填文本保留 */
    private static String resolveSnapshot(String oldText, List<String> oldNames,
            List<String> newNames, String providedText) {
        String newJoin = joinNames(newNames);
        if (!newJoin.isEmpty()) {
            return newJoin;
        }
        if (providedText != null) {
            return OaTexts.trim(providedText);
        }
        return oldText.equals(joinNames(oldNames)) ? OaConstants.EMPTY : oldText;
    }

    private static String joinNames(List<String> names) {
        return CollectionUtils.isEmpty(names) ? OaConstants.EMPTY
                : String.join(OrgConstants.RELATION_NAME_SEPARATOR, names);
    }

    /** 全图拓扑检测: 存在环 (Kahn 未遍历完) 即 ORG-1085 */
    private void assertNoCycle() {
        List<OrgPositionRelationEntity> edges = relationMapper.selectList(null);
        Map<Long, List<Long>> children = new LinkedHashMap<>();
        Map<Long, Integer> indegree = new LinkedHashMap<>();
        for (OrgPositionRelationEntity edge : edges) {
            children.computeIfAbsent(edge.getParentJobTitleId(), key -> new ArrayList<>())
                    .add(edge.getJobTitleId());
            indegree.merge(edge.getJobTitleId(), 1, Integer::sum);
            indegree.putIfAbsent(edge.getParentJobTitleId(), 0);
        }
        ArrayDeque<Long> queue = new ArrayDeque<>();
        indegree.forEach((node, degree) -> {
            if (degree == 0) {
                queue.add(node);
            }
        });
        int visited = 0;
        while (!queue.isEmpty()) {
            Long node = queue.poll();
            visited++;
            for (Long child : children.getOrDefault(node, List.of())) {
                if (indegree.merge(child, -1, Integer::sum) == 0) {
                    queue.add(child);
                }
            }
        }
        if (visited != indegree.size()) {
            throw OrgErrorCode.POSITION_RELATION_CYCLE.of();
        }
    }

    private List<OrgPositionRelationEntity> edgesTouching(Set<Long> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return relationMapper.selectList(Wrappers.<OrgPositionRelationEntity>lambdaQuery()
                .and(w -> w.in(OrgPositionRelationEntity::getJobTitleId, ids)
                        .or().in(OrgPositionRelationEntity::getParentJobTitleId, ids))
                .orderByAsc(OrgPositionRelationEntity::getJobTitleId)
                .orderByAsc(OrgPositionRelationEntity::getParentJobTitleId));
    }

    private static Set<Long> unionOf(Long id, List<Long> parents, List<Long> children) {
        Set<Long> out = new LinkedHashSet<>();
        out.add(id);
        out.addAll(parents);
        out.addAll(children);
        return out;
    }

    private static void collectEndpoints(Set<Long> ids, List<OrgPositionRelationEntity> edges) {
        for (OrgPositionRelationEntity edge : edges) {
            ids.add(edge.getJobTitleId());
            ids.add(edge.getParentJobTitleId());
        }
    }

    private Map<Long, OrgPositionEntity> loadRows(Set<Long> ids) {
        Map<Long, OrgPositionEntity> out = new LinkedHashMap<>();
        if (ids.isEmpty()) {
            return out;
        }
        for (OrgPositionEntity row : positionMapper.selectBatchIds(ids)) {
            out.put(row.getId(), row);
        }
        return out;
    }

    /** 子岗 → 父岗名称列表 (边已按子/父 id 排序, 快照顺序稳定) */
    private static Map<Long, List<String>> parentsByChild(List<OrgPositionRelationEntity> edges,
            Map<Long, OrgPositionEntity> rows) {
        Map<Long, List<String>> out = new LinkedHashMap<>();
        for (OrgPositionRelationEntity edge : edges) {
            out.computeIfAbsent(edge.getJobTitleId(), key -> new ArrayList<>())
                    .add(nameOf(rows, edge.getParentJobTitleId()));
        }
        return out;
    }

    /** 父岗 → 子岗名称列表 */
    private static Map<Long, List<String>> childrenByParent(List<OrgPositionRelationEntity> edges,
            Map<Long, OrgPositionEntity> rows) {
        Map<Long, List<String>> out = new LinkedHashMap<>();
        for (OrgPositionRelationEntity edge : edges) {
            out.computeIfAbsent(edge.getParentJobTitleId(), key -> new ArrayList<>())
                    .add(nameOf(rows, edge.getJobTitleId()));
        }
        return out;
    }

    private static String nameOf(Map<Long, OrgPositionEntity> rows, Long id) {
        OrgPositionEntity row = rows.get(id);
        return row == null ? OaConstants.EMPTY : OaTexts.text(row.getName());
    }
}
