package com.jc.oa.fin.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.fin.FinConstants;

/**
 * bankFlows 行出参 (契约 §1 逐键; 写端点回读与 bootstrap 行同形, 前端拿它原地覆盖)。
 * corrected 仅 true 出键 ({@code @JsonInclude(NON_NULL)} 保老 LinkedHashMap 条件 put 平价);
 * state 由 excluded + live 核销关系现算, proj/writeOffTo/matchNote 随 live 关系出。
 *
 * <p>脱敏三件套 (4.2 设施, 判定源恒 permission-policy.json 的 fieldAcl.hide=["amount"]):
 * 老链写端点 {@code echo.of("bankFlows", row)} 对脱敏角色删 amount, record 化后由
 * {@code @JsonFilter} + {@code @Masked(HIDE)} 同链平价 —— 语义同老链删键, 不写 null。
 * projName 为 Q-C 项目显示格 (B7a 新挂 VISIBLE identity, 悬空 proj id 回空串), 前端禁拉项目主档拼显示。</p>
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = FinConstants.KEY_BANK_FLOWS)
public record FinFlowRowView(String id, String date, String dir, String summary,
        @JsonInclude(JsonInclude.Include.NON_NULL) Boolean corrected,
        String detailNode, String source, String state,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) Object amount,
        String payer, String account, String proj,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.IDENTITY) String projName,
        String writeOffTo, String matchNote) {
}
