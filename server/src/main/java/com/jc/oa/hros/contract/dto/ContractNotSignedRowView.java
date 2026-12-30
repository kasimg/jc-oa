package com.jc.oa.hros.contract.dto;

/** 未签合同员工行 (lastContractEndDate = 历史末份合同结束日, 无合同为 null)。 */
public record ContractNotSignedRowView(
        Long employeeId,
        String empName,
        String empNo,
        String departmentName,
        String positionName,
        String hireDate,
        Integer workStatus,
        String workStatusText,
        String workTypeText,
        String lastContractEndDate) {
}
