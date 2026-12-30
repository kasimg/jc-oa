package com.jc.oa.hros.contract.dto;

import jakarta.validation.constraints.NotBlank;

/** 单份合同解除/终止请求 (日期须落在合同期内; 备注落 end_reason)。 */
public record ContractEndRequest(
        @NotBlank(message = "请选择合同") String id,
        @NotBlank(message = "请选择解除或终止日期") String date,
        String remark) {
}
