package com.jc.oa.hros.payroll.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

/**
 * 薪资档案基准表格单格保存请求 (2026-11-27 基准表格刀)。
 * amount 空 = 清空该员工该项目 (明细里去掉, 回退项目统一金额); 生效日恒为 year-month 的 1 号,
 * 同人同日已有版本 = 覆盖 (旧版逻辑删、新版合并后落库)。
 */
public record PayrollArchiveCellSaveRequest(
        @NotBlank(message = "员工为必填") String employeeId,
        @NotNull(message = "生效年为必填") Integer year,
        @NotNull(message = "生效月为必填") Integer month,
        @NotBlank(message = "工资项目为必填") String itemId,
        BigDecimal amount) {
}