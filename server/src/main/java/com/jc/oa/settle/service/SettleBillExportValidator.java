package com.jc.oa.settle.service;

import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.web.CommonErrorCode;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.mapping.SettleMapping;
import org.springframework.stereotype.Component;

/** 结算单导出校验: 会话角色闸 (禁止供应商会话), 状态筛选词转码 (空=不限, 词表外 STL-0005) */
@Component
public class SettleBillExportValidator {

    public RoleView checkRole(RoleView role) {
        if (role == null || role.supplierSession()) {
            throw CommonErrorCode.FORBIDDEN.of();
        }
        return role;
    }

    public Integer stateCode(String state) {
        if (state.isEmpty()) {
            return null;
        }
        for (int i = 0; i < SettleMapping.BILL_STATE_TEXT.length; i++) {
            if (SettleMapping.BILL_STATE_TEXT[i].equals(state)) {
                return i;
            }
        }
        throw SettleErrorCode.FORM_INVALID.of();
    }
}
