package com.jc.oa.base.service.support;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.base.BaseConstants;
import com.jc.oa.base.BaseErrorCode;
import com.jc.oa.base.entity.BaseInfoEntity;
import com.jc.oa.base.mapper.BaseInfoMapper;
import com.jc.oa.base.mapper.BaseOrgRefMapper;
import com.jc.oa.base.mapper.BaseOrgRefMapper.DeptRow;
import com.jc.oa.hros.org.OrgConstants;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 基地挂靠判定单源 (base-expense 定案 11; 域内组件不暴露 HTTP): 员工部门 → 所属基地。
 * 判定 = 部门沿父链上溯, 首个挂有基地 (base_info.dept_id) 的节点命中即停 (答案取最近挂点);
 * 同一次上溯遇 ≥2 挂基地节点 = 脏数据报错不猜测 (BASE-1037); deptId 空/查无/链走完无命中 = null。
 * 写入侧挂靠闸同源: 挂接节点祖先链与子树均无其他基地 (自己除外, 编辑原地保留), 由
 * BaseInfoValidator.checkSave 一行委托。全量未删组织单查内存折叠 (沙箱量级, 同
 * OrgDataScopeService 口径); 走链带 walked 集防环 (脏数据成环时自然截断, 照退役
 * BaseExpenseSupport.nearestBoundary 同款)。
 */
@Component
@RequiredArgsConstructor
public class BaseAffiliationSupport {

    private final BaseInfoMapper baseMapper;
    private final BaseOrgRefMapper orgRefMapper;

    /**
     * 员工部门 → 所属基地 id (判定单源, 跨域消费注入此方法)。
     * null = deptId 空 / 部门查无 (未删组织内) / 链上无挂基地节点; 多挂 = BASE-1037。
     */
    public Long resolve(Long deptId) {
        if (deptId == null) {
            return null;
        }
        Map<Long, DeptRow> byId = deptMap();
        DeptRow start = byId.get(deptId);
        if (start == null) {
            return null;
        }
        List<BaseInfoEntity> hits = basesAlongChain(start, byId, attachedByDept());
        if (hits.size() > 1) {
            List<String> labels = new ArrayList<>();
            for (BaseInfoEntity hit : hits) {
                labels.add(String.format(BaseConstants.FMT_CHAIN_HIT, hit.getName(), hit.getCode()));
            }
            throw BaseErrorCode.CHAIN_DIRTY.of(String.join(BaseConstants.SEPARATOR_CN, labels));
        }
        return hits.isEmpty() ? null : hits.get(0).getId();
    }

    /**
     * 挂靠链闸 (写入侧): 挂接节点 (deptId 非空, 空走本方法直落) 的祖先链与子树均不得有
     * 其他基地, 冲突即拒且文案点出冲突链 (节点全路径 + 基地名); selfBaseId = 编辑原地保留
     * 的自己 (新建传 null)。链路口径与 resolve 一致: 只走未删组织节点, 走链防环。
     */
    public void checkAttachFree(Long deptId, Long selfBaseId) {
        if (deptId == null) {
            return;
        }
        Map<Long, DeptRow> byId = deptMap();
        DeptRow node = byId.get(deptId);
        if (node == null) {
            return;
        }
        long exclude = selfBaseId == null ? -1L : selfBaseId;
        Map<Long, BaseInfoEntity> attached = attachedByDept();
        checkAncestors(node, byId, attached, exclude);
        checkSubtree(deptId, byId, attached, exclude);
    }

    /** 目标部门及其全部未删下级部门 id 集（改绑组织节点校验活跃考勤组成员归属） */
    public Set<Long> subtreeIds(Long rootDeptId) {
        if (rootDeptId == null) {
            return Set.of();
        }
        Map<Long, DeptRow> byId = deptMap();
        if (!byId.containsKey(rootDeptId)) {
            return Set.of();
        }
        return collectSubtree(rootDeptId, childrenMap(byId));
    }

    /**
     * 保密区互斥闸: 目标组织节点及其子树不得与「镇江保密区」子树有任何交集
     * （涵盖目标本身为保密区、在保密区子树内、或为保密区祖先节点）。
     */
    public void checkConfidentialFree(Long deptId) {
        if (deptId == null) {
            return;
        }
        Map<Long, DeptRow> byId = deptMap();
        if (!byId.containsKey(deptId)) {
            return;
        }
        Map<Long, List<Long>> children = childrenMap(byId);
        Set<Long> confSubtree = collectConfidentialSubtree(byId, children);
        if (confSubtree.isEmpty()) {
            return;
        }
        for (Long nodeId : collectSubtree(deptId, children)) {
            if (confSubtree.contains(nodeId)) {
                throw BaseErrorCode.DEPT_CONFIDENTIAL_OVERLAP.of();
            }
        }
    }

    private static Set<Long> collectConfidentialSubtree(Map<Long, DeptRow> byId,
            Map<Long, List<Long>> children) {
        Set<Long> roots = new HashSet<>();
        for (DeptRow row : byId.values()) {
            if (BaseConstants.CONFIDENTIAL_DEPT_NAME.equals(row.name())) {
                roots.add(row.id());
            }
        }
        Set<Long> out = new HashSet<>();
        for (Long root : roots) {
            out.addAll(collectSubtree(root, children));
        }
        return out;
    }

