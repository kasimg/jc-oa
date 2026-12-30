package com.jc.oa.kbfile.dto;

/**
 * POST /api/kbfile/dir-rename 请求体 (公司资料树 S1, 任务计划 2026-12-16)。
 * 校验在 Validator 判 (照 KbDirAddRequest); parentId 不可改 (无移动语义, 划界不做)。
 *
 * @param id 目录 id (必填, 定位不到拒 KBF-0009)
 * @param name 新目录名 (必填 ≤100; 同层重名拒 KBF-0008, 查重排除自身)
 */
public record KbDirRenameRequest(String id, String name) {
}