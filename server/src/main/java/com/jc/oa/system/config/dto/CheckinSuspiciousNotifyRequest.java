package com.jc.oa.system.config.dto;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * 可疑打卡通知接收人保存入参 (考勤设置「打卡方式」签打卡参数卡, 2026-12-07 可疑卡通知刀):
 * 空表 = 清空 (发送时回落人事 hr 基线角色启用账号); ≤20 且逐个须为启用内部账号, 服务端二次校验。
 */
public record CheckinSuspiciousNotifyRequest(
        @NotNull(message = "接收人列表不能为空") List<String> userIds) {
}