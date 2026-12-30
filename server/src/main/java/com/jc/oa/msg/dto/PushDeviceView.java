package com.jc.oa.msg.dto;

import java.time.LocalDateTime;

/** 当前登录人的推送绑定行 (GET /api/push/status); boundAt = 首绑时间 (created_at)。 */
public record PushDeviceView(String cid, String platform, LocalDateTime boundAt) {
}
