package com.jc.oa.hros.recruitment.dto;

/** 漏斗单档计数行 (八档全列, 无候选人档位计数出 0 —— 数字卡不缺位)。 */
public record RecruitmentStageCountView(
        int status,
        String statusText,
        long count) {
}
