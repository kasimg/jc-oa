package com.jc.oa.kbfile.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.kbfile.KbFileConstants;
import java.util.List;
import java.util.Map;

/**
 * GET /api/kbfiletree 响应壳 (B1a 端点壳约定: {rows, hiddenColumns}; 照 KbfilesReadResult 形)。
 * 挂 @PolicyKey 声明键归属 —— ArchUnit 钉 B 的判定面; hiddenColumns 与聚合 envelope
 * columnAcl 同语义 (无隐藏列 = 空 Map)。
 *
 * <p>@JsonFilter 是「@PolicyKey × dto 包必带 filter」钉的登记要求 —— 壳本身无被裁字段,
 * rows/hiddenColumns 两键不在 fieldAcl 登记内, filter 回调恒放行。</p>
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {KbFileConstants.KEY_KBFILETREE})
public record KbfiletreeReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}