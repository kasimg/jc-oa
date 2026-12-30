package com.jc.oa.hros.org.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /api/org/job-channel/save 请求体 (原站 job_level/channel/add:
 * 必填仅 name, is_group 服务端不约束, sort 缺省 99 尾置)。
 */
public record JobChannelSaveRequest(
        @NotBlank(message = "通道名称为必填") @Size(max = 50, message = "通道名称过长") String name,
        Boolean isGroup,
        Integer sort) {
}
