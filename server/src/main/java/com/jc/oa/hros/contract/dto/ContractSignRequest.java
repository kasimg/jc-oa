package com.jc.oa.hros.contract.dto;

import jakarta.validation.constraints.NotBlank;

/** 签订合同请求 (编号必填; 结束日按类型可选: 无固定期限禁带, 任务期限可空)。 */
public record ContractSignRequest(
        @NotBlank(message = "请选择员工") String employeeId,
        @NotBlank(message = "请选择合同类型") String contractTypeId,
        @NotBlank(message = "请选择签约主体") String contractCompanyId,
        @NotBlank(message = "请填写合同编号") String contractNo,
        @NotBlank(message = "请选择合同开始日期") String startDate,
        String endDate,
        Integer termYear,
        String signDate,
        String remark) {
}
