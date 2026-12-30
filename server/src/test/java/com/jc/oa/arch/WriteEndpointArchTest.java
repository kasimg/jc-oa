package com.jc.oa.arch;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;

import com.jc.oa.common.permission.PermissionPolicy;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;

/**
 * 写端点 ⊆ policy.writeAcl 对账 (审计覆盖刀 2026-10-31)。
 *
 * <p>生成器是源码正则, 字节码是真相: 注解值在 class 文件里已常量折叠, value=/path=/常量引用三种写法
 * 在这里同形。此前生成器只认 {@code @PostMapping("字面量")}, 14 个写端点静默漏出 policy —— 写闸 fail-open
 * 放行 + OpLogAspect 不入账, 而 ArchitectureTest ⑧ 只看方法有没有挂 @RequiresPoint, 金矩阵只钉条数,
 * 三道门都看不见。本测试与 PermissionPolicyFreshTest (生成器输出逐字节) 合成闭环:
 * 源码 → 生成器 → policy JSON → 字节码路由全集三方一致, 写闸 fail-closed 才敢翻面。</p>
 */
class WriteEndpointArchTest {

    private final JavaClasses classes = ArchFixtures.mainClasses();

    private final PermissionPolicy policy = new PermissionPolicy();

    @Test
    void every_write_mapping_resolves_to_a_write_acl_key() {
        methods().that().areAnnotatedWith(PostMapping.class)
                .or().areAnnotatedWith(PutMapping.class)
                .or().areAnnotatedWith(DeleteMapping.class)
                .or().areAnnotatedWith(PatchMapping.class)
                .should(new ArchCondition<>("resolve to a key in permission-policy.json writeAcl") {
                    @Override
                    public void check(JavaMethod method, ConditionEvents events) {
                        String full = classPrefix(method.getOwner()) + methodPath(method);
                        if (policy.writeAcl().containsKey(full)) {
                            events.add(SimpleConditionEvent.satisfied(method, full));
                        } else {
                            events.add(SimpleConditionEvent.violated(method, method.getOwner().getSimpleName()
                                    + "#" + method.getName() + " → " + full
                                    + " 不在 writeAcl: 重跑 java tools/GenPermissionPolicy.java 并提交 (写闸对未登记写映射 fail-closed)"));
                        }
                    }
                })
                .because("写闸与 OpLogAspect 只认 policy 里有格的路径; 不在 policy = 403 且不留痕")
                .check(classes);
    }

    /** 类级 @RequestMapping 前缀 (value/path 二选一, 缺 = 空) */
    private static String classPrefix(JavaClass owner) {
        return owner.tryGetAnnotationOfType(RequestMapping.class)
                .map(m -> firstOf(m.value(), m.path())).orElse("");
    }

    /** 方法级四种写映射的路径 (value/path 二选一, 缺 = 空) */
    private static String methodPath(JavaMethod method) {
        return Optional.<String>empty()
                .or(() -> method.tryGetAnnotationOfType(PostMapping.class).map(m -> firstOf(m.value(), m.path())))
                .or(() -> method.tryGetAnnotationOfType(PutMapping.class).map(m -> firstOf(m.value(), m.path())))
                .or(() -> method.tryGetAnnotationOfType(DeleteMapping.class).map(m -> firstOf(m.value(), m.path())))
                .or(() -> method.tryGetAnnotationOfType(PatchMapping.class).map(m -> firstOf(m.value(), m.path())))
                .orElse("");
    }

    private static String firstOf(String[] value, String[] path) {
        if (value.length > 0) {
            return value[0];
        }
        return path.length > 0 ? path[0] : "";
    }
}
