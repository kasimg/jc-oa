package com.jc.oa.inquiry.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.inquiry.InquiryConstants;
import java.util.List;
import java.util.Map;

/** GET /api/inquiries 响应壳: {rows, hiddenColumns}; 不可读基线整键不发 (rows=null). */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {InquiryConstants.READ_KEY})
public record InquiriesReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
