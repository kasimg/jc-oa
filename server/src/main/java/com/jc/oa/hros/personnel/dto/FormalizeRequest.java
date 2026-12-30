package com.jc.oa.hros.personnel.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /api/personnel/employee/formalize 请求体 (转正: 1 → 2)。
 * formalDate 空 = 当天转正 (原站支持提前/延后指定, 探测 confirm_formal 不带日期亦可);
 * note = 转正备注 (P2 单据化: 落转正单 note, 台账转正记录页签回显, 可空)。
 */
public record FormalizeRequest(
        @NotBlank(message = "id 为必填") String id,
        @Size(max = 20, message = "转正日期过长") String formalDate,
        @Size(max = 500, message = "转正备注过长") String note) {
}
