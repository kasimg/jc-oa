package com.jc.oa.asset.dto;

/**
 * 文件导入预览的行明细 (AssetImportPreviewView.rows 元素): 只解析不落库的「要建档的内容」行 ——
 * detail = 后端把人话明细拼好（「字段：值；…」字典名/项目名/布尔词已解，编号与名称除外），
 * 真轨预览单源在前端不再本地重拼（Q2 裁：xlsx 前端读不了，预览以后端为准，mock 轨仍走本地解析器）。
 */
public record AssetImportRowView(long lineNo, String code, String name, String detail) {
}
