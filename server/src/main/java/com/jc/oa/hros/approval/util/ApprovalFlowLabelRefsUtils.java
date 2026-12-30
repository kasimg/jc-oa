package com.jc.oa.hros.approval.util;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.approval.ApprovalAppendScopeConstants;
import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.ApprovalInitiatorNodeConstants;
import com.jc.oa.hros.approval.enums.ApprovalConditionDimEnum;
import com.jc.oa.hros.approval.enums.ApprovalInitiatorKindEnum;
import com.jc.oa.hros.approval.enums.ApprovalNodeSourceEnum;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 员工标签合并的流程引用改写 (纯静态住 util/): 旧标签 id 全部改指目标 id, 类型保真 (列表元素
 * 原为字符串/数字各自保持), 同值去重; 五类落点 —— 条件 values (dim=empTag / initiator+kind=标签)、
 * 发起申请节点 values、节点 tagIds (source=tag/dept_tag)、自选追加范围 values (kind=2);
 * 旧路由 nodes 复用同两处节点载荷。只动引用值, 不改树结构; 无引用返回原文 (含空串)。
 */
public final class ApprovalFlowLabelRefsUtils {

    private ApprovalFlowLabelRefsUtils() {
    }

    /** 流程树引用改写 (tree JSONB → 新原文; 无变化返回原对象) */
    public static String rewriteTree(String treeJson, long oldId, long newId) {
        if (!OaTexts.hasText(treeJson)) {
            return treeJson;
        }
        List<Map<String, Object>> items = OaJsonb.readList(treeJson);
        return rewriteItems(items, oldId, newId) ? OaJsonb.write(items) : treeJson;
    }

    /** 路由节点链引用改写 (nodes JSONB → 新原文; 无变化返回原对象) */
    public static String rewriteNodes(String nodesJson, long oldId, long newId) {
        if (!OaTexts.hasText(nodesJson)) {
            return nodesJson;
        }
        List<Map<String, Object>> nodes = OaJsonb.readList(nodesJson);
        boolean changed = false;
        for (Map<String, Object> node : nodes) {
            changed |= rewriteNodePayload(node, oldId, newId);
        }
        return changed ? OaJsonb.write(nodes) : nodesJson;
    }

    private static boolean rewriteItems(List<Map<String, Object>> items, long oldId, long newId) {
        boolean changed = false;
        for (Map<String, Object> item : items) {
            changed |= rewriteItem(item, oldId, newId);
        }
        return changed;
    }

    private static boolean rewriteItem(Map<String, Object> item, long oldId, long newId) {
        String kind = OaTexts.text(item.get(ApprovalConstants.NODE_KEY_KIND));
        if (ApprovalConstants.KIND_BRANCH.equals(kind)) {
            return rewriteBranches(item.get(ApprovalConstants.NODE_KEY_BRANCHES), oldId, newId)
                    | rewriteItems(mapsOf(item.get(ApprovalConstants.NODE_KEY_DEFAULT_NODES)),
                            oldId, newId);
        }
        if (ApprovalInitiatorNodeConstants.KIND_INITIATOR.equals(kind)) {
            return initiatorKindIsTag(item.get(ApprovalInitiatorNodeConstants.NODE_KEY_INITIATOR_KIND))
                    && rewriteValues(item, ApprovalInitiatorNodeConstants.NODE_KEY_VALUES,
                            oldId, newId);
        }
        return rewriteNodePayload(item, oldId, newId);
    }

    private static boolean rewriteBranches(Object raw, long oldId, long newId) {
        boolean changed = false;
        for (Map<String, Object> branch : mapsOf(raw)) {
            changed |= rewriteConditions(branch.get(ApprovalConstants.BRANCH_KEY_CONDITIONS),
                    oldId, newId);
            changed |= rewriteItems(mapsOf(branch.get(ApprovalConstants.BRANCH_KEY_NODES)),
                    oldId, newId);
        }
        return changed;
    }

    /** 条件行: empTag 维恒吃 values; initiator 维仅 kind=标签 的 values 是标签 id */
    private static boolean rewriteConditions(Object raw, long oldId, long newId) {
        boolean changed = false;
        for (Map<String, Object> cond : mapsOf(raw)) {
            String dim = OaTexts.text(cond.get(ApprovalConstants.COND_KEY_DIM));
            if (ApprovalConditionDimEnum.EMP_TAG.key().equals(dim)) {
                changed |= rewriteValues(cond, ApprovalConstants.COND_KEY_VALUES, oldId, newId);
            } else if (ApprovalConditionDimEnum.INITIATOR.key().equals(dim)
                    && initiatorKindIsTag(cond.get(ApprovalConstants.COND_KEY_INITIATOR_KIND))) {
                changed |= rewriteValues(cond, ApprovalConstants.COND_KEY_VALUES, oldId, newId);
            }
        }
        return changed;
    }

    /** 叶节点两处标签载荷: 标签/部门×标签来源的 tagIds + 自选追加范围 (kind=标签) 的 values */
    private static boolean rewriteNodePayload(Map<String, Object> node, long oldId, long newId) {
        boolean changed = false;
        ApprovalNodeSourceEnum source = ApprovalNodeSourceEnum.ofKey(
                OaTexts.text(node.get(ApprovalConstants.NODE_KEY_SOURCE)));
        if (source == ApprovalNodeSourceEnum.TAG || source == ApprovalNodeSourceEnum.DEPT_TAG) {
            changed |= rewriteValues(node, ApprovalConstants.NODE_KEY_TAG_IDS, oldId, newId);
        }
        if (Boolean.TRUE.equals(node.get(ApprovalConstants.NODE_KEY_ALLOW_APPEND))
                && initiatorKindIsTag(node.get(
                        ApprovalAppendScopeConstants.NODE_KEY_APPEND_SCOPE_KIND))) {
            changed |= rewriteValues(node, ApprovalAppendScopeConstants.NODE_KEY_APPEND_SCOPE_VALUES,
                    oldId, newId);
        }
        return changed;
    }

    /** 值集替换: 含旧 id 才改 (类型保真 + 去重), 其余原样; 返回是否改动 */
    private static boolean rewriteValues(Map<String, Object> holder, String key,
            long oldId, long newId) {
        Object raw = holder.get(key);
        if (!(raw instanceof List<?> rows)) {
            return false;
        }
        String oldText = String.valueOf(oldId);
        boolean found = rows.stream().anyMatch(row -> oldText.equals(String.valueOf(row)));
        if (!found) {
            return false;
        }
        Set<String> seen = new LinkedHashSet<>();
        List<Object> out = new ArrayList<>();
        for (Object row : rows) {
            Object value = oldText.equals(String.valueOf(row))
                    ? (row instanceof Number ? newId : String.valueOf(newId))
                    : row;
            if (seen.add(String.valueOf(value))) {
                out.add(value);
            }
        }
        holder.put(key, out);
        return true;
    }

    /** 范围类型码 = 标签 (2): Number/字符串都收, 非法折 false */
    private static boolean initiatorKindIsTag(Object raw) {
        Integer code = raw == null ? null
                : OaTexts.intOr(OaTexts.trim(String.valueOf(raw)), null);
        return Integer.valueOf(ApprovalInitiatorKindEnum.TAG.code()).equals(code);
    }

    /** 原始数组 → Map 行 (脏形状跳过, 合并不因历史坏行中断) */
    private static List<Map<String, Object>> mapsOf(Object raw) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (raw instanceof List<?> rows) {
            for (Object row : rows) {
                if (row instanceof Map<?, ?> map) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> item = (Map<String, Object>) map;
                    out.add(item);
                }
            }
        }
        return out;
    }
}