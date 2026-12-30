package com.jc.oa.hros.payroll.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.payroll.PayrollConstants;
import java.util.List;
import java.util.Map;

/** GET /api/payroll/group 响应壳 (薪资配置详情 + 绑定考勤组成员; 端点壳约定 {rows, hiddenColumns})。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {PayrollConstants.KEY_GROUP})
public record PayrollGroupReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
