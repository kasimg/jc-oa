package com.jc.oa.hros.checkin.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 判定引擎入参 (服务端上下文, 非客户端可传):
 * now = 服务端时钟, lastDeviceId = 本人上一条记录的设备指纹, recentCrowdCount = 同点窗口内已有记录数,
 * lastLat/lastLng/lastTime = 本人上一条记录的上报坐标与打卡时刻 (瞬移判定; 任一缺 = 不判)。
 */
public record CheckinJudgeInput(LocalDateTime now, String lastDeviceId, long recentCrowdCount,
        BigDecimal lastLat, BigDecimal lastLng, LocalDateTime lastTime) {
}
