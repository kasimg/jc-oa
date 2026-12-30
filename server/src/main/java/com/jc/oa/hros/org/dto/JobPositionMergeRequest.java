package com.jc.oa.hros.org.dto;

import jakarta.validation.constraints.NotBlank;

/** POST /api/org/job-position/merge 请求体 (原站 job_position/merge; 源职务对外消失, 目标保留)。 */
public record JobPositionMergeRequest(
        @NotBlank(message = "目标职务为必填") String destId,
        @NotBlank(message = "源职务为必填") String srcId) {
}
