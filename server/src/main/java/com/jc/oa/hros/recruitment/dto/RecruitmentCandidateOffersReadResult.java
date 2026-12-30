package com.jc.oa.hros.recruitment.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.recruitment.RecruitmentConstants;
import java.util.List;
import java.util.Map;

/**
 * GET /api/recruitment/candidate-offers 响应壳 (端点壳约定 {rows, hiddenColumns};
 * rows = List&lt;RecruitmentOfferView&gt;, 候选人详情 Offer 页签, 照 candidate-interviews 口径)。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {RecruitmentConstants.KEY_CANDIDATE_OFFERS})
public record RecruitmentCandidateOffersReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
