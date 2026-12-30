package com.jc.oa.asset.dto;

/**
 * POST /api/asset/import 请求体 —— 前端批量导入弹窗的落库动作。
 *
 * <p>收 CSV 全文 (「用导出台账得到的表格就是模板」), 解析在服务端
 * ({@code AssetImportParser} 与前端 parseImportCsv 同源移植): 编号是标识符 /
 * 空单元格不改 / 坏行整行不导 / 新建一律重新发号 / 持有人与状态两列被忽略。</p>
 *
 * @param csv 台账 CSV 文本 (带表头; BOM/引号内逗号换行都认)
 */
public record AssetImportRequest(String csv) {
}
