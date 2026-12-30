package com.jc.oa.hros.org.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /api/org/job-level/save 请求体 (原站 job_level/add: 必填 name+grade 1..100)。
 * channelId/groupId 为新三层挂载; 旧「序列 × 档级」调用方按 seriesName 自动落/建通道,
 * grade 缺省时按 levelNo 兼容回填 (旧前端弹窗不传 grade, 见 V127 兼容镜像注释)。
 */
public record JobLevelSaveRequest(
        String id,
        @NotBlank(message = "职级名称为必填") @Size(max = 50, message = "职级名称过长") String name,
        Integer grade,
        String channelId,
        String groupId,
        @Size(max = 30, message = "职级编码过长") String code,
        @Size(max = 10, message = "序列标识过长") String series,
        @Size(max = 50, message = "序列名称过长") String seriesName,
        Integer levelNo,
        Integer sort) {
}
