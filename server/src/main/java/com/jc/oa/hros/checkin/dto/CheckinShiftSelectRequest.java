package com.jc.oa.hros.checkin.dto;

import jakarta.validation.constraints.Size;

/**
 * POST /api/checkin/shift/select 请求体: shiftId 空 = 清空本人自选班次;
 * 非空 = 选择当天工作班 (仅排班制组空日/本人自选格, 首次打卡前可改选)。
 */
public record CheckinShiftSelectRequest(
        @Size(max = 20, message = "班次 id 过长") String shiftId) {
}
