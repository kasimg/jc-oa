package com.jc.oa.ai.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;

/**
 * 客户解析候选行 (三件套照 CustomerRowView): 字段级 hide/mask 走 customers 读键的 fieldAcl,
 * 不造第二套脱敏。@Masked 字段名经 @JsonProperty("short") 落 wire 名 short, category = IDENTITY
 * (与既有 customers.name/short 登记同格同分类)。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {BootstrapKeys.CUSTOMERS})
public record AiCustomerCandidateView(
        String id,
        String code,
        @Masked(value = Masked.Mode.MASK, category = FieldAclCategoryConstants.IDENTITY) String name,
        @Masked(value = Masked.Mode.MASK, category = FieldAclCategoryConstants.IDENTITY)
        @JsonProperty("short") String shortName) {
}
