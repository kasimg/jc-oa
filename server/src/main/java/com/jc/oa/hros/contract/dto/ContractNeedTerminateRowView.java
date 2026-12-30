package com.jc.oa.hros.contract.dto;

/** 待解除合同员工行 (离职流程联动: 待离职员工 + 名下有效合同汇总)。 */
public record ContractNeedTerminateRowView(
        Long employeeId,
        String empName,
        String empNo,
        String leaveDate,
        Long contractCount,
        String minContractEndDate,
        String maxContractEndDate) {
}
