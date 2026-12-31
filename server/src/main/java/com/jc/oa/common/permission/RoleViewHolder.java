package com.jc.oa.common.permission;

import java.util.List;

/**
 * RoleView 与当前请求主体有效点集的请求级记忆化 — 照 {@link com.jc.oa.common.base.OperatorHolder} 模式,
 * 由认证层 (AuthContextFilter) 在 finally 里 clear, 与操作人上下文同生命周期。
 *
 * <p>为什么需要: Jackson 序列化回调 (FieldAclPropertyFilter/MaskingValueSerializer) 对每个
 * @PolicyKey 字段、每个 @Masked 值都调 {@link RoleViewSource#current()}, 写请求里
 * WriteGateInterceptor/@PreAuthorize/PointGate 又会多次查询当前主体点集。进程级禁缓存定案
 * (FA4「实时合并不缓存」) 不受影响 —— 这是请求级记忆化, 权限编辑下一请求自然失效。</p>
 */
public final class RoleViewHolder {

    private static final ThreadLocal<RoleView> VIEW = new ThreadLocal<>();
    private static final ThreadLocal<CachedPoints> POINTS = new ThreadLocal<>();

    private record CachedPoints(Long userId, List<String> points) {
    }

    private RoleViewHolder() {
    }

    public static RoleView get() {
        return VIEW.get();
    }

    public static void set(RoleView view) {
        VIEW.set(view);
    }

    /** 读取当前请求主体的缓存有效点集; userId 不匹配或未缓存则返回 null */
    public static List<String> getPoints(Long userId) {
        CachedPoints cached = POINTS.get();
        return cached != null && userId != null && userId.equals(cached.userId()) ? cached.points() : null;
    }

    public static void setPoints(Long userId, List<String> points) {
        if (userId != null && points != null) {
            POINTS.set(new CachedPoints(userId, points));
        }
    }

    public static void clear() {
        VIEW.remove();
        POINTS.remove();
    }
}
