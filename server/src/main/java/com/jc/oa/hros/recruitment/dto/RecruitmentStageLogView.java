package com.jc.oa.hros.recruitment.dto;

/**
 * 漏斗流转留痕行视图 (详情轨迹页签; 档位文案出 RecruitmentStageEnum 词面,
 * 建档行 fromStatus = null 且 fromStatusText = 空串)。
 */
public record RecruitmentStageLogView(
        Long id,
        Integer fromStatus,
        String fromStatusText,
        Integer toStatus,
        String toStatusText,
        String remark,
        String createdAt) {
}
