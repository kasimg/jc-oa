package com.jc.oa.hros.approval.util;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.approval.ApprovalErrorCode;
import com.jc.oa.hros.approval.ApprovalInitiatorNodeConstants;
import com.jc.oa.hros.approval.enums.ApprovalInitiatorKindEnum;
import com.jc.oa.hros.approval.util.ApprovalFlowTreeParser.FlowItem;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 发起申请节点解析与位置闸 (审批流设计器刀3): 形状 {kind:"initiator", initiatorKind:1|2|3,
 * values:[id...]} —— 固定树首、至多一个、不可物化。位置闸在本类单点做
 * (ApprovalFlowDefValidator 不重复)。存量树无该节点 = 合法, 零迁移。
 */
public final class ApprovalInitiatorNodeParser {

    private ApprovalInitiatorNodeParser() {
    }

    /** 单节点解析: 树首以外 (level > 1) 拒; 三型 kind 越界拒; values 缺键/空 = 全部 */
    public static FlowItem parse(Map<String, Object> item, int level) {
        if (level > 1) {
            throw ApprovalErrorCode.FLOW_DEF_INVALID.of(
                    ApprovalInitiatorNodeConstants.TEXT_INITIATOR_NOT_FIRST);
        }
        Integer initiatorKind = intOf(
                item.get(ApprovalInitiatorNodeConstants.NODE_KEY_INITIATOR_KIND));
        if (ApprovalInitiatorKindEnum.ofCode(initiatorKind) == null) {
            throw ApprovalErrorCode.FLOW_DEF_INVALID.of(
                    ApprovalInitiatorNodeConstants.TEXT_INITIATOR_KIND_INVALID);
        }
        return FlowItem.initiator(initiatorKind,
                valuesOf(item.get(ApprovalInitiatorNodeConstants.NODE_KEY_VALUES)));
    }

    /** 树级位置闸: 至多一个, 且须在根数组首位 (无该节点 = 存量树, 合法) */
    public static void checkPosition(List<FlowItem> items) {
        long count = items.stream().filter(FlowItem::isInitiator).count();
        if (count > 1) {
            throw ApprovalErrorCode.FLOW_DEF_INVALID.of(
                    ApprovalInitiatorNodeConstants.TEXT_INITIATOR_DUPLICATED);
        }
        if (count == 1 && !items.get(0).isInitiator()) {
            throw ApprovalErrorCode.FLOW_DEF_INVALID.of(
                    ApprovalInitiatorNodeConstants.TEXT_INITIATOR_NOT_FIRST);
        }
    }

    /** 值集闸: 缺键/null 折空 (全部); 非数组或含非字符串显式拒 */
    private static List<String> valuesOf(Object raw) {
        if (raw == null) {
            return List.of();
        }
        if (!(raw instanceof List<?> rows)) {
            throw ApprovalErrorCode.FLOW_DEF_INVALID.of(
                    ApprovalInitiatorNodeConstants.TEXT_INITIATOR_VALUES_INVALID);
        }
        List<String> out = new ArrayList<>();
        for (Object row : rows) {
            if (!(row instanceof String text)) {
                throw ApprovalErrorCode.FLOW_DEF_INVALID.of(
                        ApprovalInitiatorNodeConstants.TEXT_INITIATOR_VALUES_INVALID);
            }
            out.add(text);
        }
        return out;
    }

    private static Integer intOf(Object raw) {
        return raw == null ? null
                : OaTexts.intOr(OaTexts.text(String.valueOf(raw)), null);
    }
}
