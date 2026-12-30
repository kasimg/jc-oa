package com.jc.oa.hros.payroll.dto;

/** 薪酬报表 CSV 出参 (POST 受控导出; csvText 带 BOM)。 */
public record PayrollReportExportView(String csvText, int rowCount) {
}
