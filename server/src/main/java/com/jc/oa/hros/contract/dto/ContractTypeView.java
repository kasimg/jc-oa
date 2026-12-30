package com.jc.oa.hros.contract.dto;

import java.util.List;

/** 合同类型字典行 (workTypes = 适用用工性质码列表, 空 = 不限)。 */
public record ContractTypeView(
        Long id,
        Integer typeNumber,
        String title,
        List<Integer> workTypes,
        Boolean isSystem,
        Boolean isUsed,
        Integer order,
        String remark) {
}
