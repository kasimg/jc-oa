package com.jc.oa.hros.attendance.dto;

/**
 * 日级调整留痕行 (刀 E ▲历史浮层数据源; 倒序 = 最新在前)。
 * derivedStatusText 空 = 落行时当日无日结行; 文案列服务端单点出, 前端只拼 time+text。
 */
public record AttendanceDailyAdjustLogView(Long id, Integer adjustValue, String adjustValueText,
        Integer derivedStatus, String derivedStatusText, String reason, Integer source,
        String sourceText, String createdAt) {
}
