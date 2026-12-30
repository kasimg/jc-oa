package com.jc.oa.hros.approval.service;

import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.entity.ApprovalFlowDefEntity;
import com.jc.oa.hros.approval.enums.ApprovalInitiatorKindEnum;
import com.jc.oa.hros.approval.enums.ApprovalNodeSourceEnum;
import com.jc.oa.hros.approval.mapper.ApprovalFlowDefMapper;
import com.jc.oa.hros.approval.mapper.ApprovalOrgRefMapper;
import com.jc.oa.hros.approval.util.ApprovalDurationUtils;
import com.jc.oa.hros.approval.util.ApprovalFlowTreeParser;
import com.jc.oa.hros.approval.util.ApprovalFlowTreeParser.FlowBranch;
import com.jc.oa.hros.approval.util.ApprovalFlowTreeParser.FlowCondition;
import com.jc.oa.hros.approval.util.ApprovalFlowTreeParser.FlowItem;
import com.jc.oa.hros.approval.util.ApprovalNodeParser.RouteNode;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.function.Function;

/**
 * 流程模板解析器 (V163 运行时, V172 模板刀扩路由; 刀2 发起范围重构): 默认流程启用
 * (defKind 恒 1, 变体体系退役) → 树走第一命中分支 (优先级序, AND 条件组, 未命中走
 * defaultNodes) → 叶序列拉平 (形状同 RouteNode, ChainService.materialize 直吃)。默认行
 * 缺/停用 = null, 调用方回退 route/自选链旧行为。条件上下文 = 发起人 ∩ 申请部门 ∩ 时长
 * ∩ 假种 ∩ 金额 (与 route 条件同源同口径)。
 *
 * <p>发起全员 (审批发起单源化刀): 发起准入已拆, 树内 initiator 条件此后只做路由分流
 * (左优先命中即停, 命中分支决定节点链); 发起闸只剩类型行 (enabled / apply_hidden) 与
 * 链物化闸, 树不再能挡人发起。</p>
 */
@Service
@RequiredArgsConstructor
public class ApprovalFlowResolveService {

    /** 解析产物: 命中定义 + 拉平叶序列 + 选人派生集 (均 sys_user id 域, 物化直吃;
     *  choiceTagUserIds/choiceDeptUserIds = applicant_choice 叶 kind 2/1 范围值集展开, 独立成组) */
    public record FlowResolved(ApprovalFlowDefEntity def, List<RouteNode> leaves,
            Long deptLeaderUserId, List<Long> leaderUserChain, List<Long> tagUserIds,
            List<Long> deptTagUserIds, List<Long> deptSubtreeUserIds, Long applicantUserId,
            List<Long> choiceTagUserIds, List<Long> choiceDeptUserIds, List<Long> roleUserIds) {
    }

    /** 发起申请节点载荷 (准入闸消费): kind = 1 部门含下级/2 标签/3 指定成员, values 空 = 全部 */
    public record InitiatorScope(Integer kind, List<String> values) {
    }

    /** 条件求值上下文 (发起时可得的值; apply 侧折算后传入)。deptChain = 申请人部门祖先链
     *  含自身 (本刀「申请部门含下级」口径: 勾选部门 ∈ 链 = 申请人部门在其子树内);
     *  labelIds = 申请人标签集 (刀2 empTag 维, 经 hros_employee.sys_user_id 桥投影);
     *  applicantUserId = 发起人 (刀2 initiator 维成员型) */
    private record CondContext(Long deptId, List<Long> deptChain, BigDecimal durationHours,
            BigDecimal spanDays, Integer leaveType, BigDecimal amount, List<Long> labelIds,
            Long applicantUserId) {
    }

    private final ApprovalFlowDefMapper flowDefMapper;
    private final ApprovalOrgRefMapper orgRefMapper;

