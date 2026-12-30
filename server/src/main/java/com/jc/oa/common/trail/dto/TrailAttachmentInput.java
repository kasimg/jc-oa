package com.jc.oa.common.trail.dto;

/**
 * 原始凭证附件元数据 (落盘路径与展示名快照; 读侧随时间线行同权限范围下发)。
 */
public record TrailAttachmentInput(String id, String name, Long size, String type, String path) {

    public TrailAttachmentInput(String name, Long size, String type, String path) {
        this("", name, size, type, path);
    }
}
