package com.jc.oa.hros.personnel.dto;

/**
 * 导入结果 (部分成功语义): 成功行数 + 失败行数; 有失败行才给错误 Excel 下载 url
 * (两列: 行号 / 错误原因), 无失败时 errorExcelUrl = null。
 */
public record PersonnelImportResultView(int success, int errorCount, String errorExcelUrl) {
}
