package com.jc.oa.settle.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.RowProjView;
import com.jc.oa.common.permission.RowSupView;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;

/** AI 结算申请筛选查询行: 经 settleApplies 读键收窄与脱敏, 携带执行商务退回所需快照与只读提示。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = BootstrapKeys.SETTLE_APPLIES)
public record SettleAiApplyRowView(String code, String batchCode, String projectCode, String projectName,
        String supplierCode, String supplierName, String period, String payMonth,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY) String amount,
        int status, String statusText, Integer version, boolean bizReturnable,
        String bizReturnBlockCode, String bizReturnBlockMessage) implements RowProjView, RowSupView {

    @Override
    public Object rowProj() {
        return projectCode;
    }

    @Override
    public Object rowSup() {
        return supplierCode;
    }
}
