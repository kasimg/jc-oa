package com.jc.oa.common.permission.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/**
 * 钉在动作端点 (POST/PUT/DELETE/PATCH) 上: 写这张表所需的功能点 (任一命中即可写)。
 *
 * <p>与 {@link PolicyKey} 同为 policy 生成器输入 (设计稿 §3.2 输入 B)。未挂本注解、
 * 也没有既有 {@code @PreAuthorize("@perm.has('…')")} 闸的写端点, 生成器把它记进
 * {@code warnings} 清单 (不静默), 该端点在 policy 里判为「仅 admin」。</p>
 *
 * <p>批 1 只提供注解定义与生成器识别; 端点挂点与运行时拦截在批 3 落地。</p>
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface RequiresPoint {

    /** 功能点 k, 可多个 (命中任一即可写, 同 SRC writePoints 语义) */
    String[] value();
}
