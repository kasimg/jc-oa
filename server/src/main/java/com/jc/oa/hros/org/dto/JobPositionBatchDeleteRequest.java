package com.jc.oa.hros.org.dto;

import jakarta.validation.constraints.NotEmpty;
import java.util.List;

/** POST /api/org/job-position/delete 请求体 (原站 job_position/delete 批量制 {ids:[]})。 */
public record JobPositionBatchDeleteRequest(
        @NotEmpty(message = "待删除职务为必填") List<String> ids) {
}
