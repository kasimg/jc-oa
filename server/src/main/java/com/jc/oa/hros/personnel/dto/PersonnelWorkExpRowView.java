package com.jc.oa.hros.personnel.dto;

/** 工作经历行。 */
public record PersonnelWorkExpRowView(
        Long id,
        String companyName,
        String departmentName,
        String positionName,
        String startDate,
        String endDate,
        String workDesc) {
}
