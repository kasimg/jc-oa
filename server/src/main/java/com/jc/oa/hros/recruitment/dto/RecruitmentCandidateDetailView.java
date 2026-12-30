package com.jc.oa.hros.recruitment.dto;

import java.util.List;

/** 候选人详情 = 候选行 + 流转轨迹 (id 升序 = 时间正序; 写端点 save/transition 回显共用)。 */
public record RecruitmentCandidateDetailView(
        RecruitmentCandidateView candidate,
        List<RecruitmentStageLogView> stageLogs) {
}
