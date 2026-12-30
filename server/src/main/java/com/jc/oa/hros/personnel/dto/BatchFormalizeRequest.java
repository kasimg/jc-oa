package com.jc.oa.hros.personnel.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

/** POST /api/personnel/employee/batch-formalize 请求体 (原站批量转正口不可用, 沙箱自拟)。 */
public record BatchFormalizeRequest(
        @NotEmpty(message = "请选择至少一名员工") List<String> ids,
        @Size(max = 20, message = "转正日期过长") String formalDate,
        @Size(max = 500, message = "备注过长") String remark) {
}
