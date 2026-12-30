package com.jc.oa.kbfile.dto;

/**
 * POST /api/kbfile/dir-unlock 请求体 (2026-12-17 根目录密码追加)。
 * 输入目录密码解锁当前登录会话对该根目录子树的查看/下载; 校验通过写会话属性并返整树
 * (解锁视图)。supplier 拒 (AUTH-403, 防绕过读键 denyBases 拿全树)。
 *
 * @param id 目录 id (须为根目录或子目录; 定位不到拒 KBF-0009)
 * @param password 输入的目录密码 (错拒 KBF-0020; 无密码目录 no-op 成功)
 */
public record KbDirUnlockRequest(String id, String password) {
}