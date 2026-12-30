package com.jc.oa.system.auth;

import com.jc.oa.common.web.ErrorCode;

/**
 * 认证模块错误码 — 与 openspec/specs/_errors.md 同步登记 (scaffold-auth-login)。
 * 凭证类错误码统一 SYS-0001, 不区分账号不存在/密码错误 (防账号枚举)。
 */
public enum SysAuthErrorCode implements ErrorCode {

    /** SYS-0001 用户名或密码错误 */
    BAD_CREDENTIALS("SYS-0001", "用户名或密码错误"),

    /** SYS-0002 账号已停用 (BR-SYS-1 状态字段) */
    ACCOUNT_DISABLED("SYS-0002", "账号已停用, 请联系管理员"),

    /** SYS-0003 账号锁定中 (失败 5 次锁 15min, §11.5) */
    ACCOUNT_LOCKED("SYS-0003", "失败次数过多, 账号已锁定 15 分钟"),

    /** SYS-0004 原密码错误 */
    WRONG_OLD_PASSWORD("SYS-0004", "原密码错误"),

    /** SYS-0005 新密码不满足规则 (≥8 位含字母+数字, §11.5) */
    WEAK_PASSWORD("SYS-0005", "密码至少 8 位, 且须同时包含字母和数字");

    private final String code;
    private final String message;

    SysAuthErrorCode(String code, String message) {
        this.code = code;
        this.message = message;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String message() {
        return message;
    }
}
