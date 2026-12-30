package com.jc.oa.kbfile.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.kbfile.KbFileConstants;
import java.util.List;

/**
 * POST /api/kbfile/assign/batch 响应: 写后整批行回显 (照 KbFileSaveView 同口径;
 * 本域无敏感字段, @JsonFilter/@PolicyKey 双挂登记)。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {KbFileConstants.KEY_KBFILES})
public record KbFileAssignBatchView(List<KbFileRowView> rows) {
}