    @Transactional(readOnly = true)
    public FlowResolved resolve(Integer formType, Long applicantUserId, BigDecimal durationHours,
            BigDecimal spanDays, Integer leaveType, BigDecimal amount) {
        ApprovalFlowDefEntity def = flowDefMapper.defaultByType(formType);
        if (def == null || !Boolean.TRUE.equals(def.getEnabled())) {
            return null;
        }
        Long deptId = deptOf(applicantUserId);
        List<Long> deptChain = deptId == null ? List.of() : orgRefMapper.deptAncestorChain(deptId);
        List<Long> labelIds = orgRefMapper.labelIdsOfApplicant(applicantUserId);
        List<FlowItem> tree = ApprovalFlowTreeParser.parse(def.getTree());
        List<RouteNode> leaves = new ArrayList<>();
        walk(tree, new CondContext(deptId, deptChain, durationHours, spanDays, leaveType, amount,
                labelIds, applicantUserId), leaves);
        return new FlowResolved(def, leaves, leaderOf(deptId), leaderChainOf(leaves, deptId),
                tagUserIdsOf(leaves), deptTagUserIdsOf(leaves), deptSubtreeUserIdsOf(leaves),
                applicantUserId, choiceTagUserIdsOf(leaves), choiceDeptUserIdsOf(leaves),
                roleUserIdsOf(leaves));
    }

    /** 树遍历: 叶直收; 发起申请节点直跳过 (不物化, 不入 out); 分支点取第一命中分支的
     *  子序列 (未命中取 defaultNodes) 递归拉平 */
    private void walk(List<FlowItem> items, CondContext cond, List<RouteNode> out) {
        for (FlowItem item : items) {
            if (item.isInitiator()) {
                continue;
            }
            if (!item.isBranch()) {
                out.add(toLeaf(item));
                continue;
            }
            FlowBranch hit = null;
            for (FlowBranch branch : item.branches()) {
                if (matchBranch(branch, cond)) {
                    hit = branch;
                    break;
                }
            }
            walk(hit == null ? item.defaultNodes() : hit.nodes(), cond, out);
        }
    }

    /** 叶 → RouteNode (字段直映; 解析闸已在保存口做过, 运行时信任库内形状) */
    private RouteNode toLeaf(FlowItem item) {
        return new RouteNode(item.kind(), item.mode(), item.source(), item.userIds(),
                item.level(), item.tagIds(), item.deptIds(), item.allowAppend(),
                item.appendScopeKind(), item.appendScopeValues(),
                item.choiceScopeKind(), item.choiceScopeValues(), item.roleKeys());
    }

    /** 分支命中 = AND 条件组全过 (空条件组 = 不限, 保存口已挡空)。
     *  DEPT 维本刀起含下级: 申请人部门祖先链 (含自身) 任一 id 落在条件值集 = 命中;
     *  INITIATOR 维 (刀2) 与准入共用 {@link #initiatorHit} 一份判定 */
    private boolean matchBranch(FlowBranch branch, CondContext cond) {
        for (FlowCondition c : branch.conditions()) {
            if (!conditionHit(c, cond)) {
                return false;
            }
        }
        return true;
    }

    /** 单条件判定 (matchBranch 按维拆出, 求值语义零变) */
    private boolean conditionHit(FlowCondition c, CondContext cond) {
        return switch (c.dimEnum()) {
            case DEPT -> cond.deptChain().stream()
                    .anyMatch(id -> c.values().contains(String.valueOf(id)));
            case LEAVE_TYPE -> cond.leaveType() != null
                    && c.values().contains(String.valueOf(cond.leaveType()));
            case DURATION -> ApprovalDurationUtils.matches(c.op(), c.value(), c.value2(),
                    cond.durationHours());
            case DURATION_DAYS -> ApprovalDurationUtils.matches(c.op(), c.value(), c.value2(),
                    cond.spanDays());
            case AMOUNT -> ApprovalDurationUtils.matches(c.op(), c.value(), c.value2(),
                    cond.amount());
            case EMP_TAG -> !cond.labelIds().isEmpty() && cond.labelIds().stream()
                    .anyMatch(id -> c.values().contains(String.valueOf(id)));
            case INITIATOR -> initiatorHit(c, cond.applicantUserId(), cond.deptChain(),
                    cond.labelIds());
        };
    }

