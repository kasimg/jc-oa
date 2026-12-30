package com.jc.oa.hros.approval.util;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.ApprovalErrorCode;
import com.jc.oa.hros.approval.ApprovalInitiatorNodeConstants;
import com.jc.oa.hros.approval.enums.ApprovalConditionDimEnum;
import com.jc.oa.hros.approval.enums.ApprovalInitiatorKindEnum;
import com.jc.oa.hros.approval.enums.ApprovalRouteKindEnum;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 流程树解析器 (V163, 纯静态住 util/): tree JSONB → 类型化树。结构闸单源: 分支点必配
 * ≥1 条件分支 + 默认分支, 分支名/优先级(1~999, 分支点内唯一)必配, 每分支点分支数、嵌套深度
 * 与节点总数有上限, 全树至少一个审批叶; 叶节点 kind/source/mode/载荷复用 ApprovalNodeParser
 * 单点闸 (RouteNode 同形, 含 V163 dept_tag 来源)。条件行的「维度 × 类型」元数据闸
 * (ApprovalConditionDimEnum.availableDims) 在保存口做 —— 解析器无类型上下文。
 */
public final class ApprovalFlowTreeParser {

    /** 树节点: kind=branch → 分支点; kind=initiator → 树首发起申请节点 (不物化, 求值跳过);
     *  其余 = 叶 (照 RouteNode 载荷, allowAppend = 自选追加, appendScopeKind/Values = 追加范围,
     *  choiceScopeKind/Values = 申请人自选范围)。
     *  initiatorKind/values 仅 initiator 节点非空 (三型 1 部门含下级/2 标签/3 成员, values 空 = 全部) */
    public record FlowItem(String kind, String mode, String source, List<Long> userIds,
            Integer level, List<Long> tagIds, List<Long> deptIds, boolean allowAppend,
            Integer appendScopeKind, List<Long> appendScopeValues,
            Integer choiceScopeKind, List<Long> choiceScopeValues,
            List<FlowBranch> branches, List<FlowItem> defaultNodes, Integer initiatorKind,
            List<String> values, List<String> roleKeys) {

        public static FlowItem leaf(ApprovalNodeParser.RouteNode node) {
            return new FlowItem(node.kind(), node.mode(), node.source(), node.userIds(),
                    node.level(), node.tagIds(), node.deptIds(), node.allowAppend(),
                    node.appendScopeKind(), node.appendScopeValues(),
                    node.choiceScopeKind(), node.choiceScopeValues(),
                    List.of(), List.of(), null, List.of(), node.roleKeys());
        }

        /** 发起申请节点 (不物化; 载荷闸在 {@link ApprovalInitiatorNodeParser}) */
        public static FlowItem initiator(Integer initiatorKind, List<String> values) {
            return new FlowItem(ApprovalInitiatorNodeConstants.KIND_INITIATOR, null, null,
                    List.of(), null, List.of(), List.of(), false, null, List.of(), null,
                    List.of(), List.of(), List.of(), initiatorKind, values, List.of());
        }

        public boolean isBranch() {
            return ApprovalConstants.KIND_BRANCH.equals(kind);
        }

        public boolean isInitiator() {
            return ApprovalInitiatorNodeConstants.KIND_INITIATOR.equals(kind);
        }
    }

    /** 条件分支: 名 + 优先级 (小者先匹配, 第一命中) + AND 条件组 + 子序列 */
    public record FlowBranch(String name, Integer priority, List<FlowCondition> conditions,
            List<FlowItem> nodes) {
    }

    /** 条件行: dept/leaveType/initiator 吃 values; duration/amount 吃 op(1~6)+value(介于再
     *  value2); initiator 另吃 initiatorKind (1 部门含下级/2 标签/3 成员, values = 对应 id 集) */
    public record FlowCondition(String dim, Integer op, List<String> values,
            BigDecimal value, BigDecimal value2, Integer initiatorKind) {

        public ApprovalConditionDimEnum dimEnum() {
            return ApprovalConditionDimEnum.ofKey(dim);
        }
    }

