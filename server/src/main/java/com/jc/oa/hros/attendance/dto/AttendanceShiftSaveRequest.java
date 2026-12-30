package com.jc.oa.hros.attendance.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /api/attendance/shift/save 请求体 (新增/编辑班次; V220 企微式「上班区间+午休」模型)。
 * id 空 = 新增; 时刻 HH:mm 字符串 (LocalTime ISO 解析闸在 AttendanceCalendarFactory, ATT-1003);
 * 工作班上班区间必填 + 午休必配 (成对且落上班区间内, ATT-1005, DB CHECK 兜底); 休息班不传时刻;
 * 可打卡时段缺省 04:00~03:59 (card_end ≤ card_start = 次日语义); workHours 服务端按区间折算落列,
 * 不收前端值。
 */
public record AttendanceShiftSaveRequest(
        String id,
        @NotBlank(message = "班次名称为必填") @Size(max = 100, message = "班次名称过长")
        String name,
        @Min(value = 1, message = "班次类型须为 1=工作班 / 2=休息班") @Max(value = 2, message = "班次类型须为 1=工作班 / 2=休息班") Integer shiftType,
        @Size(max = 8, message = "上班时间格式过长") String workStart,
        @Size(max = 8, message = "下班时间格式过长") String workEnd,
        @Size(max = 8, message = "午休开始时间格式过长") String restStart,
        @Size(max = 8, message = "午休结束时间格式过长") String restEnd,
        @Size(max = 8, message = "可打卡开始时间格式过长") String cardStart,
        @Size(max = 8, message = "可打卡结束时间格式过长") String cardEnd,
        Integer graceMinutes,
        @Size(max = 20, message = "班次色值过长") String color,
        Boolean isDefault) {
}
