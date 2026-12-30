package com.jc.oa.hros.org.dto;

/**
 * 导入结果 (原站部分成功语义): success = 成功行数, errorCount = 失败行数,
 * errorExcelUrl = 逐行报错的错误 Excel 下载地址 (无错误时 null)。
 * 失败行不产生半截数据 (单行独立事务), 成功行不回滚。
 */
public record OrgImportResultView(int success, int errorCount, String errorExcelUrl) {
}
