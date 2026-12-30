package com.jc.oa.arch;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaAnnotation;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;

/**
 * 轮8 命名门禁 (红线 16b): 全类语义后缀词表 + 族↔目录配对。
 * 词表/豁免登记制 —— 新后缀在此登记才放行, 豁免只减不增。
 */
class NamingGateTest {

    private final JavaClasses classes = ArchFixtures.mainClasses();

    /** 全类语义后缀词表 —— 新后缀须在此登记才放行 (有意识扩词表, 防无后缀类滋长) */
    private static final List<String> NAMING_SUFFIXES = List.of(
            "Controller", "Service", "Mapper", "Factory", "Mapping", "Enum", "LogAction",
            "Constants", "ErrorCode", "Texts", "Keys", "Codes", "Numbers", "Rules", "Aliases",
            "Config", "Props", "Policy", "Filter", "Handler", "Aspect", "Contributor",
            "Interceptor", "Exception", "View", "Request", "Entity", "Utils", "Store", "Holder",
            "Query", "Writer", "Source", "Gate", "Guard", "Notifier", "Assembler", "Support",
            "Session", "Engine", "Steps", "Advancer", "Format", "Catalog", "Principal",
            "Result", "Input", "Masker", "Serializer", "Modifier", "Narrower", "Normalizer", "Runner",
            "Parser", "Validator", "Application", "File", "Sections",
            "Hook", "Invoker", "Jsonb", "Provider", "Registry", "Params");

    /** 具名豁免: 语义已明但后缀不属词表的存量 (只减不增) */
    private static final Set<String> NAMING_EXEMPT = Set.of(
            "AssetExcelRow", "ProjectPersonnel", "SupplierApply", "SupplierField", "OaTime");

    /** 写侧信号冻结清单 (只减不增): 含写侧信号但类名非 *WriteService 的存量 (红线 16b 写侧拆分, 迁移独立刀) */
    private static final Set<String> WRITE_SERVICE_FREEZE = Set.of(
            "ArFlowService", "ArInvoiceService", "ArCustMapService",
            "SettleApplyService", "SettleBillService", "SettleBillGenService",
            "SettlePayService", "SettleUrgeService",
            "SysadminFieldAclService", "SysadminUserService", "SysadminRoleService",
            "FlowTypeService", "AuthService", "ReimPayService",
            "ProjectDailyService", "ProjectPricingService", "ProjectRangeService",
            "SupplierSaveService", "SupplierChangeService", "SupplierPortalService",
            "TagService", "ConfigService", "DictService", "DictTypeService",
            "ChannelService", "PayerService");

    /** 写侧方法名前缀 (红线 16b 写侧判定二值之一) */
    private static final List<String> WRITE_METHOD_PREFIXES = List.of(
            "insert", "update", "delete", "remove", "save");

    private static final String SPRING_TX = "org.springframework.transaction.annotation.Transactional";

    /** 顶层 Request/View record 冻结清单 (只减不增): common 共享层 4 个存量顶层视图 */
    private static final Set<String> TOPLEVEL_DTO_FREEZE = Set.of(
            "OpLogPageView", "NextCodeView", "FileUploadView", "RoleView");

    /** 非 readOnly 的 @Transactional (类级或方法级) = 写事务信号 */
    private static boolean hasWriteTxSignal(JavaClass clazz) {
        if (clazz.isAnnotatedWith(SPRING_TX) && isWriteTx(clazz.getAnnotationOfType(SPRING_TX))) {
            return true;
        }
        return clazz.getMethods().stream()
                .filter(m -> m.isAnnotatedWith(SPRING_TX))
                .anyMatch(m -> isWriteTx(m.getAnnotationOfType(SPRING_TX)));
    }

    /** ArchUnit 1.4: get() 返回 Optional (显式值或默认值合并) */
    private static boolean isWriteTx(JavaAnnotation tx) {
        return !Boolean.TRUE.equals(tx.get("readOnly").orElse(null));
    }

    @Test
    void naming_gate_top_level_suffix_vocabulary() {
        classes().that(new DescribedPredicate<JavaClass>(
                        "src/main 顶层非注解类") {
                    @Override
                    public boolean test(JavaClass c) {
                        return c.isTopLevelClass() && !c.isAnnotation();
                    }
                })
                .should(new ArchCondition<>("以登记后缀结尾") {
                    @Override
                    public void check(JavaClass clazz, ConditionEvents events) {
                        String n = clazz.getSimpleName();
                        if (NAMING_EXEMPT.contains(n)) {
                            return;
                        }
                        if (NAMING_SUFFIXES.stream().anyMatch(n::endsWith)) {
                            return;
                        }
                        events.add(SimpleConditionEvent.violated(clazz,
                                clazz.getName() + " 类名无登记后缀 —— 入词表或改具语义名 (红线 16b)"));
                    }
                })
                .because("所有类必须有明确语义结尾, 词表/豁免登记制 (轮8)")
                .check(classes);
    }

