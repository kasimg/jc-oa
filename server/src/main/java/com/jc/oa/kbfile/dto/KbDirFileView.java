package com.jc.oa.kbfile.dto;

/**
 * 目录文件行 View (kb_dir_file 行, 任务计划 2026-12-16): KbDirView.files[] 元素。
 * id/size/createdBy 直用 Long (全局 JacksonConfig 转字符串); createdAt 走 OaTime.DATE_TIME
 * 格式化字符串 (KbFileMapping.dateTime 同口径); 可空文本归一 ""。
 * path = FileStore 落盘相对路径 (biz=kbfile 通道), 前端下载直链 fileUrl(path) 消费
 * (照 kbfiles KbFileItemView.path 先例; 下载鉴权权威在 FileController, 前端禁自算)。
 * createdByName = 上传人显示名 (2026-12-17 追加: 服务端解析, 全员可读, 修非 admin 显数字 id)。
 *
 * <p>不带 @JsonFilter/@Masked: 无敏感键, fieldAcl[kbfiletree] 零登记 (照 KbFileItemView 先例);
 * 若将来文件行出现敏感键, 必须连带挂三件套, 否则 HIDE 静默失效。</p>
 */
public record KbDirFileView(
        Long id,
        String name,
        String path,
        Long size,
        String type,
        Long createdBy,
        String createdByName,
        String createdAt) {
}