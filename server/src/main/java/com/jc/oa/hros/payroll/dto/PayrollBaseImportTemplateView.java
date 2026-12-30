package com.jc.oa.hros.payroll.dto;

/**
 * 基地薪酬导入模板下载回包 (xlsx Base64 内联 + 文件名)。
 */
public record PayrollBaseImportTemplateView(String fileName, String xlsxBase64) {
}
