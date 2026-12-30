package com.jc.oa.kbfile.dto;

import java.util.List;

/**
 * POST /api/kbfile/tree-file-add 请求体 (公司资料树 S2 文件链, 任务计划 2026-12-16):
 * 选文件即传后的落盘元数据数组, 一文件一行 kb_dir_file (name = 原文件名)。
 * 校验在 Validator 判 (照 KbDirAddRequest); 上传本体 (multipart 落盘) 归 FileController 既有通道。
 *
 * @param dirId 目标目录 id (必填, 定位不到拒 KBF-0009)
 * @param files 附件元数据数组 [{path,name,size,type}] (复用 KbFileItemView, biz=kbfile 通道同形)
 */
public record KbDirFileAddRequest(String dirId, List<KbFileItemView> files) {
}