package com.jc.oa.hros.attendance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * POST /api/attendance/punch/record 请求体 (模拟补录打卡)。
 * 任意员工可补录 (无卡方式/距离/WiFi 校验 —— 硬件族复刻排除); employeeId 字符串全局口径
 * (同 OrgIdUtils 约定); punchedAt 空 = 服务端
 * 当前时刻 (OaTime.now 单点), 传值必须 yyyy-MM-dd HH:mm:ss 精确格式 (解析闸在 Factory,
 * ATT-1022); 同员工同刻重复卡显式拒 ATT-1020 (不做静默幂等忽略, 见 AttendanceErrorCode 差异④)。
 * V144 扩列: stageNo 班段 1~3 (空 = 1; 多段班按段落卡, 越界 ATT-1051)。
 */
public record AttendancePunchRecordRequest(
        @NotBlank(message = "员工 id 为必填") @Size(max = 20, message = "员工 id 过长")
        String employeeId,
        @NotNull(message = "打卡类型为必填") Integer punchType,
        @Size(max = 20, message = "打卡时间格式过长") String punchedAt,
        Integer stageNo) {
}
