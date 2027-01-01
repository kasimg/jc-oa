package com.jc.oa.baseoperating.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/**
 * 基地门户经营台账双线汇总与微调追溯出壳 DTO（GET /api/base-portal/operating-ledger）。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = BaseOperatingConstants.READ_KEY_PORTAL_OPERATING_LEDGER)
public record BasePortalOperatingLedgerResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
