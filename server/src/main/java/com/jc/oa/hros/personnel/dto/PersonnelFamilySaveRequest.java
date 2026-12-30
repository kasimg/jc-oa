package com.jc.oa.hros.personnel.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 家庭成员新增/编辑 (id 空 = 新增)。 */
public record PersonnelFamilySaveRequest(
        String employeeId,
        String id,
        @NotBlank(message = "成员姓名为必填") @Size(max = 50, message = "成员姓名过长") String memberName,
        Integer relationship,
        @Size(max = 30, message = "联系电话过长") String mobile,
        @Size(max = 255, message = "地址过长") String address,
        @Size(max = 7, message = "出生年月过长") String birthdayMonth,
        @Size(max = 100, message = "工作单位过长") String company,
        @Size(max = 100, message = "任职职位过长") String jobTitle) {
}
