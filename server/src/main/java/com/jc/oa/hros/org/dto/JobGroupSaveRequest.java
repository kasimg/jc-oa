package com.jc.oa.hros.org.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** POST /api/org/job-group/save 请求体 (原站 group/add {name, sup_channel_id})。 */
public record JobGroupSaveRequest(
        @NotBlank(message = "分组名称为必填") @Size(max = 50, message = "分组名称过长") String name,
        @NotBlank(message = "所属通道为必填") String supChannelId,
        Integer sort) {
}
