package com.jc.oa.kbfile.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.kbfile.KbFileConstants;

/**
 * POST /api/kbfile/save 响应: 写后整行回显 (照 ContractController save 直返 ContractView 先例),
 * 前端原地覆写列表行 —— 编辑态回显 files 全量新数组, 附件后补免重拉列表。
 *
 * <p>本域无敏感字段, fieldAcl[kbfiles] 零登记 —— @JsonFilter/@PolicyKey 仍双挂
 * (「@PolicyKey × dto 包必带 filter」钉 + 键归属声明, 照 KbFileRowView 同口径; filter 回调恒放行)。</p>
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {KbFileConstants.KEY_KBFILES})
public record KbFileSaveView(KbFileRowView row) {
}
