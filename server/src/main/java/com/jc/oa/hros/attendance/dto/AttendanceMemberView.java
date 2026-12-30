package com.jc.oa.hros.attendance.dto;

/** 考勤组成员行视图 (挂组顺序 id 升序; 员工被删后名字折空串不炸列表)。 */
public record AttendanceMemberView(
        Long employeeId,
        String employeeName) {
}
