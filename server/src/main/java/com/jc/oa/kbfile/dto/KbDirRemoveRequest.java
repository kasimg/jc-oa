package com.jc.oa.kbfile.dto;

/**
 * POST /api/kbfile/dir-remove 请求体 (公司资料树 S1, 任务计划 2026-12-16)。
 * 删除语义 (用户拍板): 子树内有文件 → 拒删带数量 (KBF-0010, 零副作用);
 * 子树全空 → 空目录子树连带物理删 (kb_dir 无 deleted 列)。
 *
 * @param id 目录 id (必填, 定位不到拒 KBF-0009)
 */
public record KbDirRemoveRequest(String id) {
}