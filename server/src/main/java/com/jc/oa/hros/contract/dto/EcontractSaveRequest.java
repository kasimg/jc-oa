package com.jc.oa.hros.contract.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /api/econtract/contract/save 请求体 (登记/编辑合一)。
 * id 空 = 登记; status 不经本口 (登记恒履行中, 解除只走 /terminate);
 * 日期字符串 yyyy-MM-dd (闸在 EcontractFactory, 非法 CON-1006~1009)。
 */
public record EcontractSaveRequest(
        String id,
        @NotBlank(message = "员工为必填") String employeeId,
        @NotBlank(message = "合同编号为必填") @Size(max = 50, message = "合同编号过长") String contractNo,
        Integer contractType,
        Integer termType,
        @NotBlank(message = "起始日为必填") String startDate,
        String endDate,
        @Size(max = 200, message = "备注过长") String remark) {
}
