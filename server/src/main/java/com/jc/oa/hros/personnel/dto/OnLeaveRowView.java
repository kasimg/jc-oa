package com.jc.oa.hros.personnel.dto;

/** 待离职行 (原站 on_leave_list 内核: 员工 + 离职单 + 司龄)。 */
public record OnLeaveRowView(
        long id,
        String empName,
        String empNo,
        Long depId,
        String depName,
        String positionName,
        String hireDate,
        String workAge,
        String leaveDate,
        String leaveApplyDate,
        Integer leaveType,
        String leaveTypeText,
        Integer leaveReason,
        String leaveReasonText,
        String leaveReasonDesc,
        Long leaveSlipId,
        String remark,
        /** 离职单关联审批单的状态码 (1审批中/2已通过/3已驳回/4已撤销; 未提交审批 = null) */
        Integer approvalStatus) {
}
