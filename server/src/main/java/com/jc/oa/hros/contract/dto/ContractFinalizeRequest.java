package com.jc.oa.hros.contract.dto;

import jakarta.validation.constraints.NotBlank;

/** 单份合同办结请求 (办结日期必填; 仅记日期, 不改状态)。 */
public record ContractFinalizeRequest(
        @NotBlank(message = "请选择合同") String id,
        @NotBlank(message = "请选择办结日期") String finalizeDate) {
}
