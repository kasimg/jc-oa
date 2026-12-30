package com.jc.oa.hros.contract.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;

/** 批量解除/终止请求 (逐条容错)。 */
public record ContractBatchEndRequest(
        @NotEmpty(message = "请选择至少一份合同") List<String> ids,
        @NotBlank(message = "请选择解除或终止日期") String date,
        String remark) {
}