    /** 发起人条件命中判 (仅路由分流用; 多值 OR 命中任一即中): 1 部门含下级 = 申请人部门
     *  祖先链 (含自身) 与值集相交 (原发起范围 DEPT 判定原样搬); 2 标签 = 申请人标签集与
     *  值集相交 (与 empTag 维同源同口径); 3 成员 = 值集含发起人 id */
    private static boolean initiatorHit(FlowCondition c, Long applicantUserId, List<Long> deptChain,
            List<Long> labelIds) {
        return initiatorHit(c.initiatorKind(), c.values(), applicantUserId, deptChain, labelIds);
    }

    /** 三型命中判定单源 (路由分流与发起准入共用; {@link ApprovalInitiatorKindEnum}) */
    private static boolean initiatorHit(Integer initiatorKind, List<String> values,
            Long applicantUserId, List<Long> deptChain, List<Long> labelIds) {
        return switch (ApprovalInitiatorKindEnum.ofCode(initiatorKind)) {
            case DEPT -> deptChain.stream()
                    .anyMatch(id -> values.contains(String.valueOf(id)));
            case TAG -> !labelIds.isEmpty() && labelIds.stream()
                    .anyMatch(id -> values.contains(String.valueOf(id)));
            case MEMBERS -> values.contains(String.valueOf(applicantUserId));
        };
    }

    /**
     * 发起申请节点判定 (准入闸消费): 该型默认流程未启用/无定义/无该节点 → null (= 不限制);
     * 节点 values 空 = 全部 → null; 否则返回载荷供调用方按当前操作人判命中。
     */
    @Transactional(readOnly = true)
    public InitiatorScope initiatorScopeOf(Integer formType) {
        ApprovalFlowDefEntity def = flowDefMapper.defaultByType(formType);
        if (def == null || !Boolean.TRUE.equals(def.getEnabled())) {
            return null;
        }
        return ApprovalFlowTreeParser.parse(def.getTree()).stream()
                .filter(FlowItem::isInitiator).findFirst()
                .filter(item -> !item.values().isEmpty())
                .map(item -> new InitiatorScope(item.initiatorKind(), item.values()))
                .orElse(null);
    }

    /** 当前操作人是否在发起申请范围内 (无节点/空 values 由 initiatorScopeOf 折 null = 放行) */
    @Transactional(readOnly = true)
    public boolean initiatorAllowed(InitiatorScope scope, Long applicantUserId) {
        if (scope == null) {
            return true;
        }
        Long deptId = deptOf(applicantUserId);
        return initiatorHit(scope.kind(), scope.values(), applicantUserId,
                deptId == null ? List.of() : orgRefMapper.deptAncestorChain(deptId),
                orgRefMapper.labelIdsOfApplicant(applicantUserId));
    }

    private Long deptOf(Long applicantUserId) {
        ApprovalOrgRefMapper.EmployeeDeptRow dept = orgRefMapper.deptOfApplicant(applicantUserId);
        return dept == null ? null : dept.departmentId();
    }

    private Long leaderOf(Long departmentId) {
        if (departmentId == null) {
            return null;
        }
        ApprovalOrgRefMapper.DepartmentRow row = orgRefMapper.leaderOf(departmentId);
        return row == null ? null : row.leaderUserId();
    }

    /** 连续多级负责人链 (叶上有 dept_leader_chain 才查; 级数取叶最大 level) */
    private List<Long> leaderChainOf(List<RouteNode> leaves, Long departmentId) {
        if (departmentId == null) {
            return List.of();
        }
        int maxLevel = leaves.stream()
                .filter(n -> n.sourceEnum() == ApprovalNodeSourceEnum.DEPT_LEADER_CHAIN)
                .mapToInt(n -> n.level() == null ? 1 : n.level())
                .max().orElse(0);
        return maxLevel == 0 ? List.of() : orgRefMapper.leaderChain(departmentId, maxLevel);
    }

    /** 标签选人集 (叶上有 tag 才查; 全叶标签并集一次投影) */
    private List<Long> tagUserIdsOf(List<RouteNode> leaves) {
        List<Long> tagIds = idsOf(leaves, ApprovalNodeSourceEnum.TAG, n -> n.tagIds());
        if (tagIds.isEmpty()) {
            return List.of();
        }
        return orgRefMapper.userIdsByLabelCsv(joinIds(tagIds));
    }

