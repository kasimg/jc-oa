package com.jc.oa.hros.approval.util;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.approval.ApprovalAppendScopeConstants;
import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.ApprovalErrorCode;
import com.jc.oa.hros.approval.enums.ApprovalInitiatorKindEnum;
import com.jc.oa.hros.approval.enums.ApprovalNodeModeEnum;
import com.jc.oa.hros.approval.enums.ApprovalNodeSourceEnum;
import com.jc.oa.hros.approval.enums.ApprovalRouteKindEnum;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 路由节点链解析单源 (V145/V158, 纯静态住 util/): nodes JSONB → 类型化节点列表。
 * 形状: [{kind: approver|cc, mode: sequence|any|all, source: members|dept_leader|
 * applicant_choice|dept_leader_chain|tag|applicant_self, userIds: [sys_user id 字符串],
 * level: 级数(仅 dept_leader_chain), tagIds: [label id](仅 tag), allowAppend: true(仅开时写),
 * appendScopeKind: 1/2/3 + appendScopeValues: [id](仅 allowAppend 且配范围时写)}]; 非法形状显式拒
 * (APR-1084/1079), 不静默折默认 —— 路由配置错会导致单据走错人, 必须在保存口挡住。
 */
public final class ApprovalNodeParser {

    /** 类型化节点 (解析产物; level/tagIds/deptIds 仅多级负责人/标签/部门×标签来源消费, 其余恒 null/空;
     *  allowAppend = 允许发起人在配置成员之外自选追加, 缺键/false = 存量行为;
     *  appendScopeKind/appendScopeValues = 自选追加范围 (1 部门含下级/2 标签/3 指定成员, 缺键 = 不限);
     *  choiceScopeKind/choiceScopeValues = 申请人自选范围 (仅 applicant_choice 叶, 0 不限/1 部门含下级/
     *  2 标签/3 指定成员, 缺键 = 不限);
     *  roleKeys = 仅 source=role 消费 (角色 role_key 字符串列表, 提交时按角色启用账号展开) */
    public record RouteNode(String kind, String mode, String source, List<Long> userIds,
            Integer level, List<Long> tagIds, List<Long> deptIds, boolean allowAppend,
            Integer appendScopeKind, List<Long> appendScopeValues,
            Integer choiceScopeKind, List<Long> choiceScopeValues, List<String> roleKeys) {

        /** 兼容旧形状构造 (无 level/tagIds/deptIds/allowAppend/范围载荷的来源) */
        public RouteNode(String kind, String mode, String source, List<Long> userIds) {
            this(kind, mode, source, userIds, null, List.of(), List.of(), false, null, List.of(),
                    null, List.of(), List.of());
        }

        /** 兼容 allowAppend 刀形状构造 (无自选追加范围载荷的来源) */
        public RouteNode(String kind, String mode, String source, List<Long> userIds,
                Integer level, List<Long> tagIds, List<Long> deptIds, boolean allowAppend) {
            this(kind, mode, source, userIds, level, tagIds, deptIds, allowAppend, null, List.of(),
                    null, List.of(), List.of());
        }

        /** 兼容范围载荷刀形状构造 (无 roleKeys 的来源) */
        public RouteNode(String kind, String mode, String source, List<Long> userIds,
                Integer level, List<Long> tagIds, List<Long> deptIds, boolean allowAppend,
                Integer appendScopeKind, List<Long> appendScopeValues,
                Integer choiceScopeKind, List<Long> choiceScopeValues) {
            this(kind, mode, source, userIds, level, tagIds, deptIds, allowAppend,
                    appendScopeKind, appendScopeValues, choiceScopeKind, choiceScopeValues, List.of());
        }

        public ApprovalRouteKindEnum kindEnum() {
            return ApprovalRouteKindEnum.ofKey(kind);
        }

        public ApprovalNodeModeEnum modeEnum() {
            return ApprovalNodeModeEnum.ofKey(mode);
        }

        public ApprovalNodeSourceEnum sourceEnum() {
            return ApprovalNodeSourceEnum.ofKey(source);
        }
    }

    private ApprovalNodeParser() {
    }

