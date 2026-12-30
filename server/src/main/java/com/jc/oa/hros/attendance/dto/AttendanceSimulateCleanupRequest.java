package com.jc.oa.hros.attendance.dto;

import jakarta.validation.constraints.Size;

/**
 * POST /api/attendance/simulate/cleanup 请求体 (V218 清模拟数据, source=7 逻辑删)。
 * employeeId + from/to 都给 = 清该员工区间; 只给 employeeId = 清该员工全部模拟卡;
 * 只给日期 = 清全库该区间; 都不给 = 全库清理, 须显式 confirmAll=true (ATT-1092)。
 * from/to 缺省互折对方 (单日语义); 范围闸: 止早于起 ATT-1031, 员工 id 解析失败 ATT-1093。
 */
public record AttendanceSimulateCleanupRequest(
        @Size(max = 20, message = "员工 id 过长") String employeeId,
        @Size(max = 10, message = "日期格式过长") String from,
        @Size(max = 10, message = "日期格式过长") String to,
        Boolean confirmAll) {
}
