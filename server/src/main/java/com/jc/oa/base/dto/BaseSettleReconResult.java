package com.jc.oa.base.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.base.BaseConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * GET /api/base/settle-recon 响应壳 (键 baseSettleRecon): rows = 人行集;
 * 组级头 (任务行/月份/点结态/保底量) 随壳带出 —— 保底量为「点结时刻语义」的现算口径标注
 * (超量 = Σ max(0, 当日量 − 本值) 冻结)。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {BaseConstants.READ_KEY_SETTLE_RECON})
public record BaseSettleReconResult(Object rows, Map<String, List<String>> hiddenColumns,
        Object task, String ym, boolean settled, BigDecimal floorQty) {
}
