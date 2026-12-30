package com.jc.oa.project.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;

/** 区间行出参 ({ap,ar,from,to,note}, 数值出 JSON number; 空数组 = legacy 条目)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {BootstrapKeys.PROJECTS})
public record ProjectRangeView(@Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) Object ap,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) Object ar, String from, String to, String note) {
}
