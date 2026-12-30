package com.jc.oa.arch;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;
import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.common.base.OaTime;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/**
 * P1 横向跨域门禁 (总纲 4b / 8b / 19b, 2026-10-16): 域边界 = com.jc.oa 下第一段包名
 * (ar/fin/reim/customer/.../common 除外)。三条都用正向自定义条件判定 —— 本仓 no- 形式
 * ArchUnit 有静默失效前科 (noMethods 反转陷阱), 交付前用一次性红绿探针验证过
 * (违规样本进红、干净样本进绿、探针已删)。
 * 2026-11-06 跨域边界规范刀: 19b 域段函数升级 —— hros 按第二段子包细分 (DomainSegments), 子包粒度现形的
 * 存量冻进 CROSS_DOMAIN_DATA_ALLOWLIST; bean 注入面另见 DomainFacadeTest。
 * 同日数据域清欠期②: 点名例外分立 NAMED_DATA_EXEMPTIONS (带理由的永久特批, 不是欠账) + 两表陈旧即红;
 * 本类与 DomainFacadeTest 进 fast (check-java.sh), 提交即拦。
 */
class DomainBoundaryTest {

    private final JavaClasses classes = ArchFixtures.mainClasses();

    /** 19b 射程: Service/Factory/Mapping/Util 层。 */
    private static final DescribedPredicate<JavaClass> DATA_LAYERS =
            JavaClass.Predicates.resideInAnyPackage("..service..", "..factory..", "..mapping..", "..util..");

    /** 总纲 19b 横向跨域红线: Service/Factory/Mapping/Util 层禁碰别域 (非本域、非 common) 的
     *  *Mapper/*Entity —— 跨域只读反查走消费域 *RefMapper。存量冻进 CROSS_DOMAIN_DATA_ALLOWLIST
     *  (只减不增), 点名例外进 NAMED_DATA_EXEMPTIONS (带理由); 两表之外新增一对 = 红。 */
    @Test
    void services_must_not_touch_cross_domain_mappers_or_entities() {
        crossDomainMapperEntityRule().check(classes);
    }

    static ArchRule crossDomainMapperEntityRule() {
        return classes().that(DATA_LAYERS)
                .should(new ArchCondition<>("not touch cross-domain *Mapper/*Entity (存量清单与特批表之外)") {
                    @Override
                    public void check(JavaClass clazz, ConditionEvents events) {
                        crossDomainDataPairs(clazz).stream()
                                .filter(pair -> !CROSS_DOMAIN_DATA_ALLOWLIST.contains(pair) && !NAMED_DATA_EXEMPTIONS.containsKey(pair))
                                .forEach(pair -> events.add(SimpleConditionEvent.violated(clazz, pair
                                        + " —— 跨域数据访问, 只读反查走消费域 *RefMapper (总纲 19b)")));
                    }
                })
                .because("跨域只读反查 = 消费域 *RefMapper 单表投影; 禁注入别域 mapper/entity (总纲 19b)")
                .allowEmptyShould(true);
    }

    /** 清单精确 (2026-11-06 清欠期②, 与 SQL 闸基线精确同口径): 存量清单与特批表的每一对都须仍有对应依赖,
     *  陈旧行 = 红 (依赖已迁/源类已删却留行 = 给回潮留口子, 期①删的 10 对死对即此病); 两表不得重叠。 */
    @Test
    void data_allowlists_must_not_hold_stale_pairs() {
        Set<String> observed = new TreeSet<>();
        for (JavaClass clazz : classes) {
            if (DATA_LAYERS.test(clazz)) {
                observed.addAll(crossDomainDataPairs(clazz));
            }
        }
        Set<String> stale = new TreeSet<>(CROSS_DOMAIN_DATA_ALLOWLIST);
        stale.addAll(NAMED_DATA_EXEMPTIONS.keySet());
        stale.removeAll(observed);
        assertThat(stale).as("清单陈旧行 (依赖已不存在, 同 commit 删行)").isEmpty();
        assertThat(Collections.disjoint(CROSS_DOMAIN_DATA_ALLOWLIST, NAMED_DATA_EXEMPTIONS.keySet()))
                .as("存量清单与特批表重叠").isTrue();
    }

