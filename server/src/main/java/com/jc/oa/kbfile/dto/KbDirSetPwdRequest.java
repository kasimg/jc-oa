package com.jc.oa.kbfile.dto;

/**
 * POST /api/kbfile/dir-set-pwd 请求体 (2026-12-17 根目录密码追加)。
 * 设置/修改根目录密码 (创建人/管理员动态判, 无需旧密码); 仅根目录可设 (子目录拒 KBF-0017)。
 *
 * @param id 根目录 id (必填, 定位不到拒 KBF-0009)
 * @param password 新密码 (必填, 4–20 位任意字符; 空拒 KBF-0018 / 长度拒 KBF-0019)
 */
public record KbDirSetPwdRequest(String id, String password) {
}