    private static Set<Long> collectSubtree(Long rootId, Map<Long, List<Long>> children) {
        Set<Long> visited = new HashSet<>();
        Deque<Long> frontier = new ArrayDeque<>();
        frontier.add(rootId);
        while (!frontier.isEmpty()) {
            Long current = frontier.poll();
            if (visited.add(current)) {
                frontier.addAll(children.getOrDefault(current, List.of()));
            }
        }
        return visited;
    }

    /** 链上挂基地行, 近→远 (上溯全程扫描以发现多挂; 干净数据命中即停等价于只看首个) */
    private List<BaseInfoEntity> basesAlongChain(DeptRow start, Map<Long, DeptRow> byId,
            Map<Long, BaseInfoEntity> attached) {
        List<BaseInfoEntity> hits = new ArrayList<>();
        Set<Long> walked = new HashSet<>();
        DeptRow cursor = start;
        while (cursor != null && walked.add(cursor.id())) {
            BaseInfoEntity hit = attached.get(cursor.id());
            if (hit != null) {
                hits.add(hit);
            }
            cursor = cursor.parentId() == null ? null : byId.get(cursor.parentId());
        }
        return hits;
    }

    /** 祖先链闸: 从父节点起上溯, 任一节点挂有其他基地 = BASE-1038 (点出冲突链全路径) */
    private void checkAncestors(DeptRow node, Map<Long, DeptRow> byId,
            Map<Long, BaseInfoEntity> attached, long exclude) {
        Set<Long> walked = new HashSet<>();
        DeptRow cursor = node.parentId() == null ? null : byId.get(node.parentId());
        while (cursor != null && walked.add(cursor.id())) {
            BaseInfoEntity other = otherThan(attached.get(cursor.id()), exclude);
            if (other != null) {
                throw BaseErrorCode.ANCESTOR_TAKEN.of(pathOf(cursor, byId), other.getName());
            }
            cursor = cursor.parentId() == null ? null : byId.get(cursor.parentId());
        }
    }

    /** 子树闸: 广度收全部子孙, 任一节点挂有其他基地 = BASE-1039 (点出冲突链全路径) */
    private void checkSubtree(Long deptId, Map<Long, DeptRow> byId,
            Map<Long, BaseInfoEntity> attached, long exclude) {
        Map<Long, List<Long>> children = childrenMap(byId);
        Set<Long> walked = new HashSet<>();
        Deque<Long> frontier = new ArrayDeque<>(children.getOrDefault(deptId, List.of()));
        while (!frontier.isEmpty()) {
            Long current = frontier.poll();
            if (!walked.add(current)) {
                continue;
            }
            BaseInfoEntity other = otherThan(attached.get(current), exclude);
            if (other != null) {
                throw BaseErrorCode.SUBTREE_TAKEN.of(pathOf(byId.get(current), byId), other.getName());
            }
            frontier.addAll(children.getOrDefault(current, List.of()));
        }
    }

    /** 全部未删组织节点按 id 折叠 (同退役 BaseExpenseSupport 折叠形状) */
    private Map<Long, DeptRow> deptMap() {
        Map<Long, DeptRow> byId = new LinkedHashMap<>();
        for (DeptRow row : orgRefMapper.allDepartments()) {
            byId.put(row.id(), row);
        }
        return byId;
    }

    /** 挂基地行按 dept_id 折叠 (deleted=false 由 @TableLogic 兜死; 一对一由 partial unique 兜死) */
    private Map<Long, BaseInfoEntity> attachedByDept() {
        Map<Long, BaseInfoEntity> byDept = new LinkedHashMap<>();
        for (BaseInfoEntity row : baseMapper.selectList(Wrappers.<BaseInfoEntity>lambdaQuery()
                .isNotNull(BaseInfoEntity::getDeptId))) {
            byDept.put(row.getDeptId(), row);
        }
        return byDept;
    }

    /** 父 id → 子节点 id 集 (兄弟节点互不冲突, 闸只看祖先链与子树) */
    private Map<Long, List<Long>> childrenMap(Map<Long, DeptRow> byId) {
        Map<Long, List<Long>> children = new LinkedHashMap<>();
        for (DeptRow row : byId.values()) {
            if (row.parentId() != null) {
                children.computeIfAbsent(row.parentId(), k -> new ArrayList<>()).add(row.id());
            }
        }
        return children;
    }

    /** 节点全路径 (根→节点, 「/」连接; 报错文案点链用) */
    private static String pathOf(DeptRow node, Map<Long, DeptRow> byId) {
        List<String> segments = new ArrayList<>();
        Set<Long> walked = new HashSet<>();
        DeptRow cursor = node;
        while (cursor != null && walked.add(cursor.id())) {
            segments.add(0, cursor.name());
            cursor = cursor.parentId() == null ? null : byId.get(cursor.parentId());
        }
        return String.join(OrgConstants.FULL_NAME_SEPARATOR, segments);
    }

    /** 命中行减去自己 (编辑原地保留; 新建 exclude = -1 恒不命中) */
    private static BaseInfoEntity otherThan(BaseInfoEntity hit, long exclude) {
        return hit == null || hit.getId() == exclude ? null : hit;
    }
}
