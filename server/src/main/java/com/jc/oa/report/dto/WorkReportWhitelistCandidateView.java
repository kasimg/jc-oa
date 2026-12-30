package com.jc.oa.report.dto;

/** 白名单候选员工行 (在职员工, 关键字匹配姓名/工号/手机)。 */
public record WorkReportWhitelistCandidateView(
        Long employeeId,
        String empNo,
        String empName,
        String deptName) {
}