    /** 本类直接依赖的别域 (非本域、非 common) *Mapper/*Entity, 「源短名 -> 目标短名」。
     *  2026-11-07 从严刀补嵌套类型盲区: 目标自身不带 Mapper/Entity 后缀、但外围类 (enclosing) 是
     *  别域 *Mapper/*Entity 时同判 —— 形如别域 RefMapper 的嵌套 row record 经方法签名出包
     *  (EmployeeRow 形态, 期②曾因「局部变量不成字节码依赖」漏记), pair 记「Src -> 外壳.嵌套」保精确。 */
    static Set<String> crossDomainDataPairs(JavaClass clazz) {
        Set<String> pairs = new LinkedHashSet<>();
        String srcDomain = DomainSegments.of(clazz.getPackageName());
        if (srcDomain == null) {
            return pairs;
        }
        for (Dependency dependency : clazz.getDirectDependenciesFromSelf()) {
            JavaClass target = dependency.getTargetClass();
            String name = target.getSimpleName();
            String targetDomain = DomainSegments.of(target.getPackageName());
            if (targetDomain == null || targetDomain.equals(srcDomain) || targetDomain.equals("common")) {
                continue;
            }
            if (name.endsWith("Mapper") || name.endsWith("Entity")) {
                pairs.add(clazz.getSimpleName() + " -> " + name);
                continue;
            }
            JavaClass enclosing = target.getEnclosingClass().orElse(null);
            while (enclosing != null
                    && !(enclosing.getSimpleName().endsWith("Mapper") || enclosing.getSimpleName().endsWith("Entity"))) {
                enclosing = enclosing.getEnclosingClass().orElse(null);
            }
            if (enclosing != null) {
                pairs.add(clazz.getSimpleName() + " -> " + enclosing.getSimpleName() + "." + name);
            }
        }
        return pairs;
    }

    /** 存量豁免 (2026-10-16 全量冻结裁决; 2026-11-06 hros 子包粒度升级追加 20 对, 共 60 对;
     *  同日数据域清欠期①删死对 10 对 —— FlowUrgeService 类已删 6 对 + SupplierChangeNotifier 已迁 Prj 4 对;
     *  期② checkin 转特批表 + 其余 36 对收编清零 (消费域 *RefMapper 投影 / 归属域门面 / exp_node 归位 fin);
     *  期④ 门户账号链 2 对收进 system 域 SysPortalAccountWriteService 窗口一并清零 —— 期④清零, 清单空 = 终态):
     *  「源类短名 -> 目标类短名」(全仓类名零重复, 短名无歧义), 只减不增 ——
     *  某存量类清完跨域依赖就连本行一起删 (陈旧行即红)。 */
    private static final Set<String> CROSS_DOMAIN_DATA_ALLOWLIST = Set.of();

    /** 特批表 (2026-11-06 数据域清欠期②拍板, 总纲 19b 点名例外): 「源 -> 目标」→ 理由。确属该跨的永久例外,
     *  与只减不增的存量清单分立 (存量清零是终态, 特批不是欠账); 依赖消失即陈旧红。checkin 原 10 对
     *  (打卡点/考勤组/班次实体与身份投影, 19e 直调形态特批) 由期2 包A 数据面收口清零 (2026-11-07):
     *  checkin 考勤联动改走窄窗口 AttendanceCheckinQuery 自有 record (FACADE_ALLOWLIST 门面),
     *  本表终态空。 */
    private static final Map<String, String> NAMED_DATA_EXEMPTIONS = Map.of();