    /** 解析节点链 JSON (非法/空链显式拒); userIds 逐项数字闸 */
    public static List<RouteNode> parse(String nodesJson) {
        if (!OaTexts.hasText(nodesJson)) {
            throw ApprovalErrorCode.ROUTE_NODES_PARSE_INVALID.of();
        }
        List<Map<String, Object>> raw;
        try {
            raw = OaJsonb.readList(nodesJson);
        } catch (IllegalStateException e) {
            throw ApprovalErrorCode.ROUTE_NODES_PARSE_INVALID.of();
        }
        if (raw.isEmpty()) {
            throw ApprovalErrorCode.ROUTE_NODES_INVALID.of(ApprovalConstants.TEXT_NODES_EMPTY);
        }
        List<RouteNode> nodes = new ArrayList<>();
        for (Map<String, Object> item : raw) {
            nodes.add(parseNode(item));
        }
        return nodes;
    }

    /** 单节点解析 (kind/source/mode 闸 + 来源各自载荷闸; 包内共用 —— 流程树叶同形复用) */
    static RouteNode parseNode(Map<String, Object> item) {
        String kind = OaTexts.text((String) item.get(ApprovalConstants.NODE_KEY_KIND));
        if (ApprovalRouteKindEnum.ofKey(kind) == null) {
            throw ApprovalErrorCode.ROUTE_NODES_INVALID.of(
                    String.format(ApprovalConstants.TEXT_UNKNOWN_KIND, kind));
        }
        String source = OaTexts.text((String) item.get(ApprovalConstants.NODE_KEY_SOURCE));
        ApprovalNodeSourceEnum sourceEnum = ApprovalNodeSourceEnum.ofKey(source);
        if (sourceEnum == null) {
            throw ApprovalErrorCode.ROUTE_NODES_INVALID.of(
                    String.format(ApprovalConstants.TEXT_UNKNOWN_SOURCE, source));
        }
        String mode = nodeMode(kind, OaTexts.text((String) item.get(ApprovalConstants.NODE_KEY_MODE)));
        boolean allowAppend = allowAppendOf(item);
        RouteNode node;
        if (sourceEnum == ApprovalNodeSourceEnum.DEPT_LEADER_CHAIN) {
            node = new RouteNode(kind, mode, source, List.of(), levelOf(item), List.of(), List.of(),
                    allowAppend);
        } else if (sourceEnum == ApprovalNodeSourceEnum.TAG) {
            List<Long> tags = idList(item.get(ApprovalConstants.NODE_KEY_TAG_IDS));
            if (tags.isEmpty()) {
                throw ApprovalErrorCode.ROUTE_NODES_INVALID.of(ApprovalConstants.TEXT_TAGS_EMPTY);
            }
            node = new RouteNode(kind, mode, source, List.of(), null, tags, List.of(), allowAppend);
        } else if (sourceEnum == ApprovalNodeSourceEnum.DEPT_TAG) {
            node = deptTagNode(item, kind, mode, source, allowAppend);
        } else if (sourceEnum == ApprovalNodeSourceEnum.DEPT_SUBTREE) {
            node = deptSubtreeNode(item, kind, mode, source, allowAppend);
        } else if (sourceEnum == ApprovalNodeSourceEnum.ROLE) {
            node = roleNode(item, kind, mode, source, allowAppend);
        } else if (sourceEnum != ApprovalNodeSourceEnum.MEMBERS) {
            node = new RouteNode(kind, mode, source, List.of(), null, List.of(), List.of(),
                    allowAppend);
        } else {
            node = membersNode(item, kind, mode, source, allowAppend);
        }
        return withChoiceScope(withAppendScope(node, item), item);
    }

