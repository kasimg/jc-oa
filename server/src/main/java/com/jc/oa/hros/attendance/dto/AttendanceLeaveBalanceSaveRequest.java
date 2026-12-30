package com.jc.oa.hros.attendance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * POST /api/attendance/leave-balance/save 请求体 (授予额度新增/编辑合一)。
 * id 空 = 新增 (员工×假种×年度 已有未删行拒 ATT-1042, 编辑走传 id);
 * employeeId 字符串全局口径; year 严闸 ATT-1035; leaveType 值域闸 ATT-1038;
 * grantedDays 整天闸 ATT-1039 (0~366, 半天不支持〔自研定案: 请假单无半天粒度, 见 V113])。
 */
public record AttendanceLeaveBalanceSaveRequest(
        @Size(max = 20, message = "id 过长") String id,
        @NotBlank(message = "员工 id 为必填") @Size(max = 20, message = "员工 id 过长")
        String employeeId,
        @NotNull(message = "假期类型为必填") Integer leaveType,
        @NotBlank(message = "年度为必填") @Size(max = 4, message = "年度过长") String year,
        @NotNull(message = "授予天数为必填") Integer grantedDays,
        @Size(max = 200, message = "备注最长 200 字") String remark) {
}
