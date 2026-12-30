package com.jc.oa.hros.payroll.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import jakarta.validation.constraints.Size;

/** 发放批创建请求 (选月必填; employeeIds 空 = 该月全部已确认单; 批名服务端按月自动拟) */
public record PayrollPayBatchCreateRequest(
        @NotNull(message = "发放年为必填") @Min(1970) @Max(2100) Integer statYear,
        @NotNull(message = "发放月为必填") @Min(1) @Max(12) Integer statMonth,
        List<String> employeeIds,
        @Size(max = 200, message = "备注不能超过 200 字") String remark) {
}