    /** 自选追加范围载荷闸 (仅 allowAppend=true 节点消费; 缺键/null kind = 不限且忽略 values;
     *  kind 须 ∈ 1/2/3, 有型必有值, values 逐项数字闸同 userIds; allowAppend=false 不做语义) */
    private static RouteNode withAppendScope(RouteNode node, Map<String, Object> item) {
        if (!node.allowAppend()) {
            return node;
        }
        Object rawKind = item.get(ApprovalAppendScopeConstants.NODE_KEY_APPEND_SCOPE_KIND);
        if (rawKind == null) {
            return node;
        }
        Integer scopeKind = OaTexts.intOr(OaTexts.text(String.valueOf(rawKind)), null);
        if (ApprovalInitiatorKindEnum.ofCode(scopeKind) == null) {
            throw ApprovalErrorCode.ROUTE_NODES_INVALID.of(
                    ApprovalAppendScopeConstants.TEXT_APPEND_SCOPE_KIND_INVALID);
        }
        List<Long> values = idList(item.get(ApprovalAppendScopeConstants.NODE_KEY_APPEND_SCOPE_VALUES));
        if (values.isEmpty()) {
            throw ApprovalErrorCode.ROUTE_NODES_INVALID.of(
                    ApprovalAppendScopeConstants.TEXT_APPEND_SCOPE_VALUES_EMPTY);
        }
        return new RouteNode(node.kind(), node.mode(), node.source(), node.userIds(), node.level(),
                node.tagIds(), node.deptIds(), node.allowAppend(), scopeKind, values,
                node.choiceScopeKind(), node.choiceScopeValues(), node.roleKeys());
    }

    /** 申请人自选范围载荷闸 (切片 D; 仅 source=applicant_choice 节点消费; 缺键/null kind = 不限且
     *  忽略 values; kind 须 ∈ 0..3 (0 显式不限), kind 1/2/3 有型必有值 —— 独立于 appendScope 闸,
     *  后者只收 1/2/3 会误拒 kind 0) */
    private static RouteNode withChoiceScope(RouteNode node, Map<String, Object> item) {
        if (node.sourceEnum() != ApprovalNodeSourceEnum.APPLICANT_CHOICE) {
            return node;
        }
        Object rawKind = item.get(ApprovalAppendScopeConstants.NODE_KEY_CHOICE_SCOPE_KIND);
        if (rawKind == null) {
            return node;
        }
        Integer scopeKind = OaTexts.intOr(OaTexts.text(String.valueOf(rawKind)), null);
        if (scopeKind == null || scopeKind < 0 || scopeKind > 3) {
            throw ApprovalErrorCode.ROUTE_NODES_INVALID.of(
                    ApprovalAppendScopeConstants.TEXT_CHOICE_SCOPE_KIND_INVALID);
        }
        List<Long> values = scopeKind == 0 ? List.of()
                : idList(item.get(ApprovalAppendScopeConstants.NODE_KEY_CHOICE_SCOPE_VALUES));
        if (scopeKind != 0 && values.isEmpty()) {
            throw ApprovalErrorCode.ROUTE_NODES_INVALID.of(
                    ApprovalAppendScopeConstants.TEXT_CHOICE_SCOPE_VALUES_EMPTY);
        }
        return new RouteNode(node.kind(), node.mode(), node.source(), node.userIds(), node.level(),
                node.tagIds(), node.deptIds(), node.allowAppend(), node.appendScopeKind(),
                node.appendScopeValues(), scopeKind, values, node.roleKeys());
    }

    /** 指定成员载荷闸 (allowAppend = 纯自选节点时允许空配置成员, 追加在运行时选人侧) */
    private static RouteNode membersNode(Map<String, Object> item, String kind, String mode,
            String source, boolean allowAppend) {
        List<Long> ids = idList(item.get(ApprovalConstants.NODE_KEY_USER_IDS));
        if (ids.isEmpty() && !allowAppend) {
            throw ApprovalErrorCode.ROUTE_NODES_INVALID.of(ApprovalConstants.TEXT_MEMBERS_EMPTY);
        }
        return new RouteNode(kind, mode, source, ids, null, List.of(), List.of(), allowAppend);
    }

    /** 「允许发起人自选追加」开关 (仅布尔 true 算开; 缺键/其他值 = false, 存量零迁移) */
    private static boolean allowAppendOf(Map<String, Object> item) {
        return Boolean.TRUE.equals(item.get(ApprovalConstants.NODE_KEY_ALLOW_APPEND));
    }

