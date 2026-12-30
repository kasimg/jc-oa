package com.jc.oa.fin.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * POST /api/bank/rule-save 请求体 (新增/编辑合一, id 空 = 新增) —— 本仓自定义, 抓包零写样本。
 *
 * <p>键名与本仓前端 {@code src/data/banks.ts} 的 ParseRule 逐键对齐 (六键表单, 无 id 即建)。
 * 规则只管「文件怎么读」, 挂账户靠 account 与 bank_account.short_name 一字不差 (V19 BR-FLOW-1)。</p>
 *
 * @param id 前端行编号 PR-01 形态 (尾段数字即 bank_parse_rule.id); 空 = 新增
 * @param format 对账单格式, 值域照前端下拉三选 (V19 fmt NOT NULL)
 * @param headerRows 表头行数 → V19 skip_rows
 */
public record RuleSaveRequest(
        String id,
        @NotBlank(message = "规则名称为必填") String name,
        @NotBlank(message = "格式须为 csv / xls / xlsx") @Pattern(regexp = "csv|xls|xlsx",
                message = "格式须为 csv / xls / xlsx") String format,
        @NotBlank(message = "适用账户为必填") String account,
        Integer headerRows,
        Boolean enabled) {
}
