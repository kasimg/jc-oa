package com.jc.oa.ai.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;

/** AI 项目检索结果条目 (受 projects 读键收窄与字段脱敏)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = BootstrapKeys.PROJECTS)
public record AiProjectResolveItemView(String projectCode, String name,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.IDENTITY) String customerName,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.IDENTITY) String customerShort,
        List<String> bizOwners, String state) {
}
