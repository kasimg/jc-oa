package com.jc.oa.hros.contract.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;

/**
 * 批量续签请求: keepContinue=true 新合同起期接旧合同结束日次日, false 从签署日起;
 * 结束日必填, 续签后签订次数 +1, 旧合同保留原状态。
 */
public record ContractRenewRequest(
        @NotEmpty(message = "请选择至少一份合同") List<String> contractIds,
        @NotBlank(message = "请选择续签结束日期") String endDate,
        String signDate,
        Boolean keepContinue) {
}
