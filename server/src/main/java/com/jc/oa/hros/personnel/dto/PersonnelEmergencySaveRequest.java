package com.jc.oa.hros.personnel.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 紧急联系人新增/编辑 (id 空 = 新增)。 */
public record PersonnelEmergencySaveRequest(
        String employeeId,
        String id,
        @NotBlank(message = "联系人姓名为必填") @Size(max = 50, message = "联系人姓名过长") String contactName,
        Integer relationship,
        @Size(max = 30, message = "联系电话过长") String mobile,
        @Size(max = 255, message = "地址过长") String address,
        Boolean isPrimary) {
}
