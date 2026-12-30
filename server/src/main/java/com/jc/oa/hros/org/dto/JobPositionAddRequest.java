package com.jc.oa.hros.org.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /api/org/job-position/add 请求体 (原站 job_position/add: 必填仅 name, 编号/描述/能力可空)。
 * 排序可空, 缺省落 0; 重名不拦 (原站语义未观测, 且 merge 口承担去重, 见 V128 注释)。
 */
public record JobPositionAddRequest(
        @NotBlank(message = "职务名称为必填") @Size(max = 100, message = "职务名称过长") String name,
        @Size(max = 50, message = "职务编号过长") String serialNo,
        @Size(max = 500, message = "职务描述过长") String description,
        @Size(max = 500, message = "胜任能力过长") String competence,
        Integer sort) {
}
