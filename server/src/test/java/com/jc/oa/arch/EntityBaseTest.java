package com.jc.oa.arch;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jc.oa.common.base.AppendOnlyEntity;
import com.jc.oa.common.base.BaseEntity;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaField;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/**
 * 实体基类收编闸 (红线 18b, 基类实体刀 2026-11-07): @TableName 实体三值 ——
 * 继承 BaseEntity (六列标准) / 继承 AppendOnlyEntity (三列标准) / 欠账登记
 * {@code config/entity-base-baseline.txt} (表列残缺/形状不符, 随表结构迁移刀收敛)。
 * 附带两闸: 继承基类的实体不得自声明基类六字段 (遮蔽 = MP 双字段映射隐患);
 * 全无审计字段的纯关联/配置表不继承合法。欠账行陈旧即红 (类删/已继承/已无审计自持字段 = 删行)。
 */
class EntityBaseTest {

    private final JavaClasses classes = ArchFixtures.mainClasses();

    /** 基类提供的六字段 (继承后自持即遮蔽) */
    private static final Set<String> BASE_FIELDS =
            Set.of("id", "createdBy", "createdAt", "updatedBy", "updatedAt", "deleted");

    /** 审计字段 (id 是主键不算审计信号; 自持任一 = 该表有审计列) */
    private static final Set<String> AUDIT_FIELDS =
            Set.of("createdBy", "createdAt", "updatedBy", "updatedAt", "deleted");

    private static final String BASELINE = "config/entity-base-baseline.txt";

    /** 欠账登记: 类名 → 理由 (config/entity-base-baseline.txt 单源读入; 行为 类名|理由) */
    private static Map<String, String> residualBaseline() {
        Map<String, String> out = new HashMap<>();
        File f = new File(BASELINE);
        assertTrue(f.isFile(), "欠账基线缺失: " + BASELINE);
        try {
            for (String line : Files.readAllLines(f.toPath(), StandardCharsets.UTF_8)) {
                String t = line.trim();
                if (t.isEmpty() || t.startsWith("#")) {
                    continue;
                }
                int bar = t.indexOf('|');
                assertTrue(bar > 0, "基线行缺理由 (格式 类名|理由): " + t);
                out.put(t.substring(0, bar), t.substring(bar + 1));
            }
        } catch (Exception e) {
            throw new AssertionError("基线读入失败: " + e.getMessage(), e);
        }
        return out;
    }

    private static boolean inheritsBase(JavaClass clazz) {
        if (clazz.getSuperclass().isEmpty()) {
            return false;
        }
        String sup = clazz.getSuperclass().get().getName();
        return sup.equals(BaseEntity.class.getName()) || sup.equals(AppendOnlyEntity.class.getName());
    }

    private static Set<String> ownAuditFields(JavaClass clazz) {
        return clazz.getFields().stream().map(JavaField::getName)
                .filter(AUDIT_FIELDS::contains).collect(Collectors.toSet());
    }

    @Test
    void entities_with_audit_fields_inherit_or_register() {
        Map<String, String> residual = residualBaseline();
        classes().that(new DescribedPredicate<JavaClass>("@TableName 实体") {
                    @Override
                    public boolean test(JavaClass c) {
                        return c.isAnnotatedWith("com.baomidou.mybatisplus.annotation.TableName");
                    }
                })
                .should(new ArchCondition<>("继承基类或登记欠账") {
                    @Override
                    public void check(JavaClass clazz, ConditionEvents events) {
                        if (inheritsBase(clazz)) {
                            return;
                        }
                        Set<String> own = ownAuditFields(clazz);
                        if (own.isEmpty()) {
                            return;
                        }
                        if (residual.containsKey(clazz.getSimpleName())) {
                            return;
                        }
                        events.add(SimpleConditionEvent.violated(clazz, clazz.getName()
                                + " 自持审计字段 " + own + " 未继承 BaseEntity/AppendOnlyEntity 也未登记欠账"
                                + " —— 补继承 (六列→BaseEntity / 三列→AppendOnlyEntity) 或登记"
                                + " config/entity-base-baseline.txt 带理由 (红线 18b)"));
                    }
                })
                .because("带审计列实体必继承基类, 残缺形状登记欠账 (红线 18b)")
                .check(classes);
    }

    @Test
    void inheriting_entities_must_not_shadow_base_fields() {
        classes().that(new DescribedPredicate<JavaClass>("@TableName 实体") {
                    @Override
                    public boolean test(JavaClass c) {
                        return c.isAnnotatedWith("com.baomidou.mybatisplus.annotation.TableName");
                    }
                })
                .should(new ArchCondition<>("不自声明基类六字段") {
                    @Override
                    public void check(JavaClass clazz, ConditionEvents events) {
                        if (!inheritsBase(clazz)) {
                            return;
                        }
                        Set<String> shadowed = clazz.getFields().stream().map(JavaField::getName)
                                .filter(BASE_FIELDS::contains).collect(Collectors.toSet());
                        if (!shadowed.isEmpty()) {
                            events.add(SimpleConditionEvent.violated(clazz, clazz.getName()
                                    + " 继承基类却自声明基类字段 " + shadowed
                                    + " —— 遮蔽基类字段 (Lombok getter 双份, MP 映射隐患), 删自持字段 (红线 18b)"));
                        }
                    }
                })
                .because("基类六字段由基类提供, 子类自持 = 遮蔽 (红线 18b)")
                .check(classes);
    }

    /** 欠账陈旧即红: 类删 / 已继承 / 已无审计自持字段 = 该行多余, 删。 */
    @Test
    void residual_baseline_stale_rows_fail() {
        Map<String, String> residual = residualBaseline();
        assertFalse(residual.isEmpty(), "欠账基线为空 — 全部收编完成后删除基线文件");
        Map<String, JavaClass> byName = new HashMap<>();
        classes.forEach(c -> byName.put(c.getSimpleName(), c));
        for (String name : residual.keySet()) {
            JavaClass clazz = byName.get(name);
            assertNotNull(clazz, "欠账行陈旧: 类已不存在 " + name + " (红线 18b)");
            assertFalse(inheritsBase(clazz), "欠账行陈旧: " + name + " 已继承基类, 删基线行 (红线 18b)");
            assertFalse(ownAuditFields(clazz).isEmpty(),
                    "欠账行陈旧: " + name + " 已无审计自持字段, 删基线行 (红线 18b)");
        }
    }
}
