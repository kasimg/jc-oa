package com.jc.oa.fin.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.fin.FinConstants;

/**
 * costs 行出参 (契约 §1 逐键: {month, code, amount, source}; FA2 面 4 起 bootstrap 直出)。
 * 行无 proj 输出键 (CostEntity.projectId 本域快照行读侧不输出), scope=mine 裁行恒裁空,
 * 无需行谓词接驳口 (RowProjView 同判: 两不沾恒不命中)。
 *
 * <p>脱敏三件套 (4.2 设施, 判定源恒 permission-policy.json 的 fieldAcl.hide=["amount"]):
 * 老链 ⑤ maskMoney 对脱敏角色删 amount, 注解化后由 {@code @JsonFilter} + {@code @Masked(HIDE)}
 * 同链平价 —— 语义同老链删键, 不写 null。</p>
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = FinConstants.KEY_COSTS)
public record FinCostRowView(String month, String code,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) Object amount, String source) {
}
