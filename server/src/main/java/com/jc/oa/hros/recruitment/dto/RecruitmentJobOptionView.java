package com.jc.oa.hros.recruitment.dto;

/**
 * 招聘职位候选行 (2026-11-07 数据源单源刀): 全站招聘职位下拉唯一数据源
 * GET /api/recruitment/jobs/options 的窄投影 —— id/挂靠岗位/对外职位名/在招开关,
 * 不带已投候选人数与渠道快照 (候选不要重查询)。
 */
public record RecruitmentJobOptionView(
        Long id,
        Long positionId,
        String positionName,
        String title,
        Boolean recruiting) {
}
