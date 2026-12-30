package com.jc.oa.hros.approval.service;

import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.entity.ApprovalFlowDefEntity;
import com.jc.oa.hros.approval.enums.ApprovalInitiatorKindEnum;
import com.jc.oa.hros.approval.enums.ApprovalNodeModeEnum;
import com.jc.oa.hros.approval.enums.ApprovalNodeSourceEnum;
import com.jc.oa.hros.approval.mapper.ApprovalFlowDefMapper;
import com.jc.oa.hros.approval.mapper.ApprovalOrgRefMapper;
import com.jc.oa.hros.approval.util.ApprovalFlowTreeParser;
import com.jc.oa.hros.approval.util.ApprovalFlowTreeParser.FlowBranch;
import com.jc.oa.hros.approval.util.ApprovalFlowTreeParser.FlowItem;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 单人节点发起选人候选查询 (刀① flowdef 读口): 整树 mode=single 且候选多人的审批叶,
 * 各出一条 {source, userIds} 供发起页出单选选人框。候选口径与物化同源
 * ({@link ApprovalChainService#membersOf}): 成员 = 节点载荷; 标签 / 部门含下级 = 全树同源叶
 * 并集展开 (与派生集单源一致, 发起页选项不会给出服务端会拒的人)。按型可算, 不依赖申请人。
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ApprovalSingleChoiceQueryService {

    /** 一个待发起选人的单人节点 (source = ApprovalNodeSourceEnum 键; userIds = sys_user id 候选) */
    public record SingleChoiceNode(String source, List<Long> userIds) {
    }

    /** 申请人自选范围读口 (切片 D): needsChoice = 树内是否有 applicant_choice 叶; choiceUserIds =
     *  所有带范围 (kind 1/2/3) 节点允许集交集 (展开后 sys_user id); null = 不限 (无节点/全 kind 0) */
    public record ChoiceScope(boolean needsChoice, List<Long> choiceUserIds) {
    }

    private final ApprovalFlowDefMapper flowDefMapper;
    private final ApprovalOrgRefMapper orgRefMapper;

    public List<SingleChoiceNode> nodesOf(Integer formType) {
        ApprovalFlowDefEntity def = flowDefMapper.defaultByType(formType);
        if (def == null || !Boolean.TRUE.equals(def.getEnabled())) {
            return List.of();
        }
        List<FlowItem> leaves = new ArrayList<>();
        collectLeaves(ApprovalFlowTreeParser.parse(def.getTree()), leaves);
        return singleNodesOf(leaves, sourceUsersOf(leaves));
    }

    /** 标签/部门子树叶子展开出的全员集 (无命中 = 空表) */
    private SourceUsers sourceUsersOf(List<FlowItem> leaves) {
        Set<Long> tagIds = idsOf(leaves, ApprovalNodeSourceEnum.TAG, FlowItem::tagIds);
        Set<Long> subtreeDeptIds = idsOf(leaves, ApprovalNodeSourceEnum.DEPT_SUBTREE,
                FlowItem::deptIds);
        List<Long> tagUsers = tagIds.isEmpty() ? List.of()
                : orgRefMapper.userIdsByLabelCsv(joinIds(tagIds));
        List<Long> subtreeUsers = subtreeDeptIds.isEmpty() ? List.of()
                : orgRefMapper.userIdsByDeptSubtree(joinIds(subtreeDeptIds));
        Set<String> roleKeys = leaves.stream()
                .filter(leaf -> ApprovalNodeSourceEnum.ofKey(leaf.source()) == ApprovalNodeSourceEnum.ROLE)
                .flatMap(leaf -> leaf.roleKeys().stream()).collect(Collectors.toSet());
        List<Long> roleUsers = roleKeys.isEmpty() ? List.of()
                : orgRefMapper.userIdsByRoleKeysCsv(
                        roleKeys.stream().collect(Collectors.joining(ApprovalConstants.NUM_CSV_SEP)));
        return new SourceUsers(tagUsers, subtreeUsers, roleUsers);
    }

    /** 单人节点候选收口 (多人节点/未知来源不着行) */
    private static List<SingleChoiceNode> singleNodesOf(List<FlowItem> leaves, SourceUsers users) {
        List<SingleChoiceNode> out = new ArrayList<>();
        for (FlowItem leaf : leaves) {
            ApprovalNodeSourceEnum source = ApprovalNodeSourceEnum.ofKey(leaf.source());
            if (source == null || !ApprovalNodeModeEnum.SINGLE.key().equals(leaf.mode())) {
                continue;
            }
            List<Long> nodeUsers = switch (source) {
                case MEMBERS -> leaf.userIds();
                case TAG -> users.tagUsers();
                case DEPT_SUBTREE -> users.subtreeUsers();
                case ROLE -> users.roleUsers();
                default -> List.of();
            };
            if (nodeUsers.size() > 1) {
                out.add(new SingleChoiceNode(leaf.source(), nodeUsers));
            }
        }
        return out;
    }

    /** 来源展开集 (标签/部门子树两组, 供单个用例循环内取用) */
    private record SourceUsers(List<Long> tagUsers, List<Long> subtreeUsers, List<Long> roleUsers) {
    }

    /** 按型算申请人自选范围 (无启用定义/树内无 applicant_choice = 不出手选信号, 允许集不限) */
    public ChoiceScope choiceScopeOf(Integer formType) {
        ApprovalFlowDefEntity def = flowDefMapper.defaultByType(formType);
        if (def == null || !Boolean.TRUE.equals(def.getEnabled())) {
            return new ChoiceScope(false, null);
        }
        List<FlowItem> leaves = new ArrayList<>();
        collectLeaves(ApprovalFlowTreeParser.parse(def.getTree()), leaves);
        List<FlowItem> choiceLeaves = leaves.stream()
                .filter(leaf -> ApprovalNodeSourceEnum.ofKey(leaf.source())
                        == ApprovalNodeSourceEnum.APPLICANT_CHOICE)
                .toList();
        if (choiceLeaves.isEmpty()) {
            return new ChoiceScope(false, null);
        }
        Set<Long> allowed = null;
        for (FlowItem leaf : choiceLeaves) {
            Set<Long> one = scopeUsersOf(leaf);
            if (one == null) {
                continue;
            }
            if (allowed == null) {
                allowed = new LinkedHashSet<>(one);
            } else {
                allowed.retainAll(one);
            }
        }
        return new ChoiceScope(true, allowed == null ? null : List.copyOf(allowed));
    }

    /** 单节点范围允许集 (kind null/0 = null 不限; 1 部门子树 / 2 标签展开 / 3 值集直取) */
    private Set<Long> scopeUsersOf(FlowItem leaf) {
        if (leaf.choiceScopeKind() == null || leaf.choiceScopeKind() == 0) {
            return null;
        }
        Set<Long> ids = new LinkedHashSet<>(leaf.choiceScopeValues());
        return switch (ApprovalInitiatorKindEnum.ofCode(leaf.choiceScopeKind())) {
            case DEPT -> new LinkedHashSet<>(orgRefMapper.userIdsByDeptSubtree(joinIds(ids)));
            case TAG -> new LinkedHashSet<>(orgRefMapper.userIdsByLabelCsv(joinIds(ids)));
            case MEMBERS -> ids;
        };
    }

    /** 整树递归收审批叶 (分支臂与默认列都扫; 不按命中分支收窄, 与自选追加允许集同口径) */
    private void collectLeaves(List<FlowItem> items, List<FlowItem> out) {
        for (FlowItem item : items) {
            if (item.isInitiator()) {
                continue;
            }
            if (!item.isBranch()) {
                out.add(item);
                continue;
            }
            for (FlowBranch branch : item.branches()) {
                collectLeaves(branch.nodes(), out);
            }
            collectLeaves(item.defaultNodes(), out);
        }
    }

    /** 指定来源叶的指定 id 载荷并集 (物化派生集同口径) */
    private Set<Long> idsOf(List<FlowItem> leaves, ApprovalNodeSourceEnum source,
            Function<FlowItem, List<Long>> picker) {
        Set<Long> ids = new LinkedHashSet<>();
        for (FlowItem leaf : leaves) {
            if (ApprovalNodeSourceEnum.ofKey(leaf.source()) == source) {
                ids.addAll(picker.apply(leaf));
            }
        }
        return ids;
    }

    private String joinIds(Set<Long> ids) {
        return ids.stream().map(String::valueOf)
                .collect(Collectors.joining(ApprovalConstants.NUM_CSV_SEP));
    }
}