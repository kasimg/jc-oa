package com.jc.oa.hros.approval.service;

import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.entity.ApprovalFlowDefEntity;
import com.jc.oa.hros.approval.enums.ApprovalInitiatorKindEnum;
import com.jc.oa.hros.approval.enums.ApprovalRouteKindEnum;
import com.jc.oa.hros.approval.mapper.ApprovalFlowDefMapper;
import com.jc.oa.hros.approval.mapper.ApprovalOrgRefMapper;
import com.jc.oa.hros.approval.util.ApprovalFlowTreeParser;
import com.jc.oa.hros.approval.util.ApprovalFlowTreeParser.FlowBranch;
import com.jc.oa.hros.approval.util.ApprovalFlowTreeParser.FlowItem;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 自选追加允许集查询 (本刀): allowAppend 叶范围展开单源 —— apply 校验器与 flowdef 读口
 * 共用, 前端只吃展开后的 sys_user id。按 formType 可算, 不依赖申请人上下文; 整树全部
 * allowAppend 节点参与 (不按命中分支收窄, 与发起页候选一致)。队列字段 null = 不限
 * (无该类 allowAppend 节点 / 同类任一节点未配范围 / 无启用定义), 存量零迁移零新拒。
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ApprovalAppendScopeQueryService {

    /** 两队列允许集 (sys_user id; 字段 null = 该队列不限) */
    public record AppendScope(List<Long> approverUserIds, List<Long> ccUserIds) {
    }

    private final ApprovalFlowDefMapper flowDefMapper;
    private final ApprovalOrgRefMapper orgRefMapper;

    /** 按型算允许集 (无启用默认定义 = null, 调用方视作全不限) */
    public AppendScope appendScopeOf(Integer formType) {
        ApprovalFlowDefEntity def = flowDefMapper.defaultByType(formType);
        if (def == null || !Boolean.TRUE.equals(def.getEnabled())) {
            return null;
        }
        List<FlowItem> appendLeaves = new ArrayList<>();
        collectAppendLeaves(ApprovalFlowTreeParser.parse(def.getTree()), appendLeaves);
        return new AppendScope(appendIdsOf(appendLeaves, ApprovalRouteKindEnum.APPROVER),
                appendIdsOf(appendLeaves, ApprovalRouteKindEnum.CC));
    }

    /** 整树递归收 allowAppend 叶 (不按命中分支收窄: 发起侧候选 = 各节点范围并集, 与前端一致) */
    private void collectAppendLeaves(List<FlowItem> items, List<FlowItem> out) {
        for (FlowItem item : items) {
            if (item.isBranch()) {
                for (FlowBranch branch : item.branches()) {
                    collectAppendLeaves(branch.nodes(), out);
                }
                collectAppendLeaves(item.defaultNodes(), out);
                continue;
            }
            if (!item.isInitiator() && item.allowAppend()) {
                out.add(item);
            }
        }
    }

    /** 单队列允许集: 无节点/任一节点未配范围 = null 不限; 否则三型展开并集去重 */
    private List<Long> appendIdsOf(List<FlowItem> leaves, ApprovalRouteKindEnum kind) {
        List<FlowItem> scoped = leaves.stream().filter(i -> kind.key().equals(i.kind())).toList();
        if (scoped.isEmpty() || scoped.stream().anyMatch(i -> i.appendScopeKind() == null)) {
            return null;
        }
        Set<Long> deptIds = new LinkedHashSet<>();
        Set<Long> tagIds = new LinkedHashSet<>();
        Set<Long> memberIds = new LinkedHashSet<>();
        for (FlowItem node : scoped) {
            switch (ApprovalInitiatorKindEnum.ofCode(node.appendScopeKind())) {
                case DEPT -> deptIds.addAll(node.appendScopeValues());
                case TAG -> tagIds.addAll(node.appendScopeValues());
                case MEMBERS -> memberIds.addAll(node.appendScopeValues());
            }
        }
        Set<Long> allowed = new LinkedHashSet<>();
        if (!deptIds.isEmpty()) {
            allowed.addAll(orgRefMapper.userIdsByDeptSubtree(joinIds(deptIds)));
        }
        if (!tagIds.isEmpty()) {
            allowed.addAll(orgRefMapper.userIdsByLabelCsv(joinIds(tagIds)));
        }
        allowed.addAll(memberIds);
        return List.copyOf(allowed);
    }

    /** id 集 → 无空格 CSV (mapper string_to_array 入参单源) */
    private String joinIds(Set<Long> ids) {
        return ids.stream().map(String::valueOf)
                .collect(Collectors.joining(ApprovalConstants.NUM_CSV_SEP));
    }
}