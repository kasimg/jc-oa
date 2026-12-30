package com.jc.oa.hros.attendance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * POST /api/attendance/simulate/dry-run 请求体 (V218 预演, 只读不落库)。
 * 形状与模拟真打一致 (同一张假卡两条出口): punchedAt 空 = 服务端当前时刻;
 * 班次锚 = 日结同源 workShiftFor, 判定 = AttendanceStageUtils.evaluate 同源评估。
 */
public record AttendanceSimulateDryRunRequest(
        @NotBlank(message = "员工 id 为必填") @Size(max = 20, message = "员工 id 过长")
        String employeeId,
        @NotNull(message = "打卡类型为必填") Integer punchType,
        @Size(max = 20, message = "打卡时间格式过长") String punchedAt) {
}
