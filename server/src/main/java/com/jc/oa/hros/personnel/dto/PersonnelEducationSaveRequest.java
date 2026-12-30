package com.jc.oa.hros.personnel.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 教育经历新增/编辑 (id 空 = 新增; employeeId 必传且须存在)。 */
public record PersonnelEducationSaveRequest(
        String employeeId,
        String id,
        @NotBlank(message = "院校名称为必填") @Size(max = 100, message = "院校名称过长") String school,
        Integer education,
        @Size(max = 10, message = "入学日期过长") String enrollmentDate,
        @Size(max = 10, message = "毕业日期过长") String graduationDate,
        @Size(max = 100, message = "专业过长") String major,
        Integer degree) {
}
