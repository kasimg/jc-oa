package com.jc.oa.hros.attendance.dto;

/**
 * 打卡地点行视图 (台账列表/门户打卡选择共用, V144 刀1)。
 */
public record AttendanceCardPointView(
        Long id,
        String name,
        String addressName,
        Integer cardRangeM,
        String longitude,
        String latitude,
        Long workPlaceId,
        String createdAt) {
}
