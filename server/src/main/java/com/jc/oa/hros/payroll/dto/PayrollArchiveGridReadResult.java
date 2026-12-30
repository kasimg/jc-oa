package com.jc.oa.hros.payroll.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.payroll.PayrollConstants;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * GET /api/payroll/archive-grid 响应壳 (基准表格; rows = 分页行, columns = 动态列,
 * monthLocked = 所选月本组任一单据已确认锁定, csvText = 全量导出文本不受分页影响)。
 * rows 保持域读端点 {rows, hiddenColumns} 壳口径 (ReadGate 过闸), 其余字段随壳直出。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {PayrollConstants.KEY_ARCHIVE_GRID})
public record PayrollArchiveGridReadResult(
        Object rows,
        Map<String, List<String>> hiddenColumns,
        List<GridColumn> columns,
        Boolean monthLocked,
        String csvText) {

    /** 基准值列 (组模板内固定值 + 基准值启用项目, 列序照模板) */
    public record GridColumn(Long itemId, String itemName) {
    }

    /** 一格 (amount 空 = 无个人值也无统一金额; unified = 显示的是项目统一金额) */
    public record GridCell(Long itemId, BigDecimal amount, Boolean unified) {
    }

    /** 一行 = 一名组内员工 */
    public record GridRow(Long employeeId, String employeeName, List<GridCell> cells) {
    }
}