package com.jc.oa.hros.attendance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * POST /api/attendance/card-point/save 请求体 (新增/编辑打卡地点, V144 刀1)。
 * 必填链照企微 card_point 取证: name/address_name/card_range/longitude/latitude。
 */
public record AttendanceCardPointSaveRequest(
        String id,
        @NotBlank(message = "地点名称为必填") @Size(max = 100, message = "地点名称过长")
        String name,
        @NotBlank(message = "详细地址为必填") @Size(max = 200, message = "详细地址过长")
        String addressName,
        @NotNull(message = "打卡范围为必填") Integer cardRangeM,
        @NotBlank(message = "经度为必填") @Size(max = 12, message = "经度过长")
        String longitude,
        @NotBlank(message = "纬度为必填") @Size(max = 12, message = "纬度过长")
        String latitude,
        Long workPlaceId) {
}
