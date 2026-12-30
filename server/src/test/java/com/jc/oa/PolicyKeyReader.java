package com.jc.oa;

import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 读端点壳 @PolicyKey 键读取 (B9b 聚合退役换代): 原域测试钉「contributor.tables().keySet()」
 * 的读法换成「读端点响应壳的 @PolicyKey keys」—— 键集声明已随聚合退役翻到壳注解上
 * (ArchUnit ReadEndpointArchTest 钉 B 保证 GET 壳必挂)。
 */
public final class PolicyKeyReader {

    private PolicyKeyReader() {
    }

    /** 壳类 @PolicyKey 键并集 (声明序); 漏挂即断言红 (与 ArchUnit 同判) */
    public static List<String> keys(Class<?>... shells) {
        return Arrays.stream(shells)
                .map(c -> assertThat(c.getAnnotation(PolicyKey.class))
                        .as("读端点壳未挂 @PolicyKey: %s", c.getSimpleName()).isNotNull().actual())
                .map(PolicyKey::keys)
                .flatMap(Arrays::stream)
                .toList();
    }
}
