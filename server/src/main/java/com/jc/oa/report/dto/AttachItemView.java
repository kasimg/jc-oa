package com.jc.oa.report.dto;

/** 附件元数据视图 (行内 JSONB 快照的具名出参形状; at/by 服务端盖章)。 */
public record AttachItemView(String name, Long size, String type, String path, String at, String by) {
}