    /** 两闸名单按类短名配对, 地基 = 短名不撞车 (2026-11-07 从严刀): 顶层类短名全仓唯一, 成员类不得与顶层类同名;
     *  成员类之间可同名 (各 mapper 的 Row 是本文件私有词, 引用时总带外壳名)。 */
    @Test
    void class_simple_names_must_not_collide() {
        Map<String, Long> topLevel = classes.stream()
                .filter(JavaClass::isTopLevelClass)
                .filter(clazz -> !clazz.getSimpleName().equals("package-info"))
                .collect(Collectors.groupingBy(JavaClass::getSimpleName, Collectors.counting()));
        Set<String> collisions = new TreeSet<>();
        topLevel.forEach((name, count) -> {
            if (count > 1) {
                collisions.add(name);
            }
        });
        classes.stream().filter(JavaClass::isMemberClass)
                .filter(clazz -> topLevel.containsKey(clazz.getSimpleName()))
                .forEach(clazz -> collisions.add(clazz.getFullName()));
        assertThat(collisions).as("类短名撞车").isEmpty();
    }

    /** 特批表目标类短名集 (供 DomainFacadeTest 做两名单互斥校验, 2026-11-07 从严刀)。 */
    static Set<String> namedDataTargets() {
        return NAMED_DATA_EXEMPTIONS.keySet().stream()
                .map(pair -> pair.substring(pair.indexOf(" -> ") + 4))
                .collect(Collectors.toUnmodifiableSet());
    }

    /** 总纲 8b 时间卡点: 禁直调无参 LocalDate/LocalTime/LocalDateTime.now() —— 无参重载跟随
     *  系统时区, 跨零点归属漂移; 唯一出口 common.base.OaTime (Clock 单点, 东八区)。
     *  存量 0 (OaTime 内部走带 ZONE 重载, 不在本条口径), 全量直拦。 */
    @Test
    void no_direct_now_calls_outside_oa_time() {
        noArgNowCallRule().check(classes);
    }

    static ArchRule noArgNowCallRule() {
        return classes().that().areNotAssignableTo(OaTime.class)
                .should(new ArchCondition<>("not call no-arg LocalDate/LocalTime/LocalDateTime.now()") {
                    @Override
                    public void check(JavaClass clazz, ConditionEvents events) {
                        clazz.getCodeUnits().stream()
                                .flatMap(unit -> unit.getMethodCallsFromSelf().stream())
                                .filter(call -> NOW_CLOCK_OWNERS.contains(call.getTargetOwner().getName()))
                                .filter(call -> call.getTarget().getName().equals("now"))
                                .filter(call -> call.getTarget().getRawParameterTypes().isEmpty())
                                .forEach(call -> events.add(SimpleConditionEvent.violated(clazz,
                                        clazz.getSimpleName() + " 直调 " + call.getTarget().getFullName()
                                                + " —— 当前时刻只走 common.base.OaTime (Clock 单点, 东八区)")));
                    }
                })
                .because("无参 now() 跟随系统时区, 跨零点归属漂移; 唯一出口 OaTime.now()/today() (总纲 8b)")
                .allowEmptyShould(true);
    }

    private static final Set<String> NOW_CLOCK_OWNERS = Set.of(
            "java.time.LocalDate", "java.time.LocalTime", "java.time.LocalDateTime");

    /** 总纲 8b 时间卡点续: OaTime.pinForTest 是集成测试拨钟口子 (2026-11-01 排班打卡联动测试刀),
     *  主代码调用 = 业务可改写「现在」, 全量直拦 (存量 0)。 */
    @Test
    void main_code_must_not_pin_clock() {
        pinClockCallRule().check(classes);
    }

    static ArchRule pinClockCallRule() {
        return classes().that().areNotAssignableTo(OaTime.class)
                .should(new ArchCondition<>("not call OaTime.pinForTest") {
                    @Override
                    public void check(JavaClass clazz, ConditionEvents events) {
                        clazz.getCodeUnits().stream()
                                .flatMap(unit -> unit.getMethodCallsFromSelf().stream())
                                .filter(call -> call.getTargetOwner().isEquivalentTo(OaTime.class))
                                .filter(call -> call.getTarget().getName().equals("pinForTest"))
                                .forEach(call -> events.add(SimpleConditionEvent.violated(clazz,
                                        clazz.getSimpleName() + " 调用 OaTime.pinForTest —— 拨钟只许集成测试")));
                    }
                })
                .because("pinForTest 只供集成测试钉住「现在」, 主代码调用即可改写业务时刻 (总纲 8b)")
                .allowEmptyShould(true);
    }

