package com.jc.oa.settle.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.settle.SettleOperatingConstants;
import java.util.List;
import java.util.Map;

/** GET /api/operatingAnalysis 响应壳 {rows, hiddenColumns} (读键 operatingAnalysis, 服务内按角色项目范围裁行) */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = SettleOperatingConstants.KEY_ANALYSIS)
public record OperatingAnalysisReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
