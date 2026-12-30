package com.jc.oa.hros.contract.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;

/** 批量办结请求 (逐条容错)。 */
public record ContractBatchFinalizeRequest(
        @NotEmpty(message = "请选择至少一份合同") List<String> ids,
        @NotBlank(message = "请选择办结日期") String finalizeDate) {
}
