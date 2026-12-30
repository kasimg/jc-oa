package com.jc.oa.hros.checkin.dto;

import java.math.BigDecimal;

/**
 * 今日打卡行视图 (GET /api/checkin/self 的 today 段; 只出结论与证据摘要, 不出照片路径)。
 */
public record CheckinTodayView(
        Long id,
        Integer punchType,
        String punchTypeText,
        String checkinTime,
        Integer result,
        String resultText,
        Integer distanceM,
        String pointName,
        BigDecimal faceSimilarity,
        Boolean facePass,
        Boolean livenessPass) {
}
