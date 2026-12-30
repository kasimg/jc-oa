package com.jc.oa.kbfile.dto;

/**
 * POST /api/kbfile/dir-add 请求体 (公司资料树 S1, 任务计划 2026-12-16)。
 *
 * <p>校验在 Validator 判 (DTO 不挂 Bean Validation 免 COMMON-0001 抢文案, KbFileSaveRequest 先例);
 * 操作人不在 body 内, 一律从会话取 (OaMetaObjectHandler 自动填充)。id 入参用 String
 * (照 KbFileSaveRequest, 前端 Long→字符串线上形回传)。</p>
 *
 * @param parentId 父目录 id; 空 = 根目录, 非空须存在 (KBF-0009)
 * @param name 目录名 (必填 ≤100, 与 V322 列宽同源; 同层重名拒 KBF-0008)
 */
public record KbDirAddRequest(String parentId, String name) {
}