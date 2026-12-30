package com.jc.oa.hros.approval.service;

import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 管理员管理视角闸 (全部审批单读面 / 历史补录共用): admin 基线独占; 拒因码由调用方给
 * (补录 APR-1144 / 全局列表 APR-1147)。补录的另两道闸 (三件套/申请人可用) 仍留
 * {@link ApprovalBackfillValidator}。
 */
@Component
@RequiredArgsConstructor
public class ApprovalAdminValidator {

    private final RoleViewSource roles;

    /** admin 基线判 (RoleView.base; 无角色视图恒非 admin), 非 admin 抛给定域码 */
    public void check(ErrorCode forbidden) {
        RoleView view = roles.current();
        if (view == null || !PermissionConstants.ADMIN.equals(view.base())) {
            throw forbidden.of();
        }
    }
}