package com.jc.oa.hros.payroll.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.payroll.PayrollConstants;
import java.util.List;
import java.util.Map;

/** GET /api/payroll/members 响应壳 (绑定考勤组成员列表; 端点壳约定 {rows, hiddenColumns})。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {PayrollConstants.KEY_MEMBERS})
public record PayrollMembersReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
