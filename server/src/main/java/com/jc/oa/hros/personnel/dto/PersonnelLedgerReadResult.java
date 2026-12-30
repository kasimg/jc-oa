package com.jc.oa.hros.personnel.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.personnel.PersonnelConstants;
import java.util.List;
import java.util.Map;

/**
 * GET /api/personnel/transfer/ledger 响应壳 (异动台账四页签, tab 切行形状)。
 * 列口径照目标形态 p22~p24; 「直属上级」由部门 leader_emp_id 派生, 空折空串前端显「—」。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {PersonnelConstants.KEY_TRANSFER_LEDGER})
public record PersonnelLedgerReadResult(Object rows, Map<String, List<String>> hiddenColumns) {

    /** 页框 (total + rows, 页参回显; rows 形状随页签变化) */
    public record LedgerPageView(long total, long page, long size, List<?> rows) {
    }

    /** 入职记录行 (emp_career 入职段: 时点快照 + 操作者 = 单据 created_by) */
    public record LedgerEntryRow(long id, long employeeId, String employeeName, String entryDate,
            String departmentName, String positionName, String jobLevelName, String leaderName,
            String operatorName) {
    }

    /** 转正记录行 (转正单已确认: 确认时快照 + 操作者) */
    public record LedgerFormalRow(long id, long employeeId, String employeeName, String formalDate,
            Integer probationMonths, String departmentName, String positionName, String jobLevelName,
            String leaderName, String note, String operatorName) {
    }

    /** 调动记录行 (异动单已生效: old/new 成对快照 + 调动后上级) */
    public record LedgerChangeRow(long id, long employeeId, String employeeName, Integer taskType,
            String taskTypeText, String effectiveDate, String newDepartmentName,
            String oldDepartmentName, String newPositionName, String oldPositionName,
            String newJobLevelName, String oldJobLevelName, String newLeaderName) {
    }

    /** 离职记录行 (离职单已确认: 离职时点维名 + 数据资产计数文案) */
    public record LedgerLeaveRow(long id, long employeeId, String employeeName, String leaveDate,
            Integer leaveType, String leaveTypeText, String leaveReasonText, String remark,
            String departmentName, String positionName, String jobLevelName, String leaderName,
            String assetText) {
    }
}
