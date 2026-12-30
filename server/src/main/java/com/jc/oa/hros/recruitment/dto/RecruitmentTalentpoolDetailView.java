package com.jc.oa.hros.recruitment.dto;

import java.util.List;

/**
 * 人才库详情 = 池位行 + 原候选人档案 + 漏斗流转轨迹 (id 升序 = 时间正序)。
 * 〔自研定案〕「带原候选人漏斗轨迹引用」照候选人详情同构复用 (读面只引用, 不代表可再流转 ——
 * 终局档不可逆 REC-1022, 「转候选人重新跟进」不做, 登记后置 recruitment.md 回填)。
 */
public record RecruitmentTalentpoolDetailView(
        RecruitmentTalentpoolView pool,
        RecruitmentCandidateView candidate,
        List<RecruitmentStageLogView> stageLogs) {
}
