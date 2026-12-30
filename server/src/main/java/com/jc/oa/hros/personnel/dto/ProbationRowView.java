package com.jc.oa.hros.personnel.dto;

/** 试用到期提醒行 (入职日 + 试用月数 → 应转正日, 距今剩余天数)。 */
public record ProbationRowView(
        long employeeId,
        String empName,
        String empNo,
        String depName,
        String positionName,
        String hireDate,
        Integer probationMonths,
        String dueDate,
        long daysLeft,
        /** 待确认转正单关联审批单的状态码 (1审批中/2已通过/3已驳回/4已撤销; 无在途单 = null) */
        Integer pendingApprovalStatus) {
}