    @Test
    void naming_gate_family_package_pairing() {
        classes().that().haveSimpleNameEndingWith("Factory")
                .and().resideOutsideOfPackage("..common..")
                .should().resideInAPackage("..factory..")
                .because("Factory 族归模块 factory/ (轮8)").check(classes);
        classes().that().haveSimpleNameEndingWith("Mapping")
                .and().resideOutsideOfPackage("..common..")
                .should().resideInAPackage("..mapping..")
                .because("Mapping 族归模块 mapping/ (轮8)").check(classes);
        classes().that().haveSimpleNameEndingWith("Enum")
                .and().resideOutsideOfPackage("..common..")
                .should().resideInAPackage("..enums..")
                .because("值域枚举归模块 enums/ (红线 21d + 轮8)").check(classes);
        classes().that().haveSimpleNameEndingWith("LogAction")
                .and().resideOutsideOfPackage("..common..")
                .should().resideInAPackage("..enums..")
                .because("配对枚举同属 enums/ (红线 21 + 轮8)").check(classes);
        classes().that().haveSimpleNameEndingWith("Utils")
                .and().resideOutsideOfPackage("..common..")
                .should().resideInAPackage("..util..")
                .because("工具类归模块 util/ (轮8)").check(classes);
        classes().that().areAnnotatedWith("com.baomidou.mybatisplus.annotation.TableName")
                .should().resideInAPackage("..entity..")
                .andShould().haveSimpleNameEndingWith("Entity")
                .because("DB 实体一律 *Entity 归 entity/ (轮8)").check(classes);
    }

    /** 21d 豁免形状: *LogAction 限「码+文案」真配对 (code+text 双字段); DB 直存文案的单槽值域枚举不配豁免, 一律 *Enum。 */
    @Test
    void naming_gate_log_action_true_pairing() {
        classes().that().haveSimpleNameEndingWith("LogAction")
                .and().resideOutsideOfPackage("..common..")
                .should(new ArchCondition<>("declare paired code+text fields (真配对形状)") {
                    @Override
                    public void check(JavaClass clazz, ConditionEvents events) {
                        Set<String> fields = clazz.getFields().stream()
                                .map(f -> f.getName())
                                .collect(Collectors.toSet());
                        if (fields.contains("code") && fields.contains("text")) {
                            events.add(SimpleConditionEvent.satisfied(clazz, clazz.getName()));
                        } else {
                            events.add(SimpleConditionEvent.violated(clazz,
                                    clazz.getName() + " *LogAction 豁免限码+文案真配对 (code+text 双字段) —— "
                                            + "单槽文案值域枚举须改名 *Enum (红线 21d)"));
                        }
                    }
                })
                .because("*LogAction 豁免限真配对; 无独立机器码的值域枚举一律 *Enum (红线 21d)").check(classes);
    }

    /** 16b 写侧拆分: 含写侧信号 (写名公开方法 / 非 readOnly @Transactional) 的 service 必 *WriteService, 冻结只罚新增。 */
    @Test
    void naming_gate_write_service_naming() {
        classes().that().haveSimpleNameEndingWith("Service")
                .should(new ArchCondition<>("不含写侧信号, 或类名 *WriteService / 冻结在案") {
                    @Override
                    public void check(JavaClass clazz, ConditionEvents events) {
                        String n = clazz.getSimpleName();
                        if (n.endsWith("WriteService") || WRITE_SERVICE_FREEZE.contains(n)) {
                            return;
                        }
                        boolean writeNamed = clazz.getMethods().stream()
                                .filter(m -> m.getModifiers().contains(JavaModifier.PUBLIC))
                                .anyMatch(m -> WRITE_METHOD_PREFIXES.stream()
                                        .anyMatch(p -> m.getName().startsWith(p)));
                        if (writeNamed || hasWriteTxSignal(clazz)) {
                            events.add(SimpleConditionEvent.violated(clazz,
                                    clazz.getName() + " 含写侧信号 (写名公开方法/非 readOnly @Transactional)"
                                            + " 但类名非 *WriteService —— 拆到 *WriteService 或登记冻结 (红线 16b)"));
                        }
                    }
                })
                .because("写侧 service 必 *WriteService, 判定二值 = 写名公开方法 或 非 readOnly @Transactional (红线 16b)")
                .check(classes);
    }

    /** 16b 扩展: 顶层 *Request/*View record 必住 dto/ 包 (嵌套 record 豁免, 冻结只罚新增)。 */
    @Test
    void naming_gate_toplevel_request_view_in_dto_package() {
        classes().that(new DescribedPredicate<JavaClass>("顶层 *Request/*View record") {
                    @Override
                    public boolean test(JavaClass c) {
                        String n = c.getSimpleName();
                        return c.isTopLevelClass() && c.isRecord()
                                && (n.endsWith("Request") || n.endsWith("View"));
                    }
                })
                .should(new ArchCondition<>("住 dto/ 包") {
                    @Override
                    public void check(JavaClass clazz, ConditionEvents events) {
                        if (TOPLEVEL_DTO_FREEZE.contains(clazz.getSimpleName())) {
                            return;
                        }
                        boolean inDto = List.of(clazz.getPackageName().split("\\.")).contains("dto");
                        if (!inDto) {
                            events.add(SimpleConditionEvent.violated(clazz,
                                    clazz.getName() + " 顶层 Request/View record 不在 dto/ 包"
                                            + " —— 迁入 dto/ 或登记冻结 (红线 16b)"));
                        }
                    }
                })
                .because("对外契约 DTO 归 dto/, 嵌套 record 豁免 (红线 16b)").check(classes);
    }
}
