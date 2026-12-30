package com.jc.oa.common.permission.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 钉在各域读端点响应壳与 View 类上: 本域读键全集声明 (原钉聚合 contributor 实现类,
 * B9b 聚合壳退役后挂点 = GET 端点壳, ArchUnit ReadEndpointArchTest 钉 B 必挂)。
 *
 * <p>它是 policy 生成器 (tools/GenPermissionPolicy.java) 的唯一输入源 —— 键清单与代码同源演进,
 * 生成的 permission-policy.json 里读不到的键, {@link BootstrapNarrower} 一律不发 (未知键一律拒绝)。</p>
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface PolicyKey {

    /** 本域读键全集 (壳可多键, 带 @Masked 的 View 类必须单键) */
    String[] keys();
}