    private ApprovalFlowTreeParser() {
    }

    /** 整树解析 (非法显式拒 APR-1093; 空/非数组/超限/无审批节点都在此挡) */
    public static List<FlowItem> parse(String treeJson) {
        if (!OaTexts.hasText(treeJson)) {
            throw ApprovalErrorCode.FLOW_DEF_INVALID.of(ApprovalConstants.TEXT_NODES_EMPTY);
        }
        List<Map<String, Object>> raw;
        try {
            raw = OaJsonb.readList(treeJson);
        } catch (IllegalStateException e) {
            throw ApprovalErrorCode.FLOW_DEF_INVALID.of(ApprovalConstants.TEXT_TREE_PARSE_INVALID);
        }
        List<FlowItem> items = new ArrayList<>();
        for (Map<String, Object> item : raw) {
            items.add(parseItem(item, 1));
        }
        if (items.isEmpty()) {
            throw ApprovalErrorCode.FLOW_DEF_INVALID.of(ApprovalConstants.TEXT_NODES_EMPTY);
        }
        if (countItems(items) > ApprovalConstants.FLOW_TREE_MAX_NODES) {
            throw ApprovalErrorCode.FLOW_DEF_INVALID.of(String.format(
                    ApprovalConstants.TEXT_TREE_NODES_OVER, ApprovalConstants.FLOW_TREE_MAX_NODES));
        }
        ApprovalInitiatorNodeParser.checkPosition(items);
        if (!hasApprover(items)) {
            throw ApprovalErrorCode.FLOW_DEF_INVALID.of(ApprovalConstants.TEXT_TREE_NO_APPROVER);
        }
        return items;
    }

    /** 单节点: branch → 分支点递归; initiator → 发起申请节点; 其余叶复用 ApprovalNodeParser */
    private static FlowItem parseItem(Map<String, Object> item, int level) {
        String kind = OaTexts.text((String) item.get(ApprovalConstants.NODE_KEY_KIND));
        if (ApprovalConstants.KIND_BRANCH.equals(kind)) {
            return parseBranchPoint(item, level);
        }
        if (ApprovalInitiatorNodeConstants.KIND_INITIATOR.equals(kind)) {
            return ApprovalInitiatorNodeParser.parse(item, level);
        }
        return FlowItem.leaf(ApprovalNodeParser.parseNode(item));
    }

    private static FlowItem parseBranchPoint(Map<String, Object> item, int level) {
        if (level >= ApprovalConstants.FLOW_TREE_MAX_DEPTH) {
            throw ApprovalErrorCode.FLOW_DEF_INVALID.of(String.format(
                    ApprovalConstants.TEXT_TREE_DEPTH_OVER, ApprovalConstants.FLOW_TREE_MAX_DEPTH));
        }
        List<FlowBranch> branches = parseBranches(item.get(ApprovalConstants.NODE_KEY_BRANCHES), level);
        List<FlowItem> defaults = parseChildren(item.get(ApprovalConstants.NODE_KEY_DEFAULT_NODES),
                level, ApprovalConstants.TEXT_TREE_BRANCH_DEFAULT_REQUIRED);
        return new FlowItem(ApprovalConstants.KIND_BRANCH, null, null, List.of(), null,
                List.of(), List.of(), false, null, List.of(), null, List.of(), branches, defaults,
                null, List.of(), List.of());
    }

