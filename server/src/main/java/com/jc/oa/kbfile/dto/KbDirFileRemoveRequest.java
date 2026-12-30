package com.jc.oa.kbfile.dto;

/**
 * POST /api/kbfile/tree-file-remove 请求体 (公司资料树 S2 文件链, 任务计划 2026-12-16):
 * 双语义物理删 (删自己无需点 / 删他人要 kbfile.deleteAny, 照 kb_file.remove 先例),
 * 行 + 落盘文件双删。
 *
 * @param id 文件行 id (必填, 定位不到 live 行拒 KBF-0011)
 */
public record KbDirFileRemoveRequest(String id) {
}