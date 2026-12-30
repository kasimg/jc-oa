package com.jc.oa.hros.contract.dto;

/** 合同签约主体行。 */
public record ContractCompanyView(
        Long id,
        String name,
        String shortName,
        String legalPerson,
        String provinceName,
        String cityName,
        String townName,
        String address,
        String contactName,
        Boolean isManage) {
}
