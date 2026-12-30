package com.jc.oa.asset.dto;

/** CSV 导入坏行提示 ({lineNo,name,why})。 */
public record AssetIssueView(long lineNo, String name, String why) {
}
