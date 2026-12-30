package com.jc.oa.flow.dto;

/**
 * 实例附件项 ({@code _files} 元素归一形, 旧档纯文件名升格为只有元数据)。
 */
public record FlowFileView(String name, long size, String type, String path) {
}
