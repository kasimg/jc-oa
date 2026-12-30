package com.jc.oa.hros.payroll.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.payroll.PayrollConstants;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** GET /api/payroll/report/dept-cost 响应壳 (部门人力成本; 端点壳约定 {rows, hiddenColumns})。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {PayrollConstants.KEY_REPORT_DEPT})
public record PayrollReportDeptReadResult(Object rows, Map<String, List<String>> hiddenColumns) {

    /** 部门成本行 (人数 + 应发合计 + 社保单位成本; V227 台账 hros_soc_record 单位部分) */
    public record CostRow(
            Long id,
            String departmentName,
            Integer headcount,
            BigDecimal grossTotal,
            BigDecimal socialCompanyTotal) {
    }
}
