package com.jc.oa.hros.attendance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * POST /api/attendance/leave-balance/save-batch 请求体 (2026-12-25 多选员工批量分配额度)。
 * 同假种/年度/授予天数/备注一次分配给多名员工; 语义同单笔 save (id 恒空新增):
 * 员工×假种×年度未删行内任一已有即拒 ATT-1042 并整批回滚 (同一事务)。
 * 员工在册 ATT-1010 / 假种值域 ATT-1038 / 年度 ATT-1035 / 授予 0~366 ATT-1039 同单笔闸。
 */
public record AttendanceLeaveBalanceBatchSaveRequest(
        @NotEmpty(message = "员工列表为必填") @Size(max = 500, message = "员工列表至多 500 人")
        List<String> employeeIds,
        @NotNull(message = "假期类型为必填") Integer leaveType,
        @NotBlank(message = "年度为必填") @Size(max = 4, message = "年度过长") String year,
        @NotNull(message = "授予天数为必填") Integer grantedDays,
        @Size(max = 200, message = "备注最长 200 字") String remark) {
}