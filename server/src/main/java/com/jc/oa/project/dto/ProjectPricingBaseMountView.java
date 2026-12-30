package com.jc.oa.project.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;

/**
 * 执行计价明细挂载基地行出参 (ticket 03): 基地标识/名称 + 独立执行参考价 ap (遵循 money 字段脱敏).
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {BootstrapKeys.PROJECTS})
public record ProjectPricingBaseMountView(
        String id,
        String baseId,
        String baseCode,
        String baseName,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) Object ap) {
}