    /** 条件分支组: 非空 + 分支数上限 + 名/优先级闸 + 分支点内优先级唯一; 子序列 level+1 */
    private static List<FlowBranch> parseBranches(Object raw, int level) {
        List<Map<String, Object>> rows = rawList(raw, ApprovalConstants.TEXT_TREE_BRANCH_EMPTY);
        if (rows.size() > ApprovalConstants.FLOW_TREE_MAX_BRANCHES) {
            throw ApprovalErrorCode.FLOW_DEF_INVALID.of(String.format(
                    ApprovalConstants.TEXT_TREE_BRANCH_OVER, ApprovalConstants.FLOW_TREE_MAX_BRANCHES));
        }
        List<FlowBranch> branches = new ArrayList<>();
        Set<Integer> priorities = new HashSet<>();
        for (Map<String, Object> item : rows) {
            String name = OaTexts.text((String) item.get(ApprovalConstants.BRANCH_KEY_NAME));
            if (!OaTexts.hasText(name)) {
                throw ApprovalErrorCode.FLOW_DEF_INVALID.of(
                        ApprovalConstants.TEXT_TREE_BRANCH_NAME_REQUIRED);
            }
            Integer priority = intOf(item.get(ApprovalConstants.BRANCH_KEY_PRIORITY));
            if (priority == null || priority < 1 || priority > 999) {
                throw ApprovalErrorCode.FLOW_DEF_INVALID.of(ApprovalConstants.TEXT_COND_PRIORITY_RANGE);
            }
            if (!priorities.add(priority)) {
                throw ApprovalErrorCode.FLOW_DEF_INVALID.of(
                        ApprovalConstants.TEXT_TREE_BRANCH_PRIORITY_DUP);
            }
            branches.add(new FlowBranch(name, priority,
                    parseConditions(item.get(ApprovalConstants.BRANCH_KEY_CONDITIONS)),
                    parseChildren(item.get(ApprovalConstants.BRANCH_KEY_NODES), level, null)));
        }
        return branches;
    }

    /** 子序列 (分支 nodes / 分支点 defaultNodes): default 必非空 (required 文案非 null 时) */
    private static List<FlowItem> parseChildren(Object raw, int level, String requiredText) {
        List<Map<String, Object>> rows = rawList(raw, requiredText);
        List<FlowItem> items = new ArrayList<>();
        for (Map<String, Object> item : rows) {
            items.add(parseItem(item, level + 1));
        }
        return items;
    }

    /** 条件组: 非空 + 维度枚举闸 + 各维度载荷闸 (集合维吃 values / 数值维吃 op+value) */
    private static List<FlowCondition> parseConditions(Object raw) {
        List<Map<String, Object>> rows = rawList(raw, ApprovalConstants.TEXT_TREE_CONDITIONS_EMPTY);
        List<FlowCondition> conditions = new ArrayList<>();
        for (Map<String, Object> item : rows) {
            String dimText = OaTexts.text((String) item.get(ApprovalConstants.COND_KEY_DIM));
            ApprovalConditionDimEnum dim = ApprovalConditionDimEnum.ofKey(dimText);
            if (dim == null) {
                throw ApprovalErrorCode.FLOW_DEF_INVALID.of(
                        String.format(ApprovalConstants.TEXT_COND_DIM_UNKNOWN, dimText));
            }
            List<String> values = strValues(item.get(ApprovalConstants.COND_KEY_VALUES));
            Integer op = intOf(item.get(ApprovalConstants.COND_KEY_OP));
            BigDecimal value = decimalOf(item.get(ApprovalConstants.COND_KEY_VALUE));
            BigDecimal value2 = decimalOf(item.get(ApprovalConstants.COND_KEY_VALUE2));
            Integer initiatorKind = intOf(item.get(ApprovalConstants.COND_KEY_INITIATOR_KIND));
            switch (dim) {
                case DEPT, LEAVE_TYPE, INITIATOR -> {
                    if (values.isEmpty()) {
                        throw emptyValues(dim);
                    }
                    if (dim == ApprovalConditionDimEnum.INITIATOR && ApprovalInitiatorKindEnum.ofCode(initiatorKind) == null) {
                        throw ApprovalErrorCode.FLOW_DEF_INVALID.of(ApprovalConstants.TEXT_COND_INITIATOR_KIND_INVALID);
                    }
                }
                case DURATION, DURATION_DAYS, AMOUNT -> {
                    if (op == null || op < 1 || op > 6) {
                        throw ApprovalErrorCode.FLOW_DEF_INVALID.of(ApprovalConstants.TEXT_COND_UNKNOWN_OP);
                    }
                    if (value == null) {
                        throw missingValue(dim);
                    }
                    if (op == 6 && (value2 == null || value2.compareTo(value) < 0)) {
                        throw ApprovalErrorCode.FLOW_DEF_INVALID.of(ApprovalConstants.TEXT_COND_BETWEEN_ORDER);
                    }
                }
            }
            conditions.add(new FlowCondition(dimText, op, values, value, value2, initiatorKind));
        }
        return conditions;
    }

