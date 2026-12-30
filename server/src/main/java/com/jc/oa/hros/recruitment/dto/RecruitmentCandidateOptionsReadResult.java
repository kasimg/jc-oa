package com.jc.oa.hros.recruitment.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.recruitment.RecruitmentConstants;
import java.util.List;
import java.util.Map;

/** GET /api/recruitment/candidates/options 响应壳 (数据源单源刀读键; rows = List<RecruitmentCandidateOptionView>)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {RecruitmentConstants.KEY_CANDIDATE_OPTIONS})
public record RecruitmentCandidateOptionsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
