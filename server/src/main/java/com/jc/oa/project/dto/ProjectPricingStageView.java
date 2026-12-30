package com.jc.oa.project.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;

/**
 * 平铺计价行按执行环节拆格出参 (V306/V346): {stage, details[]};
 * 旧读方兼容字段 comboId/ap/baseDone/doneManual/done 取该环节首条执行计价明细。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {BootstrapKeys.PROJECTS})
public record ProjectPricingStageView(String stage, String comboId,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) Object ap,
        Object baseDone, Object doneManual, Object done, List<ProjectPricingDetailView> details) {
}
