package com.jc.oa.common.base;

/**
 * 操作人上下文 — 由认证层 (P1 scaffold-auth-login) 的 filter/interceptor 写入。
 * P0 无会话: 返回 null, MetaObjectHandler 跳过操作人填充 (列留空, 迁移列可空)。
 */
public final class OperatorHolder {

    private static final ThreadLocal<Long> OPERATOR = new ThreadLocal<>();

    private OperatorHolder() {
    }

    public static void set(Long userId) {
        OPERATOR.set(userId);
    }

    public static Long get() {
        return OPERATOR.get();
    }

    public static void clear() {
        OPERATOR.remove();
    }
}
