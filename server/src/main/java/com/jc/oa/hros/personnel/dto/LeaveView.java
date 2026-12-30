package com.jc.oa.hros.personnel.dto;

/** 离职单行视图 (写端点回读与详情嵌套共用; 员工姓名由消费侧参数化传入)。 */
public record LeaveView(
        Long id,
        Long employeeId,
        String employeeName,
        Integer leaveType,
        String leaveTypeText,
        Integer leaveReason,
        String leaveReasonText,
        String leaveReasonDesc,
        String applyDate,
        String leaveDate,
        Integer confirmStatus,
        String confirmStatusText,
        String remark) {
}