    private static RuntimeException emptyValues(ApprovalConditionDimEnum dim) {
        return ApprovalErrorCode.FLOW_DEF_INVALID.of(
                String.format(ApprovalConstants.TEXT_COND_VALUES_REQUIRED, dim.text()));
    }

    private static RuntimeException missingValue(ApprovalConditionDimEnum dim) {
        return ApprovalErrorCode.FLOW_COND_VALUE_REQUIRED.of(dim.text());
    }

    /** 原始值 → 字符串集合 (数值/字符串都收; null 折空集) */
    private static List<String> strValues(Object raw) {
        List<String> out = new ArrayList<>();
        if (raw instanceof List<?> rows) {
            for (Object row : rows) {
                out.add(OaTexts.text(String.valueOf(row)));
            }
        }
        return out;
    }

    private static Integer intOf(Object raw) {
        if (raw == null) {
            return null;
        }
        return OaTexts.intOr(OaTexts.text(String.valueOf(raw)), null);
    }

    private static BigDecimal decimalOf(Object raw) {
        if (raw == null) {
            return null;
        }
        try {
            return new BigDecimal(OaTexts.text(String.valueOf(raw)));
        } catch (NumberFormatException e) {
            throw ApprovalErrorCode.FLOW_DEF_INVALID.of(
                    String.format(ApprovalConstants.TEXT_COND_VALUE_INVALID, raw));
        }
    }

    /** list 载荷闸: 非数组/空 (required 文案非 null 时) 显式拒 */
    private static List<Map<String, Object>> rawList(Object raw, String requiredText) {
        if (!(raw instanceof List<?> rows) || (rows.isEmpty() && requiredText != null)) {
            throw ApprovalErrorCode.FLOW_DEF_INVALID.of(requiredText);
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object row : rows) {
            if (!(row instanceof Map<?, ?>)) {
                throw ApprovalErrorCode.FLOW_DEF_INVALID.of(ApprovalConstants.TEXT_TREE_PARSE_INVALID);
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> item = (Map<String, Object>) row;
            out.add(item);
        }
        return out;
    }

    /** 节点总数 (叶 + 分支点 + 各分支容器计一; 结构费闸) */
    private static int countItems(List<FlowItem> items) {
        return items.stream().mapToInt(item -> 1 + countChildren(item)).sum();
    }

    private static int countChildren(FlowItem item) {
        if (!item.isBranch()) {
            return 0;
        }
        return countItems(item.defaultNodes()) + item.branches().stream()
                .mapToInt(branch -> countItems(branch.nodes())).sum();
    }

    /** 全树是否含审批叶 (纯抄送/纯分支空壳拒) */
    private static boolean hasApprover(List<FlowItem> items) {
        for (FlowItem item : items) {
            if (!item.isBranch() && ApprovalRouteKindEnum.APPROVER.key().equals(item.kind())) {
                return true;
            }
            if (item.isBranch()) {
                if (hasApprover(item.defaultNodes()) || item.branches().stream()
                        .anyMatch(b -> hasApprover(b.nodes()))) {
                    return true;
                }
            }
        }
        return false;
    }
}
