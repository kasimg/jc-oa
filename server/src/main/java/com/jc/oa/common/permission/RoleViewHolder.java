package com.jc.oa.common.permission;

/**
 * RoleView 请求级记忆化 — 照 {@link com.jc.oa.common.base.OperatorHolder} 模式, 由认证层
 * (AuthContextFilter) 在 finally 里 clear, 与操作人上下文同生命周期。
 *
 * <p>为什么需要: Jackson 序列化回调 (FieldAclPropertyFilter/MaskingValueSerializer) 对每个
 * @PolicyKey 字段、每个 @Masked 值都调 {@link RoleViewSource#current()}, 一次 bootstrap 数千次
 * 重放同一条解析链 = 数千条 SQL。进程级禁缓存定案 (FA4「实时合并不缓存」) 不受影响 —— 这是
 * 请求级记忆化, 角色编辑下一请求自然失效。</p>
 */
public final class RoleViewHolder {

    private static final ThreadLocal<RoleView> VIEW = new ThreadLocal<>();

    private RoleViewHolder() {
    }

    public static RoleView get() {
        return VIEW.get();
    }

    public static void set(RoleView view) {
        VIEW.set(view);
    }

    public static void clear() {
        VIEW.remove();
    }
}
