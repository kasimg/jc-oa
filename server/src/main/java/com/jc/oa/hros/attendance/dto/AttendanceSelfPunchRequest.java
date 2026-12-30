package com.jc.oa.hros.attendance.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * POST /api/attendance/self/punch 请求体 (门户自助打卡)。
 * 只有卡类型一个字段 —— 员工 id 不出现在请求体, 身份由服务端从会话 sys_user_id 反查
 * (AttendanceSelfController 身份闸); 打卡时刻恒服务端时钟 OaTime.now, 自助面不开放补录历史时刻
 * (补录是管理面 attendance.punch.edit 的 HR 能力, 两点互不包含)。
 * V144 扩卡方式: cardPointId / cardWifiId 可选 (互斥, 带其一 = 地点/WiFi打卡,
 * 都不带 = 普通自助; 班段由服务端按当前时刻推导)。
 */
public record AttendanceSelfPunchRequest(
        @NotNull(message = "打卡类型为必填") Integer punchType,
        @Size(max = 20, message = "打卡地点 id 过长") String cardPointId,
        @Size(max = 20, message = "打卡 WiFi id 过长") String cardWifiId) {
}
