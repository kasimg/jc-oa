package com.jc.oa.common.web;

import java.net.URL;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.AnnotatedBeanDefinition;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AssignableTypeFilter;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 错误码唯一性守卫 (2026-12-17 生产发版实测: STL-0036 被「打款公司未登记」与「结算页签不合法」两用,
 * 另有陈旧 PRJ-0037 两用): 扫描 main 类路径下全部 implements ErrorCode 的枚举, 常量码值逐个登记,
 * 任一码值重复即红。码值 = 前端/日志/告警的唯一判别键, 一码两义只能靠文案猜。
 */
class ErrorCodeUniquenessTest {

    @Test
    void errorCodeValuesAreUniqueAcrossAllEnums() throws Exception {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false) {
            @Override
            protected boolean isCandidateComponent(AnnotatedBeanDefinition definition) {
                return definition.getMetadata().isIndependent();
            }
        };
        scanner.addIncludeFilter(new AssignableTypeFilter(ErrorCode.class));
        Map<String, List<String>> owners = new LinkedHashMap<>();
        int scanned = 0;
        for (BeanDefinition definition : scanner.findCandidateComponents("com.jc.oa")) {
            String className = definition.getBeanClassName();
            if (className == null) {
                continue;
            }
            Class<?> clazz = Class.forName(className);
            if (!clazz.isEnum() || !ErrorCode.class.isAssignableFrom(clazz) || isTestClass(clazz)) {
                continue;
            }
            scanned++;
            for (Object constant : clazz.getEnumConstants()) {
                ErrorCode code = (ErrorCode) constant;
                owners.computeIfAbsent(code.code(), key -> new ArrayList<>())
                        .add(String.format("%s.%s", clazz.getSimpleName(), ((Enum<?>) constant).name()));
            }
        }
        List<String> duplicated = owners.entrySet().stream()
                .filter(entry -> entry.getValue().size() > 1)
                .map(entry -> String.format("%s → %s", entry.getKey(), entry.getValue()))
                .toList();
        assertThat(scanned).as("扫描到的 ErrorCode 枚举数").isGreaterThan(30);
        assertThat(duplicated).as("错误码码值重复（一码两义）").isEmpty();
    }

    /** 测试自身包里的枚举 (如 ErrorCodeRequireTest 的 TestCode) 不入账 */
    private static boolean isTestClass(Class<?> clazz) {
        URL url = clazz.getResource(String.format("/%s.class", clazz.getName().replace('.', '/')));
        return url != null && url.getPath().contains("/test-classes/");
    }
}
