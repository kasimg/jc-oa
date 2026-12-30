package com.jc.oa.demand.dto;

/**
 * POST /api/demand/verify 请求体: 提交人验收通过 (2→3, 终态)。
 *
 * <p>四维评分 1~5 必填 (DEMAND-1006), 验收意见可空 ≤1000; 综合分 = 四维均值 (1 位小数)。
 * 评价只能由此路径写一次, 强制完成不代填。</p>
 */
public record DemandVerifyRequest(String id, Integer ratingSpeed, Integer ratingProfessional,
        Integer ratingCommunication, Integer ratingOverall, String acceptNote) {
}