package com.jc.oa.fin.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * POST /api/bank/batch-add 请求体 —— 前端「导入对账单」选完文件即生成待确认批次 (V19 BR-FLOW-2)。
 *
 * <p>本仓前端从不解析文件内容 (行数按文件大小估算), 故请求体只有账户/文件名/行数三键:
 * 文件字节不落盘 (bank_pull_batch 只有 file_name 列、无文件主键; 附件落盘属 E5),
 * rule_id/rule_name/payer 由服务端按 account 反解并快照, 前端一律不传。</p>
 *
 * @param account 对公账户简称 (bank_account.short_name)
 * @param file 来源文件名 → V19 file_name
 * @param rows 行数 (展示值, 无 schema 列 → sys_field_data 载体)
 */
public record BatchAddRequest(
        @NotBlank(message = "对公账户为必填") String account,
        @NotBlank(message = "来源文件名为必填") String file,
        Integer rows) {
}
