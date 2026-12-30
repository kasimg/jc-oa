package com.jc.oa.hros.checkin.dto;

/**
 * 班段窗口视图 (GET /api/checkin/self 的 shift.stages 元素; 时刻 HH:mm 词面)。
 * App 大圆钮状态机数据源: 当前时刻落哪段窗口 = 推荐打第几段上下班卡。
 */
public record CheckinStageView(
        Integer no,
        String start,
        String end) {
}
