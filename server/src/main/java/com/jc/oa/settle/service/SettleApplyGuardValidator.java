package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaTexts.trim;

import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.mapper.SettleBillApplyMapper;
import com.jc.oa.settle.mapper.SettleBillMapper;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 结算申请删除边界与驳回权限闸: 非草稿删除仅审批中/已回退可删, 已结算/挂在用结算单硬禁;
 * 内部账号驳回校验项目可触达范围与当前节点角色 (供应商会话另由供应商驳回闸管, admin 豁免)。
 */
@Component
@RequiredArgsConstructor
public class SettleApplyGuardValidator {

    private final RoleViewSource roleViews;
    private final SettleApplyValidator applyValidator;
    private final SettleBillApplyMapper billApplyMapper;
    private final SettleBillMapper billMapper;
    private final SettleBizApproveGate bizGate;

    /** 非草稿删除入口态闸: 草稿走专用接口, 已结算/挂在用结算单硬禁删, 仅审批中与已回退可删 */
    public void checkSubmittedState(SettleApplyEntity current) {
        int status = current.getStatus() == null ? -1 : current.getStatus();
        if (status == SettleConstants.APPLY_STATUS_DRAFT) {
            throw SettleErrorCode.BAD_STATE.of();
        }
        if (isBoundToActiveBill(current.getId())) {
            throw SettleErrorCode.DELETE_APPLY_BOUND.of();
        }
        if (status == SettleConstants.APPLY_STATUS_SETTLED) {
            throw SettleErrorCode.DELETE_SETTLED.of();
        }
        requireDeletableStatus(status);
    }

    private static void requireDeletableStatus(int status) {
        boolean inFlight = status >= SettleConstants.APPLY_STATUS_BIZ
                && status <= SettleConstants.APPLY_STATUS_FIN;
        if (!inFlight && status != SettleConstants.APPLY_STATUS_RETURNED) {
            throw SettleErrorCode.BAD_STATE.of();
        }
    }

    /** 申请是否挂在用结算单上 (状态不是已退回) */
    private boolean isBoundToActiveBill(Long applyId) {
        return applyId != null
                && SettleBillBindingSupport.anyActiveBill(List.of(applyId), billApplyMapper, billMapper);
    }

    /** 驳回权限闸: 内部账号校验项目可触达范围与当前节点角色 (供应商会话由供应商驳回闸管; admin 豁免) */
    public void checkRejectable(SettleApplyEntity current) {
        RoleView role = roleViews.current();
        if (role.supplierSession()) {
            return;
        }
        if (PermissionConstants.ADMIN.equals(role.base())) {
            return;
        }
        // 待商务审批节点: 仅本人范围的商务负责人按待办同源资格直接放通, 不走通用项目可触达集
        if (SettleApprovalNodeRules.kindOf(current.getStatus()) == SettleApprovalNodeRules.Kind.BIZ
                && bizGate.bizOwners(current.getProjectId()).contains(trim(role.nickname()))) {
            return;
        }
        applyValidator.checkTouchableProject(current.getProjectId());
        if (!holdsRejectNode(role, current)) {
            throw SettleErrorCode.NODE_IDENTITY.of(
                    SettleApprovalNodeRules.nodeName(statusOf(current)));
        }
    }

    private boolean holdsRejectNode(RoleView role, SettleApplyEntity current) {
        SettleApprovalNodeRules.Kind kind = SettleApprovalNodeRules.kindOf(current.getStatus());
        return switch (kind) {
            case BIZ -> role.points().contains(SettleConstants.BIZ_APPROVE_POINT)
                    || bizGate.bizOwners(current.getProjectId()).contains(trim(role.nickname()));
            case SUPPLIER -> false;
            case GM, FIN, FIN_REJECT -> SettleApprovalNodeRules.holdsApprovePoint(role, kind);
            default -> true;
        };
    }

    private static int statusOf(SettleApplyEntity current) {
        return current.getStatus() == null ? -1 : current.getStatus();
    }
}
