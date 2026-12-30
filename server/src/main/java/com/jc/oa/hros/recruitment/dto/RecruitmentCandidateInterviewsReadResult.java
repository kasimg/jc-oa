package com.jc.oa.hros.recruitment.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.recruitment.RecruitmentConstants;
import java.util.List;
import java.util.Map;

/**
 * GET /api/recruitment/candidate-interviews 响应壳 (端点壳约定 {rows, hiddenColumns};
 * rows = List&lt;RecruitmentInterviewView&gt;, 单候选人全部面试按时刻升序 = 轮次序)。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {RecruitmentConstants.KEY_CANDIDATE_INTERVIEWS})
public record RecruitmentCandidateInterviewsReadResult(
        Object rows, Map<String, List<String>> hiddenColumns) {
}
