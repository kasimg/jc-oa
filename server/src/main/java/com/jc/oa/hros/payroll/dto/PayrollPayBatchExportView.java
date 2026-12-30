package com.jc.oa.hros.payroll.dto;

/** 银行代发 CSV 出参 (POST 受控导出; 列 = 员工/银行/卡号/金额/开户行, csvText 带 BOM)。 */
public record PayrollPayBatchExportView(String csvText, int rowCount, int missingCardCount) {
}
