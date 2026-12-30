package com.jc.oa.arch;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.fields;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;

import com.jc.oa.common.base.OaTexts;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaConstructorCall;
import com.tngtech.archunit.core.domain.JavaField;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;

/**
 * 纪律红线单测 (B 刀⑥): 零 @Value / 文本兜底单源 / 值域枚举命名 ——
 * 结构类主档挪出后独立成类 (FileLength 纪律自身也守)。
 */
class DisciplineRulesTest {

    private static JavaClasses allClasses() {
        return ArchFixtures.allClasses();
    }

    /** 与 DomainBoundaryTest 同款 DoNotIncludeTests: 方法词表散建禁令只管 src/main,
     *  测试夹具自建 ObjectMapper/BizException 合法 (test 侧规则自然不覆盖)。 */
    private static JavaClasses mainClasses() {
        return ArchFixtures.mainClasses();
    }

    /** 方法词表刀3 (T16, 2026-10-19) ⑯: src/main 禁直接构造 LambdaQueryWrapper —— 全归
     *  lambdaQuery()/Wrappers.lambdaQuery() 链式 (T8 已清零), 零豁免。 */
    @Test
    void no_new_lambdaquerywrapper() {
        classes().that().resideInAPackage("com.jc.oa..")
                .should(new ArchCondition<>("not construct LambdaQueryWrapper") {
                    @Override
                    public void check(JavaClass clazz, ConditionEvents events) {
                        for (JavaConstructorCall call : clazz.getConstructorCallsFromSelf()) {
                            if (call.getTarget().getOwner().getName()
                                    .equals("com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper")) {
                                events.add(SimpleConditionEvent.violated(clazz,
                                        clazz.getSimpleName() + " 散建 LambdaQueryWrapper —— 归 mapper.lambdaQuery()/Wrappers 链式"));
                            }
                        }
                    }
                })
                .because("查询词表唯一: wrapper 链式 (总纲 19), T8 存量已清零")
                .allowEmptyShould(true)
                .check(mainClasses());
    }

    /** 方法词表刀3 (T16, 2026-10-19) ⑰: src/main 禁 new BizException —— 异常唯一出口
     *  ErrorCode.of (varargs, 调用点零拼接); T7 保形 3 面豁免 (见 BIZ_EXCEPTION_FACES)。 */
    @Test
    void no_new_bizexception_outside_errorcode_of() {
        classes().that().resideInAPackage("com.jc.oa..")
                .should(new ArchCondition<>("not construct BizException (豁免面见 BIZ_EXCEPTION_FACES)") {
                    @Override
                    public void check(JavaClass clazz, ConditionEvents events) {
                        if (BIZ_EXCEPTION_FACES.contains(clazz.getSimpleName())) {
                            return;
                        }
                        for (JavaConstructorCall call : clazz.getConstructorCallsFromSelf()) {
                            if (call.getTarget().getOwner().getName()
                                    .equals("com.jc.oa" + ".common.web.BizException")) {
                                events.add(SimpleConditionEvent.violated(clazz,
                                        clazz.getSimpleName() + " new BizException —— 唯一出口 ErrorCode.of(args)"));
                            }
                        }
                    }
                })
                .because("业务异常唯一出口 ErrorCode.of (Q11): 文案与 {} 占位替换单点, 调用点零拼接")
                .allowEmptyShould(true)
                .check(mainClasses());
    }

    /** T7 保形豁免面 (只减不增):
     *  ErrorCode —— of() 出口本体 (default 方法内 new, 词表自身);
     *  DupKeyGuard —— 唯一约束冲突转译器, 码由调用点传入动态选定;
     *  ExpTreeWriteService —— 引用闸 block 码动态变量 throw (先取码后抛的多步形)。 */
    private static final Set<String> BIZ_EXCEPTION_FACES = Set.of(
            "ErrorCode", "DupKeyGuard", "ExpTreeWriteService");

    /** ⑫ 项目零 @Value: 自有配置、框架值、环境密钥一律 OaProps + application.yml 占位绑定。 */
    @Test
    void no_value_injection_anywhere() {
        fields().that().areAnnotatedWith(Value.class)
                .should(new ArchCondition<>("not exist (zero @Value policy)") {
                    @Override
                    public void check(JavaField field, ConditionEvents events) {
                        events.add(SimpleConditionEvent.violated(field,
                                field.getFullName() + " @Value 出现 —— 一律 common.config.OaProps + yml 占位绑定"));
                    }
                })
                .because("配置单点 OaProps + yml 占位, 项目零 @Value")
                .allowEmptyShould(true)
                .check(allClasses());
    }


    /** ⑬ 文本兜底单源: nz/text/trim/blankToNull/nvl/firstNonBlank/hasText/pad 只许定义在
     *  common.base.OaTexts (AssetImportBindUtils 的列装配 text(Consumer,String) 同名不同形, 点名豁免)。 */
    @Test
    void text_helpers_live_only_in_oatexts() {
        methods().that().haveNameMatching("text|trim|nz|nvl|blankToNull|firstNonBlank|hasText|pad")
                .and(new DescribedPredicate<JavaMethod>("带参 (值域枚举的 text() getter 除外)") {
                    @Override
                    public boolean test(JavaMethod m) {
                        return !m.getRawParameterTypes().isEmpty();
                    }
                })
                .should(new ArchCondition<>("be owned by common.base.OaTexts") {
                    @Override
                    public void check(JavaMethod method, ConditionEvents events) {
                        String owner = method.getOwner().getFullName();
                        boolean ok = owner.equals(OaTexts.class.getName())
                                || owner.endsWith(".AssetImportBindUtils");
                        if (ok) {
                            events.add(SimpleConditionEvent.satisfied(method, method.getFullName()));
                        } else {
                            events.add(SimpleConditionEvent.violated(method,
                                    method.getFullName() + " 私设文本方法 —— 用 common.base.OaTexts"));
                        }
                    }
                })
                .because("文本兜底单源 OaTexts, 私设同名小方法一律改道")
                .allowEmptyShould(true)
                .check(allClasses());
    }

    /** ⑭ 值域枚举一律 *Enum 结尾; *ErrorCode/*LogAction (码+文案配对枚举) 与嵌套枚举豁免。 */
    @Test
    void value_enums_end_with_enum() {
        classes().that(new DescribedPredicate<JavaClass>("顶层枚举") {
                    @Override
                    public boolean test(JavaClass c) {
                        return c.isEnum() && c.getEnclosingClass().isEmpty();
                    }
                })
                .should(new ArchCondition<>("end with Enum/ErrorCode/LogAction") {
                    @Override
                    public void check(JavaClass c, ConditionEvents events) {
                        String n = c.getSimpleName();
                        boolean ok = n.endsWith("Enum") || n.endsWith("ErrorCode") || n.endsWith("LogAction");
                        if (ok) {
                            events.add(SimpleConditionEvent.satisfied(c, c.getName()));
                        } else {
                            events.add(SimpleConditionEvent.violated(c,
                                    c.getName() + " 值域枚举应 *Enum 结尾 (码+文案配对走 *ErrorCode/*LogAction)"));
                        }
                    }
                })
                .because("值域枚举 *Enum 后缀, 与码表配对枚举区分 (守可读性)")
                .allowEmptyShould(true)
                .check(allClasses());
    }
}
