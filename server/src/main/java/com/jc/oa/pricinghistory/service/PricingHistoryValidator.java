package com.jc.oa.pricinghistory.service;

import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.web.CommonErrorCode;
import org.springframework.stereotype.Component;

/** 历史计价台账读/导出角色闸 (导出与列表同范围同脱敏, 受限身份 fail-closed). */
@Component
public class PricingHistoryValidator {

    public RoleView exportRole(RoleView role) {
        if (role == null || role.supplierSession()) {
            throw CommonErrorCode.FORBIDDEN.of();
        }
        return role;
    }

    public <T> T requireReadable(T narrowed) {
        if (narrowed == null) {
            throw CommonErrorCode.FORBIDDEN.of();
        }
        return narrowed;
    }
}
