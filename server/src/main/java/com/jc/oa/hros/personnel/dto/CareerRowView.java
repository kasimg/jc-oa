package com.jc.oa.hros.personnel.dto;

/** 任职记录行 (record_type 1 入职段 / 2 异动段)。 */
public record CareerRowView(
        long id,
        long employeeId,
        String empName,
        String empNo,
        Integer recordType,
        String startDt,
        String endDt,
        Long depId,
        String depName,
        Long positionId,
        String jobTitleName,
        Long jobLevelId,
        String jobLevelName,
        Integer workType,
        String careerRemark,
        String careerDt) {
}
