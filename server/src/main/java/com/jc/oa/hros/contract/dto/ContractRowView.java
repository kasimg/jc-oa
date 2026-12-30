package com.jc.oa.hros.contract.dto;

/**
 * 合同台账行 (已签/签订记录共用): 员工 + 合同 + 展示态。
 * status 为读时展示态 (0/1/2/3/4), statusRaw 为库内原值 (2 可能由到期日现算而来);
 * expiring = 未结束且 30 天内到期 (续签提醒位)。
 */
public record ContractRowView(
        Long id,
        Long employeeId,
        String empName,
        String empNo,
        String departmentName,
        String positionName,
        String contractNo,
        Long contractTypeId,
        Integer contractTypeNumber,
        String contractTypeTitle,
        Long contractCompanyId,
        String contractCompanyName,
        String startDate,
        String endDate,
        Integer termYear,
        Integer signNum,
        Integer status,
        Integer statusRaw,
        String statusText,
        Boolean expiring,
        String signDate,
        String finalizeDate,
        String endDateActual,
        String endReason,
        String remark) {
}
