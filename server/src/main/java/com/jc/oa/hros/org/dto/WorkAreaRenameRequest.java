package com.jc.oa.hros.org.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** POST /api/org/work-area/update 请求体 (原站 work_area/update: 改名; 挂载关系不变)。 */
public record WorkAreaRenameRequest(
        @NotBlank(message = "工作区域 id 为必填") String id,
        @NotBlank(message = "区域名称为必填") @Size(max = 50, message = "区域名称过长") String name) {
}
