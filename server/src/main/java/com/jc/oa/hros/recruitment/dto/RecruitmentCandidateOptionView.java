package com.jc.oa.hros.recruitment.dto;

/**
 * 候选人候选行 (2026-11-07 数据源单源刀): 面试/录用/人才库三弹窗选人唯一数据源
 * GET /api/recruitment/candidates/options 的窄投影 —— id/姓名/手机/所在阶段
 * (词面由前端 stageLabel 拼, 渠道/职位等列不带; 数据域岗位可见性闸同分页口径)。
 */
public record RecruitmentCandidateOptionView(
        Long id,
        String name,
        String mobile,
        Integer status) {
}