    /** 部门×标签载荷闸 (V163: 两集都必须非空, 缺一即拒) */
    private static RouteNode deptTagNode(Map<String, Object> item, String kind, String mode,
            String source, boolean allowAppend) {
        List<Long> depts = idList(item.get(ApprovalConstants.NODE_KEY_DEPT_IDS));
        List<Long> tags = idList(item.get(ApprovalConstants.NODE_KEY_TAG_IDS));
        if (depts.isEmpty() || tags.isEmpty()) {
            throw ApprovalErrorCode.ROUTE_NODES_INVALID.of(ApprovalConstants.TEXT_COND_DEPT_TAG_EMPTY);
        }
        return new RouteNode(kind, mode, source, List.of(), null, tags, depts, allowAppend);
    }

    /** 部门含下级载荷闸 (本刀第 8 种: 勾选部门集非空, 子树展开在运行时选人侧) */
    private static RouteNode deptSubtreeNode(Map<String, Object> item, String kind, String mode,
            String source, boolean allowAppend) {
        List<Long> depts = idList(item.get(ApprovalConstants.NODE_KEY_DEPT_IDS));
        if (depts.isEmpty()) {
            throw ApprovalErrorCode.ROUTE_NODES_INVALID.of(ApprovalConstants.TEXT_DEPT_SUBTREE_EMPTY);
        }
        return new RouteNode(kind, mode, source, List.of(), null, List.of(), depts, allowAppend);
    }

    /** 指定角色载荷闸 (V327: roleKeys 非空字符串数组; 角色展开在提交时按 sys_role.role_key 现查) */
    private static RouteNode roleNode(Map<String, Object> item, String kind, String mode,
            String source, boolean allowAppend) {
        List<String> keys = new ArrayList<>();
        if (item.get(ApprovalConstants.NODE_KEY_ROLE_KEYS) instanceof List<?> raw) {
            for (Object one : raw) {
                String key = OaTexts.trim(OaTexts.text(String.valueOf(one)));
                if (OaTexts.hasText(key)) {
                    keys.add(key);
                }
            }
        }
        if (keys.isEmpty()) {
            throw ApprovalErrorCode.ROUTE_NODES_INVALID.of(ApprovalConstants.TEXT_ROLE_KEYS_EMPTY);
        }
        return new RouteNode(kind, mode, source, List.of(), null, List.of(), List.of(),
                allowAppend, null, List.of(), null, List.of(), List.copyOf(keys));
    }

    /** 连续多级负责人级数闸 (1~5; 缺失/越界 APR-1079 —— 级数是配置不是运行时输入) */
    private static Integer levelOf(Map<String, Object> item) {        Object raw = item.get(ApprovalConstants.NODE_KEY_LEVEL);
        int level;
        try {
            level = Integer.parseInt(OaTexts.text(String.valueOf(raw)));
        } catch (NumberFormatException e) {
            throw ApprovalErrorCode.ROUTE_NODES_INVALID.of(ApprovalConstants.TEXT_LEVEL_INVALID);
        }
        if (level < 1 || level > 5) {
            throw ApprovalErrorCode.ROUTE_NODES_INVALID.of(ApprovalConstants.TEXT_LEVEL_INVALID);
        }
        return level;
    }

    /** 审批方式闸 (cc 节点无方式, 折依次; 非法显式拒) */
    private static String nodeMode(String kind, String mode) {
        if (ApprovalRouteKindEnum.CC.key().equals(kind)) {
            return ApprovalNodeModeEnum.SEQUENCE.key();
        }
        if (ApprovalNodeModeEnum.ofKey(mode) == null) {
            throw ApprovalErrorCode.ROUTE_NODES_INVALID.of(
                    String.format(ApprovalConstants.TEXT_UNKNOWN_MODE, mode));
        }
        return mode;
    }

    /** userIds 原始值 → 数值列表 (元素非法 APR-1079; 空值跳过) */
    private static List<Long> idList(Object raw) {
        List<Long> ids = new ArrayList<>();
        if (!(raw instanceof List<?> items)) {
            return ids;
        }
        for (Object item : items) {
            Long id = OrgIdUtils.parseOrNull(OaTexts.text(String.valueOf(item)));
            if (id == null) {
                throw ApprovalErrorCode.ROUTE_NODES_INVALID.of(
                        ApprovalConstants.TEXT_MEMBER_ID_INVALID);
            }
            ids.add(id);
        }
        return ids;
    }
}
