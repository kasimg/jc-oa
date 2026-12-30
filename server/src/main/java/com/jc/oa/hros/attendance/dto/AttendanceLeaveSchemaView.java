package com.jc.oa.hros.attendance.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * 假期方案行视图 (V146; 年资档/非年假员工分配字段/年假适用范围三维; JSONB 在 Mapping 单点展开)。
 */
public record AttendanceLeaveSchemaView(
        Long id,
        Integer leaveType,
        String leaveTypeText,
        String name,
        Integer expiryMode,
        String expiryModeText,
        Boolean autoGrant,
        List<SeniorityTier> seniorityTiers,
        List<Long> employeeIds,
        List<String> employeeNames,
        String startDate,
        String endDate,
        List<YearDays> yearDays,
        BigDecimal daysTotal,
        Integer priority,
        Boolean enabled,
        AttendanceLeaveAssignView assign) {

    /** 年资档 (minYears 升序; days 授予天数) */
    public record SeniorityTier(Integer minYears, BigDecimal days) {
    }

    /** 年度天数 (year 自然年; days 该年度分配天数) */
    public record YearDays(Integer year, BigDecimal days) {
    }
}
