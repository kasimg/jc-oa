package com.jc.oa.hros.personnel.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * POST /api/personnel/intent/create 与 /update 请求体 (id 空 = 新建待入职)。
 * 待入职只做登记: 姓名/手机/预计入职日/用工性质/试用期/部门岗位; 状态恒 -1, 确认入职另走批量口。
 */
public record IntentSaveRequest(
        String id,
        @NotBlank(message = "姓名为必填") @Size(max = 50, message = "姓名过长") String empName,
        @NotNull(message = "性别为必填") Integer sex,
        @Size(max = 20, message = "手机号过长") String mobile,
        @NotBlank(message = "入职日期为必填") @Size(max = 10, message = "入职日期过长") String hireDate,
        @NotNull(message = "用工性质为必填") Integer workType,
        Integer probationMonths,
        String departmentId,
        String positionId,
        @Size(max = 500, message = "备注过长") String remark) {
}
