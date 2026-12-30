package com.jc.oa.hros.payroll.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.payroll.PayrollConstants;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** GET /api/payroll/archive 响应壳 (单员工档案详情; 端点壳约定 {rows, hiddenColumns})。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {PayrollConstants.KEY_ARCHIVE})
public record PayrollArchiveReadResult(Object rows, Map<String, List<String>> hiddenColumns) {

    /** 档案详情 (员工信息列 + 版本历史倒序) */
    public record ArchiveDetailView(
            Long employeeId,
            String employeeName,
            String hireDate,
            String formalDate,
            Integer workStatus,
            List<VersionRow> versions) {
    }

    /** 版本行 (enableDate 倒序; items = 逐项目固定月额, itemName 现查拼列) */
    public record VersionRow(
            Long id,
            String enableDate,
            Integer source,
            String sourceText,
            Long templateId,
            BigDecimal total,
            String reason,
            String remark,
            List<ItemRow> items,
            String createdAt) {
    }

    /** 版本明细项 (itemName 现查; 项目已删折「已删除项目」占位) */
    public record ItemRow(Long itemId, String itemName, BigDecimal amount) {
    }
}