    /** 部门×标签交集选人集 (叶上有 dept_tag 才查) */
    private List<Long> deptTagUserIdsOf(List<RouteNode> leaves) {
        List<RouteNode> nodes = leaves.stream()
                .filter(n -> n.sourceEnum() == ApprovalNodeSourceEnum.DEPT_TAG).toList();
        if (nodes.isEmpty()) {
            return List.of();
        }
        List<Long> deptIds = idsOf(leaves, ApprovalNodeSourceEnum.DEPT_TAG, n -> n.deptIds());
        List<Long> tagIds = idsOf(leaves, ApprovalNodeSourceEnum.DEPT_TAG, n -> n.tagIds());
        return orgRefMapper.userIdsByDeptsAndTags(joinIds(deptIds), joinIds(tagIds));
    }

    /** 部门子树全员选人集 (本刀第 8 种来源; 叶上有 dept_subtree 才查, 勾选部门向下递归展开) */
    private List<Long> deptSubtreeUserIdsOf(List<RouteNode> leaves) {
        List<Long> deptIds = idsOf(leaves, ApprovalNodeSourceEnum.DEPT_SUBTREE, n -> n.deptIds());
        if (deptIds.isEmpty()) {
            return List.of();
        }
        return orgRefMapper.userIdsByDeptSubtree(joinIds(deptIds));
    }

    /** 指定角色选人集 (V327 source=role: 全树叶 roleKeys 并集按角色启用账号展开) */
    private List<Long> roleUserIdsOf(List<RouteNode> leaves) {
        List<String> keys = leaves.stream()
                .filter(n -> n.sourceEnum() == ApprovalNodeSourceEnum.ROLE)
                .flatMap(n -> n.roleKeys().stream())
                .distinct()
                .toList();
        return keys.isEmpty() ? List.of() : orgRefMapper.userIdsByRoleKeysCsv(
                keys.stream().collect(Collectors.joining(ApprovalConstants.NUM_CSV_SEP)));
    }

    /** 申请人自选·标签范围选人集 (仅 applicant_choice 叶 kind=2 值集并集; 无 = 空表) */
    private List<Long> choiceTagUserIdsOf(List<RouteNode> leaves) {
        List<Long> tagIds = choiceScopeIdsOf(leaves, ApprovalInitiatorKindEnum.TAG);
        return tagIds.isEmpty() ? List.of() : orgRefMapper.userIdsByLabelCsv(joinIds(tagIds));
    }

    /** 申请人自选·部门范围选人集 (仅 applicant_choice 叶 kind=1 值集并集; 无 = 空表) */
    private List<Long> choiceDeptUserIdsOf(List<RouteNode> leaves) {
        List<Long> deptIds = choiceScopeIdsOf(leaves, ApprovalInitiatorKindEnum.DEPT);
        return deptIds.isEmpty() ? List.of() : orgRefMapper.userIdsByDeptSubtree(joinIds(deptIds));
    }

    /** 指定 kind 的 applicant_choice 范围值集并集去重 (kind 0/null 不参与) */
    private List<Long> choiceScopeIdsOf(List<RouteNode> leaves, ApprovalInitiatorKindEnum kind) {
        return leaves.stream()
                .filter(n -> n.sourceEnum() == ApprovalNodeSourceEnum.APPLICANT_CHOICE)
                .filter(n -> ApprovalInitiatorKindEnum.ofCode(n.choiceScopeKind()) == kind)
                .flatMap(n -> n.choiceScopeValues().stream()).distinct().toList();
    }

    /** 指定来源叶的指定 id 载荷并集去重 */
    private List<Long> idsOf(List<RouteNode> leaves, ApprovalNodeSourceEnum source,
            Function<RouteNode, List<Long>> picker) {
        return leaves.stream().filter(n -> n.sourceEnum() == source).flatMap(n -> picker.apply(n).stream())
                .distinct().toList();
    }

    private String joinIds(List<Long> ids) {
        return ids.stream().map(String::valueOf)
                .collect(Collectors.joining(ApprovalConstants.NUM_CSV_SEP));
    }
}
