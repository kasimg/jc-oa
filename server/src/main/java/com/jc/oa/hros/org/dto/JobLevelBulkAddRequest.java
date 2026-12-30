package com.jc.oa.hros.org.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;

/**
 * POST /api/org/job-level/bulk-add 请求体 (原站 job_level/bulk_add:
 * {job_level_channel_id, job_level_group_id?, grades:[整数]}, 按职等批量造级 §7.5)。
 */
public record JobLevelBulkAddRequest(
        @NotBlank(message = "所属通道为必填") String channelId,
        String groupId,
        @NotEmpty(message = "职等列表为必填") List<Integer> grades) {
}
