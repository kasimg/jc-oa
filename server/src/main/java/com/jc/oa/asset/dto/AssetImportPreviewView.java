package com.jc.oa.asset.dto;

import java.util.List;

/**
 * 文件导入预览出参 (POST /api/asset/import/preview): 只解析不落库 ——
 * xlsx/xls/csv 前端读不了内容, 预览必须后端算 (csv JSON 轨预览仍在前端本地同源解析)。
 * 三桶与 mock 轨 parseImportCsv 的 AssetImportParsed 一一对应:
 * rows = 好行 (要建档, 计数即前端「将新建」), issues = 坏行 (格式/值域; 编号判重命中也在此 ——
 * 2026-10-22 判重编码化, dups 桶退役),
 * ignored = 表里出现的派生列 (状态, 整表只提示一次), warns = 文件自相矛盾警示行
 * (持有人非空 + 状态列「闲置」—— 行照常建, 只提示按持有人补记领用后显示在用)。
 * 前端 KPI「解析到」= 好行 + 坏行。
 */
public record AssetImportPreviewView(List<AssetImportRowView> rows, List<AssetIssueView> issues,
        List<String> ignored, List<AssetIssueView> warns) {
}
