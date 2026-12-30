package com.jc.oa.hros.checkin.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * 打卡判定回执 (POST /api/checkin/preview 与 /punch 共用)。
 * preview = 只判不落表 (recordId 恒 null, 人脸/活体段 null); punch = 落表后带 recordId 与比对/活检结论。
 */
public record CheckinVerdictView(
        Long recordId,
        Integer result,
        String resultText,
        Integer punchType,
        String punchTypeText,
        List<CheckinReasonView> reasons,
        Integer distanceM,
        String pointName,
        String serverTime,
        BigDecimal faceSimilarity,
        Boolean facePass,
        Boolean livenessPass) {
}
