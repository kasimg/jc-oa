package com.jc.oa.fin.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.fin.FinConstants;

/**
 * bankAccounts 行出参 (契约 §1 逐键; FA2 面 3 起 bootstrap 直出)。rule/monthIn/monthOut 由
 * sys_field_data 载体并装, 缺载体归 ''/0/0 (A10 读侧归一)。
 *
 * <p>脱敏三件套 (4.2 设施, 判定源恒 permission-policy.json 的 fieldAcl.hide=["balance"]):
 * 老链 ⑤ maskMoney 对脱敏角色删 balance, 注解化后由 {@code @JsonFilter} + {@code @Masked(HIDE)}
 * 同链平价 —— 语义同老链删键, 不写 null。</p>
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = FinConstants.KEY_BANK_ACCOUNTS)
public record FinAccountRowView(String id, String name, String entity, String bank,
        String rule, Object monthIn, Object monthOut,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) Object balance) {
}
