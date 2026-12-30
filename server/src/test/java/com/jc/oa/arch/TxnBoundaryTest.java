package com.jc.oa.arch;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.tngtech.archunit.core.domain.JavaAnnotation;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaCodeUnit;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaMethodCall;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.domain.properties.HasAnnotations;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * 事务边界机械闸 (红线 19c, 事务边界刀 2026-11-07): 写库点必在事务注解之下。
 * 判定对象 = 字节码里对 *Mapper 接口 insert/update/delete 族方法的直调 (仓内唯一写库通道, 不用 IService;
 * lambda 内调用由 ArchUnit 归到声明方法)。两层判定: public 方法直写 → 方法自身必挂写事务 (精确);
 * private helper 写点 → 类粒度 (类级 @Transactional 的组装件 / 类内任一写事务方法的入口服务)。
 * TXN_EXEMPT 登记豁免 (陈旧即红)。*QueryService 公开方法必挂 readOnly=true (新方法忘挂即红)。
 */
class TxnBoundaryTest {

    private final JavaClasses classes = ArchFixtures.mainClasses();

    private static final String SPRING_TX = "org.springframework.transaction.annotation.Transactional";

    /** mapper 写族方法名前缀 (BaseMapper: insert/insertOrUpdate/update/updateById/delete/deleteById/deleteByIds) */
    private static final List<String> MAPPER_WRITE_PREFIXES = List.of("insert", "update", "delete");

    /**
     * 写库点豁免登记 (只减不增, 陈旧即红): 挂事务注解会罩住慢调用或改变语义的存量。
     * CheckinCaptureService —— 唯一写点 enroll 单行 insert 恒在 CheckinWriteService.punch 事务内;
     * capture 主链含文件 IO 与云端人脸比对, 不能罩进 DB 事务 (写点在 private 方法, 挂方法级无效)。
     */
    private static final Set<String> TXN_EXEMPT = Set.of("CheckinCaptureService");

    private static boolean isReadOnly(JavaAnnotation<?> tx) {
        return Boolean.TRUE.equals(tx.get("readOnly").orElse(null));
    }

    private static boolean classReadOnly(JavaClass clazz) {
        return clazz.isAnnotatedWith(SPRING_TX) && isReadOnly(clazz.getAnnotationOfType(SPRING_TX));
    }

    private static boolean isMapperWrite(JavaMethodCall call) {
        String name = call.getTarget().getName();
        return call.getTarget().getOwner().getSimpleName().endsWith("Mapper")
                && MAPPER_WRITE_PREFIXES.stream().anyMatch(name::startsWith);
    }

    /** 方法/类上的写事务注解 (非 readOnly 的 @Transactional) */
    private static boolean hasWriteTx(HasAnnotations<?> target) {
        return target.isAnnotatedWith(SPRING_TX) && !isReadOnly(target.getAnnotationOfType(SPRING_TX));
    }

    /** 类级写事务注解 (非 readOnly —— readOnly 类级不构成写点绿道, QueryService 里的写点必须现形) */
    private static boolean hasClassWriteTx(JavaClass clazz) {
        return clazz.isAnnotatedWith(SPRING_TX) && !isReadOnly(clazz.getAnnotationOfType(SPRING_TX));
    }

    /**
     * 写点类粒度绿道: 类级写事务 (组装件) / 类内任一方法挂写事务 (入口服务方法级惯例,
     * private helper 写点由同类事务方法调入) / 豁免登记。public 方法直写另有方法级精确判定。
     */
    private static boolean classCovered(JavaClass origin) {
        return hasClassWriteTx(origin)
                || origin.getMethods().stream().anyMatch(TxnBoundaryTest::hasWriteTx)
                || TXN_EXEMPT.contains(origin.getSimpleName());
    }

    /** public 方法直写: 方法自身挂写事务 / 类级写事务 / 豁免登记 (readOnly 事务里写库同红) */
    private static boolean entryCovered(JavaClass clazz, JavaCodeUnit origin) {
        return hasClassWriteTx(clazz)
                || TXN_EXEMPT.contains(clazz.getSimpleName())
                || hasWriteTx(origin);
    }

    @Test
    void query_services_run_read_only() {
        classes().that().haveSimpleNameEndingWith("QueryService")
                .should(new ArchCondition<>("类级挂 @Transactional(readOnly = true)") {
                    @Override
                    public void check(JavaClass clazz, ConditionEvents events) {
                        if (classReadOnly(clazz)) {
                            return;
                        }
                        events.add(SimpleConditionEvent.violated(clazz,
                                clazz.getName() + " *QueryService 未挂类级 @Transactional(readOnly = true) (红线 19c)"));
                    }
                })
                .because("纯读 service 类级只读事务, 新方法自动只读 (红线 19c)")
                .check(classes);
    }

    @Test
    void write_services_declare_transaction() {
        classes().that().haveSimpleNameEndingWith("WriteService")
                .should(new ArchCondition<>("类级或方法级挂 @Transactional") {
                    @Override
                    public void check(JavaClass clazz, ConditionEvents events) {
                        boolean any = clazz.isAnnotatedWith(SPRING_TX)
                                || clazz.getMethods().stream().anyMatch(m -> m.isAnnotatedWith(SPRING_TX));
                        if (!any) {
                            events.add(SimpleConditionEvent.violated(clazz,
                                    clazz.getName() + " *WriteService 无任何 @Transactional (红线 19c)"));
                        }
                    }
                })
                .because("写 service 公开方法必挂 @Transactional (红线 19c)")
                .check(classes);
    }

    @Test
    void mapper_writes_sit_under_transaction() {
        classes().should(new ArchCondition<>("mapper 写调用在事务注解之下") {
                    @Override
                    public void check(JavaClass clazz, ConditionEvents events) {
                        for (JavaMethodCall call : clazz.getMethodCallsFromSelf()) {
                            if (!isMapperWrite(call)) {
                                continue;
                            }
                            JavaCodeUnit origin = call.getOrigin();
                            boolean publicEntry = origin.getModifiers().contains(JavaModifier.PUBLIC)
                                    && origin instanceof JavaMethod;
                            if (publicEntry ? entryCovered(clazz, origin) : classCovered(clazz)) {
                                continue;
                            }
                            events.add(SimpleConditionEvent.violated(call, call.getDescription()
                                    + " —— 写库点不在事务注解之下: public 方法直写须方法级挂 @Transactional,"
                                    + " 组装件挂类级 / private 写点类内须有写事务方法 / 特殊形态登记 TXN_EXEMPT 带理由 (红线 19c)"));
                        }
                    }
                })
                .because("写库点必在事务注解之下 (红线 19c)")
                .check(classes);
    }

    /** 豁免陈旧即红: 登记类须仍存在、仍直调 mapper 写、仍无类级事务注解 —— 任一不满足 = 该行多余, 删。 */
    @Test
    void exempt_entries_still_needed() {
        for (String name : TXN_EXEMPT) {
            JavaClass clazz = classes.stream().filter(c -> c.getSimpleName().equals(name)).findFirst()
                    .orElseThrow(() -> new AssertionError(name + " 豁免行陈旧: 类已不存在 (红线 19c)"));
            boolean writes = clazz.getMethodCallsFromSelf().stream().anyMatch(TxnBoundaryTest::isMapperWrite);
            assertTrue(writes, name + " 豁免行陈旧: 已无 mapper 写调用 (红线 19c)");
            assertFalse(clazz.isAnnotatedWith(SPRING_TX), name + " 豁免行陈旧: 已挂类级 @Transactional (红线 19c)");
        }
    }
}
