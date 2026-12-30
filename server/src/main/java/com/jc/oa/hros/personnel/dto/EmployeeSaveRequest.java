package com.jc.oa.hros.personnel.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * POST /api/personnel/employee/save 请求体 (新增/编辑合一, id 空 = 新增)。
 * work_status 不在请求体: 状态只随「确认入职/转正/离职」单据动作流转 (探测口径);
 * 新增落 -1 未填写。sex 必传枚举码 (探测: 缺失/非法原站直接拒, 建档即闸)。
 * V142 补企微人事添加员工表单的帐号/座位号/用工性质三键 (其余全量字段仍走 PUT /update)。
 * V336 补工龄/司龄手改两键: null = 不改 (不清既有手改); 空串 = 清手改恢复自动; 非空 = 手改值。
 */
public record EmployeeSaveRequest(
        String id,
        @Size(max = 30, message = "工号过长") String empNo,
        @NotBlank(message = "姓名为必填") @Size(max = 50, message = "姓名过长") String empName,
        @NotNull(message = "性别为必填") Integer sex,
        @Size(max = 20, message = "手机号过长") String mobile,
        @Size(max = 100, message = "邮箱过长") String email,
        String departmentId,
        String positionId,
        @Size(max = 10, message = "入职日期过长") String hireDate,
        Integer probationMonths,
        @Size(max = 500, message = "备注过长") String remark,
        @Size(max = 50, message = "帐号过长") String account,
        @Size(max = 50, message = "座位号过长") String seatNo,
        Integer workType,
        @Size(max = 50, message = "司龄过长") String workAge,
        @Size(max = 50, message = "工龄过长") String serviceAge) {
}
