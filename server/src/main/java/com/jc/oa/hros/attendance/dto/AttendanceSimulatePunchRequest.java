package com.jc.oa.hros.attendance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * POST /api/attendance/simulate/punch 请求体 (V218 打卡模拟刀, source=7 模拟)。
 * 闸链同管理端补录: 员工存在 ATT-1010 / 封账月 ATT-1082 / 同刻重复 ATT-1020 / 可打卡时段 ATT-1050;
 * punchedAt 空 = 服务端当前时刻, 传值须 yyyy-MM-dd HH:mm:ss (ATT-1022); 班段按时刻所在段窗口自动推;
 * 归属日由 punchedAt 东八区物化 (禁前端传, 红线 8b)。
 */
public record AttendanceSimulatePunchRequest(
        @NotBlank(message = "员工 id 为必填") @Size(max = 20, message = "员工 id 过长")
        String employeeId,
        @NotNull(message = "打卡类型为必填") Integer punchType,
        @Size(max = 20, message = "打卡时间格式过长") String punchedAt) {
}
