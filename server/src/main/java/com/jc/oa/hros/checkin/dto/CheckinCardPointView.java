package com.jc.oa.hros.checkin.dto;

/**
 * 打卡点视图 (App 打卡页列表: 客户端按本机坐标就近展示, 距离以服务端判定为准)。
 * 经纬度出字符串词面 (BigDecimal 全局序列化口径, 同 AttendanceCardPointView)。
 */
public record CheckinCardPointView(
        Long id,
        String name,
        String addressName,
        Integer rangeM,
        String longitude,
        String latitude) {
}
