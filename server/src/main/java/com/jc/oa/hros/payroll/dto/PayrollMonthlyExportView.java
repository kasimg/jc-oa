package com.jc.oa.hros.payroll.dto;

/** 月度计薪单 xlsx 导出出参 (POST 受控导出; xlsxBase64 = xlsx 文件字节 Base64, 前端解码落盘)。 */
public record PayrollMonthlyExportView(String xlsxBase64, int rowCount) {
}
