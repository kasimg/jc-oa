package com.jc.oa.hros.personnel.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 工作经历新增/编辑 (id 空 = 新增)。 */
public record PersonnelWorkExpSaveRequest(
        String employeeId,
        String id,
        @NotBlank(message = "公司名称为必填") @Size(max = 150, message = "公司名称过长") String companyName,
        @Size(max = 100, message = "部门过长") String departmentName,
        @Size(max = 100, message = "职位过长") String positionName,
        @Size(max = 10, message = "开始日期过长") String startDate,
        @Size(max = 10, message = "结束日期过长") String endDate,
        @Size(max = 500, message = "工作描述过长") String workDesc) {
}
