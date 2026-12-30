package com.jc.oa.hros.recruitment.dto;

import java.util.List;

/**
 * 漏斗统计视图 (GET /api/recruitment/funnel)。stages = 八档计数升序;
 * 三组合计口径照原站列表 tab 分组折算〔自研定案, 见 RecruitmentStageEnum 类注释〕:
 * recruiting = 招聘中 {30,31,40,50}; employed = 已入职 {53}; eliminated = 已淘汰 {32,43,54}。
 */
public record RecruitmentFunnelView(
        List<RecruitmentStageCountView> stages,
        long recruitingTotal,
        long employedTotal,
        long eliminatedTotal,
        long candidateTotal) {
}
