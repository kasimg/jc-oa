package com.jc.oa.hros.checkin.dto;

import com.jc.oa.hros.checkin.enums.CheckinReasonEnum;
import java.util.List;

/**
 * 判定引擎出参 (纯函数结果, 不落库): 结论码 + 命中原因 + 最近打卡点与距离 + 客户端时间偏差。
 * reasons 只含本次命中的原因 (不含人脸段 —— 人脸在写服务里比对后追加并重算结论)。
 */
public record CheckinJudgeResult(
        int result,
        List<CheckinReasonEnum> reasons,
        Long cardPointId,
        String pointName,
        Integer distanceM,
        Integer timeSkewSec) {
}
