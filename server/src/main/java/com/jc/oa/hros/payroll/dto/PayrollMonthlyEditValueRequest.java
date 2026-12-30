package com.jc.oa.hros.payroll.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * POST /api/payroll/monthly/edit-value 请求体 (固定列人工改值, 第二刀)。
 * 原站对应物 = mid_result 变动项人工调整层 (payroll.md §2.6, 仅证到族名); 本仓直改
 * 计薪单列值快照 —— 仅「待计算/已计算」态可改 (锁定拒 SAL-1043), 派生列拒 SAL-1045,
 * 列不在快照拒 SAL-1046; 改后单据回「待计算」dirty 态强制重算〔自研定案, 防旧合计被确认〕。
 */
public record PayrollMonthlyEditValueRequest(
        @NotBlank(message = "计薪单 id 为必填") @Size(max = 20, message = "计薪单 id 过长") String monthlyId,
        @NotBlank(message = "工资项目 id 为必填") @Size(max = 20, message = "工资项目 id 过长") String itemId,
        @NotNull(message = "金额为必填") BigDecimal amount) {
}