    /** 总纲 19b stats 报表域单向 (2026-11-07 数据域清欠期③, 拍板 Q18): stats 只读消费各业务域, 任何非 stats 类
     *  不得依赖 stats 的任何类 (bean/DTO/常量类/record 全算; 零豁免零基线) —— 业务依赖报表 = 改报表能弄坏业务、
     *  域间绕环; 门面清单登记 stats 类也放不行 (本条独立于 19d 判)。 */
    @Test
    void nothing_outside_stats_depends_on_stats() {
        classes().that().resideOutsideOfPackage("com.jc.oa" + ".stats..")
                .should(new ArchCondition<>("not depend on stats 报表域 classes") {
                    @Override
                    public void check(JavaClass clazz, ConditionEvents events) {
                        clazz.getDirectDependenciesFromSelf().stream()
                                .map(Dependency::getTargetClass)
                                .filter(target -> "stats".equals(DomainSegments.of(target.getPackageName())))
                                .map(JavaClass::getName)
                                .distinct()
                                .forEach(target -> events.add(SimpleConditionEvent.violated(clazz, clazz.getName()
                                        + " 依赖 stats 报表域类 " + target + " —— stats 只读消费业务域, 禁反向依赖 (总纲 19b)")));
                    }
                })
                .because("stats 报表域单向只读消费; 业务依赖报表 = 改报表能弄坏业务 (总纲 19b, 清欠期③拍板)")
                .allowEmptyShould(true)
                .check(classes);
    }

    /** 总纲 4b 域间无环: 域切片 (com.jc.oa 下第一段包名) 间禁循环依赖, 跨域只能单向消费。
     *  首跑 (2026-10-16) 0 环 —— 无存量可冻, 不挂 freeze store (freeze 只为豁免存量,
     *  0 存量挂 store 徒增描述漂移面), 全量直拦。 */
    @Test
    void domains_must_be_free_of_cycles() {
        slices().matching("com.jc.oa.(*)..").should().beFreeOfCycles()
                .because("域间依赖单向无环 (总纲 4b); 出现环 = 消费方向设计破口")
                .check(classes);
    }

    /** 方法词表刀3 (T11/T16, 2026-10-19): OperatorHolder 直取限层 —— ThreadLocal 写侧通道只服务
     *  审计填充/认证接线, 只许 common.base (OaMetaObjectHandler 与本体) 与 common.security
     *  (AuthContextFilter 写侧) 直取; PointGate (infra 计点) 例外豁免。业务域取操作人一律走
     *  common.security.ActorUtils (util-index 公共层词条)。 */
    @Test
    void operator_holder_direct_access_lives_only_in_common() {
        classes().that().resideInAPackage("com.jc.oa..")
                .should(new ArchCondition<>("not call OperatorHolder outside common.base/common.security (PointGate 豁免)") {
                    @Override
                    public void check(JavaClass clazz, ConditionEvents events) {
                        String pkg = clazz.getPackageName();
                        if (pkg.startsWith("com.jc.oa" + ".common.base") || pkg.startsWith("com.jc.oa" + ".common.security")
                                || clazz.getSimpleName().equals("PointGate")) {
                            return;
                        }
                        clazz.getCodeUnits().stream()
                                .flatMap(unit -> unit.getMethodCallsFromSelf().stream())
                                .filter(call -> call.getTargetOwner().getName()
                                        .equals("com.jc.oa" + ".common.base.OperatorHolder"))
                                .forEach(call -> events.add(SimpleConditionEvent.violated(clazz,
                                        clazz.getSimpleName() + " 直取 OperatorHolder —— 业务侧取操作人走 ActorUtils")));
                    }
                })
                .because("ThreadLocal 写侧通道只服务审计填充/认证接线; 业务读操作人单点 ActorUtils (方法词表 T11)")
                .allowEmptyShould(true)
                .check(classes);
    }
}
