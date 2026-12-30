package com.jc.oa.kbfile.dto;

/**
 * POST /api/kbfile/dir-clear-pwd 请求体 (2026-12-17 根目录密码追加)。
 * 清除根目录密码 (创建人/管理员动态判) = 回无密码全员可见。
 *
 * @param id 根目录 id (必填, 定位不到拒 KBF-0009)
 */
public record KbDirClearPwdRequest(String id) {
}