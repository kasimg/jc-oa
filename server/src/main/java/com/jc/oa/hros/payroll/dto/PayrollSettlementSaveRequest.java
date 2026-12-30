package com.jc.oa.hros.payroll.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 离职结算登记/编辑请求 (员工唯一; 结算日 ≥入职日闸在服务端 SAL-1065; id 空 = 新增) */
public record PayrollSettlementSaveRequest(
        String id,
        String employeeId,
        @NotBlank(message = "薪资结算日为必填") String settlementDate,
        String leaveDate,
        String totalAmount,
        @Size(max = 200, message = "备注不能超过 200 字") String remark) {
}
