package com.jc.oa.hros.recruitment.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.recruitment.RecruitmentConstants;
import java.util.List;
import java.util.Map;

/** GET /api/recruitment/talentpools 响应壳 (端点壳约定 {rows, hiddenColumns}; rows = PageView<RecruitmentTalentpoolView>)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {RecruitmentConstants.KEY_TALENTPOOLS})
public record RecruitmentTalentpoolsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
