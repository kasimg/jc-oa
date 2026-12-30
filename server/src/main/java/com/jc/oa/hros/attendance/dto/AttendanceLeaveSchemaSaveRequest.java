package com.jc.oa.hros.attendance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * POST /api/attendance/leave-schema/save 请求体 (假期方案 upsert, V146)。
 * 年假: 每假种一版 (重复 ATT-1067), seniorityTiers JSON [{minYears, days}], 有效期 1/2,
 * 随同一请求保存适用范围三维 (deptIds/userIds/roleIds; 全未传时编辑保留原值);
 * 非年假: 有效期 3=起止日期 + startDate/endDate + yearDays JSON [{year, days}] + employeeIds 多选,
 * 同假种允许多条; 保存同步写入员工假期余额流水 (闸在 AttendanceLeaveSchemaValidator)。
 */
public record AttendanceLeaveSchemaSaveRequest(
        String id,
        @NotNull(message = "假期类型为必填") Integer leaveType,
        @NotBlank(message = "方案名为必填") @Size(max = 100, message = "方案名过长")
        String name,
        @NotNull(message = "有效期为必填") Integer expiryMode,
        Boolean autoGrant,
        @Size(max = 2000, message = "年资档配置过长") String seniorityTiers,
        @Size(max = 500, message = "员工最多 500 人") List<String> employeeIds,
        @Size(max = 10, message = "开始日期格式过长") String startDate,
        @Size(max = 10, message = "结束日期格式过长") String endDate,
        @Size(max = 2000, message = "年度天数配置过长") String yearDays,
        Integer priority,
        Boolean enabled,
        List<Long> deptIds,
        List<Long> userIds,
        List<Long> roleIds) {
}
