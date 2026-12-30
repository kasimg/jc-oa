package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.common.permission.RoleView;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.mapping.SettleMapping;

/** 结算申请状态 → 审批节点统一映射 (驳回/节点身份/待办资格共用). */
final class SettleApprovalNodeRules {

    enum Kind { BIZ, SUPPLIER, GM, FIN, FIN_REJECT, OTHER }

    private SettleApprovalNodeRules() {
    }

    static Kind kindOf(Integer status) {
        int code = status == null ? -1 : status;
        return switch (code) {
            case SettleConstants.APPLY_STATUS_BIZ -> Kind.BIZ;
            case SettleConstants.APPLY_STATUS_SUP -> Kind.SUPPLIER;
            case SettleConstants.APPLY_STATUS_GM -> Kind.GM;
            case SettleConstants.APPLY_STATUS_FIN -> Kind.FIN;
            case SettleConstants.APPLY_STATUS_SETTLED -> Kind.FIN_REJECT;
            default -> Kind.OTHER;
        };
    }

    /** 权限点型审批节点: 总经办=settle.approve; 财务/已结算后驳回=settle.finApprove. */
    static boolean holdsApprovePoint(RoleView role, Kind kind) {
        return switch (kind) {
            case GM -> role.points().contains(SettleConstants.APPROVE_POINT);
            case FIN, FIN_REJECT -> role.points().contains(SettleConstants.FIN_APPROVE_POINT);
            default -> false;
        };
    }

    /** 当前状态对应的审批节点名 (已结算后驳回固定「财务驳回」; 未知态空串). */
    static String nodeName(int status) {
        if (status == SettleConstants.APPLY_STATUS_SETTLED) {
            return SettleConstants.NODE_FIN_REJECT;
        }
        String[] nodeRole = SettleMapping.NODE_ROLE.get(status);
        return nodeRole == null ? EMPTY : nodeRole[0];
    }
}
