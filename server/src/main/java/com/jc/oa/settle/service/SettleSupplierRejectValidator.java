package com.jc.oa.settle.service;

import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.mapping.SettleMapping;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 供应商会话驳回闸 (2026-12-23): 门户供应商只可驳回本家 + 待供应商确认 (status=2)。
 * 会话判据 {@link RoleView#supplierSession()} 与写侧单源; 跨家或无本档按 NOT_FOUND 不揭示
 * 存在性; 本家其它链上态 BAD_STATE; 内部角色 (含 admin) 不设此闸, 既有驳回面不变。
 */
@Component
@RequiredArgsConstructor
public class SettleSupplierRejectValidator {

    private final RoleViewSource roleViews;

    /** 供应商会话: 本家 + status=2 才放行; 内部角色不设闸 */
    public void check(SettleApplyEntity current) {
        RoleView role = roleViews.current();
        if (!role.supplierSession()) {
            return;
        }
        Long self = SettleMapping.supIdValue(role.sid());
        if (self == null || !self.equals(current.getSupplierId())) {
            throw SettleErrorCode.NOT_FOUND.of();
        }
        if (!Integer.valueOf(SettleConstants.APPLY_STATUS_SUP).equals(current.getStatus())) {
            throw SettleErrorCode.BAD_STATE.of();
        }
    }
}
