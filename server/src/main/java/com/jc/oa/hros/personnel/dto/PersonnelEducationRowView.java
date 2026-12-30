package com.jc.oa.hros.personnel.dto;

/** 教育经历行 (学历/学位码配文案, 空日期出空串)。 */
public record PersonnelEducationRowView(
        Long id,
        String school,
        Integer education,
        String educationText,
        String enrollmentDate,
        String graduationDate,
        String major,
        Integer degree,
        String degreeText) {
}
