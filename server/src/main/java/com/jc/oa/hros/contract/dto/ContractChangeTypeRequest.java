package com.jc.oa.hros.contract.dto;

import jakarta.validation.constraints.NotBlank;

/** 调整合同类型请求 (只换类型与编号, 起止日期不动)。 */
public record ContractChangeTypeRequest(
        @NotBlank(message = "请选择合同") String id,
        @NotBlank(message = "请选择合同类型") String contractTypeId) {
}
