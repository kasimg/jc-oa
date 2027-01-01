package com.jc.oa.arch;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaField;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaParameterizedType;
import com.tngtech.archunit.core.domain.JavaType;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import com.tngtech.archunit.library.Architectures;
import com.tngtech.archunit.library.freeze.FreezingArchRule;
import java.time.format.DateTimeFormatter;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;

import java.util.Map;
import java.util.Set;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.fields;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noFields;

/**
 * ArchUnit 门禁 — 技术栈规范 §2.8-5 六条的落位:
 * ① 分层方向 controller→service→mapper (本类);
 * ② 金额字段禁 double/float → 本类按"全局禁 double/float 字段"从紧执行 (BigDecimal 红线 §2.6-6);
 * ③ entity/DTO 禁 @Data → lombok 注解 SOURCE retention 字节码不可见, 走 .agents/scripts/check-standards.sh 文本拦 (§2.8-5 ⑥ 自身条款);
 * ④ 禁 hutool + 禁 java.util.Date/Calendar (本类 + checkstyle IllegalImport + grep 三重拦 §11.9);
 * ⑥ 文本兜底: .agents/scripts/check-standards.sh (PR2: @Data / XML 禁 SELECT * / append-only 表 *_log 禁 UPDATE·DELETE)。
 * PR1 增 (落地计划 §2): ⑦ controller/service 公开方法禁 Map 返回 (FreezingArchRule 冻结存量, store=archunit-store/);
 * ⑧ 写端点必挂 @RequiresPoint (自助/会话类进显式 ALLOWLIST, 读映射不在此规则 — 红线③)。
 */
class ArchitectureTest {

    private final JavaClasses classes = ArchFixtures.mainClasses();

    /** ① 分层方向: controller→service→mapper, 禁跨层 (controller→mapper) 禁反向。
     *  P0 尚无三类包, 层可选 (withOptionalLayers); P1 起自然收紧。
     *  AB6 起 hook 族 (=业务钩子 bean, 服务侧落账动作) 归 Service 层 ——
     *  与 NamingGateTest 后缀词表登记 Hook 同步 (资产四单钩子 asset/hook/ 访问本域 mapper)。 */
    @Test
    void layering_controller_service_mapper() {
        Architectures.layeredArchitecture()
                .consideringAllDependencies()
                .withOptionalLayers(true)
                .layer("Controller").definedBy("..controller..")
                .layer("Service").definedBy("..service..", "..factory..", "..mapping..", "..util..", "..hook..")
                .layer("Mapper").definedBy("..mapper..")
                .whereLayer("Controller").mayNotBeAccessedByAnyLayer()
                .whereLayer("Service").mayOnlyBeAccessedByLayers("Controller", "Service")
                .whereLayer("Mapper").mayOnlyBeAccessedByLayers("Service")
                .check(classes);
    }

    /** ② 金额字段禁 double/float — 全域从紧 (§2.6-6) */
    @Test
    void no_double_or_float_fields() {
        noFields().should().haveRawType(double.class)
                .orShould().haveRawType(float.class)
                .orShould().haveRawType(Double.class)
                .orShould().haveRawType(Float.class)
                .because("金额一律 BigDecimal, 构造用字符串 (§2.6-6)")
                .check(classes);
    }

    /** ④ 禁 hutool 全家桶 + 禁 java.util.Date/Calendar (§2.7/§11.9) */
    @Test
    void no_hutool_and_legacy_date() {
        noClasses().should().dependOnClassesThat().resideInAPackage("cn.hutool..")
                .orShould().dependOnClassesThat().haveFullyQualifiedName("java.util.Date")
                .orShould().dependOnClassesThat().haveFullyQualifiedName("java.util.Calendar")
                .because("hutool 三重禁; 时间一律 java.time (§2.7)")
                .check(classes);
    }

    // ⑦-1 (contributor 必挂 @PolicyKey) / ⑦-2 (narrow 唯一出口) 随 B9b 聚合退役删除 (宿主已死):
    // 读键声明门禁由 ReadEndpointArchTest 钉 B 承接 (GET 端点响应壳必挂 @PolicyKey), 生成器键
    // 单源 = 全仓 @PolicyKey 注解; 收窄链唯一出口 = narrowOne 单键窄化, 读端点必经 ReadGate
    // (ReadEndpointArchTest 钉 A)

    /** ⑦ 读出参禁 Map (改进文档⑦/红线①前置): controller/service 公开方法返回类型不得为 Map ——
     *  沿泛型实参下钻, R&lt;Map&gt;/Result&lt;List&lt;Map&gt;&gt; 同样抓。存量 33 条 / 10 文件冻进 baseline
     *  (FreezingArchRule → archunit-store/), 只罚新增; 每清一域收缩一次, 单调归零。 */
    @Test
    void controllers_and_services_must_not_return_map() {
        FreezingArchRule.freeze(methods().that().arePublic()
                .and().areDeclaredInClassesThat().resideInAnyPackage("..controller..", "..service..")
                .should(new ArchCondition<>("not have Map in return type (含泛型实参)") {
                    @Override
                    public void check(JavaMethod method, ConditionEvents events) {
                        if (mentionsMap(method.getReturnType())) {
                            events.add(SimpleConditionEvent.violated(method,
                                    method.getFullName() + " 返回类型含 Map: " + method.getReturnType().getName()));
                        }
                    }
                })
                .because("读出参一律具名 record/DTO, Map 出参绕过字段治理与脱敏 (改进文档⑦)"))
                .check(classes);
    }

    /** ⑦ 的判定: 类型自身或任一泛型实参的擦除等价于 Map。 */
    private static boolean mentionsMap(JavaType type) {
        if (type.toErasure().isEquivalentTo(Map.class)) {
            return true;
        }
        if (type instanceof JavaParameterizedType parameterized) {
            for (JavaType argument : parameterized.getActualTypeArguments()) {
                if (mentionsMap(argument)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** ⑪ mapper 查询返回禁 Map (改进文档③/刀⑤ 2026-10-11): @Select 行一律具名 record ——
     *  配合 mybatis arg-name-based-constructor-auto-mapping (application.yml)。存量 0, 全量直接拦。 */
    @Test
    void mappers_must_not_return_map() {
        methods().that().areDeclaredInClassesThat().resideInAPackage("..mapper..")
                .should(new ArchCondition<>("not have Map in return type (含泛型实参)") {
                    @Override
                    public void check(JavaMethod method, ConditionEvents events) {
                        if (mentionsMap(method.getReturnType())) {
                            events.add(SimpleConditionEvent.violated(method,
                                    method.getFullName() + " 返回类型含 Map: " + method.getReturnType().getName()));
                        }
                    }
                })
                .because("查询行一律具名 record, Map 行绕过字段名治理 (改进文档③)")
                .check(classes);
    }

    /** ⑧ 存量豁免 (2026-10-10 全量冻结裁决): 写映射但无 @RequiresPoint 的 10 端点。
     *  Auth/SupplierPortal=会话/门户自助 (长期), Flow×3/Msg×2 待后续裁决;
     *  Sysadmin×9 已于 quick-win 补点 (@RequiresPoint 同名点串) 收缩出表。
     *  KB4 (2026-10-19) 增 KbFileWriteController#delete: 双语义闸 (删自己无需点/删他人要
     *  kbfile.deleteAny) 不能用静态注解 —— WriteGateInterceptor 会把「删自己」先拦死,
     *  判定在方法内 PointGate 动态判 (照 MsgController#read「只动自己的行」先例)。
     *  10 刀 (2026-10-23) 增 PersonnelEntryPortalController#submit: 入职登记表为匿名 token
     *  链接 (候选人无会话), 一次性 token 即凭证; 写闸按角色点判定在匿名口不适用, token 三态
     *  (无效/过期/已提交) 与必填校验全在 PersonnelEntryFormWriteService 内 (PER-1084~1087)。
     *  app 刀 (2026-10-24) 增 PushController#bind: 设备自助绑定 (同 Auth 会话自助,
     *  只写自己的行, 未登录被 security 链拦)。新端点入此表必须带评审注释说明理由。
     *  审批解耦刀 (2026-10-29) 增 ApprovalFormController#* 八端点 + FileController#uploadApproval:
     *  用户拍板「审批流与权限系统解耦, 指派即授权」—— 发起全员 (审批发起单源化刀起, 原
     *  发起范围闸 APR-1094 已退役), 谁能动作由链内节点指派判 (APR-1030 族业务闸是真闸);
     *  老功能点 apply/review 是伪造的
     *  第二道授权模型 (老 FlowController#approve/reject/urge 同哲学先例, 见上)。 */
    private static final Set<String> WRITE_ENDPOINT_ALLOWLIST = Set.of(
            "AuthController#login", "AuthController#logout", "AuthController#changePassword",
            "SupplierPortalController#activate", "SupplierPortalController#login",
            "PersonnelEntryPortalController#submit",
            "FlowController#approve", "FlowController#reject", "FlowController#urge",
            "MsgController#read", "MsgController#readAll",
            "KbFileWriteController#delete", "PushController#bind",
            // 公司资料树 S2 (2026-12-16) 增 KbTreeWriteController#treeFileRemove: 双语义闸
            // (删自己无需点/删他人要 kbfile.deleteAny) 与 KbFileWriteController#delete 同口径,
            // 静态注解会拦死「删自己」, 判定在方法内 PointGate 动态判 (KbTreeValidator 外置)
            "KbTreeWriteController#treeFileRemove",
            // 公司资料树根目录密码 (2026-12-17 追加) 三端点: set/clear 为创建人或 admin 动态判、
            // unlock 登录即可但拒 supplier (KbDirWriteService/KbTreeValidator/KbDirLockService),
            // 非静态功能点 → 照 treeFileRemove 同口径双登记
            "KbTreeWriteController#dirSetPwd", "KbTreeWriteController#dirClearPwd",
            "KbTreeWriteController#dirUnlock",
            // app 刀三 (2026-10-26) 增 PushController#unbind: 登出时解绑自己的 CID (同 bind 自助语义, 只删自己的行)
            "PushController#unbind",
            // 审批解耦刀 (2026-10-29): 流转面八端点指派即授权 (见类注释), 附件审批专用上传口登录即可
            "ApprovalFormController#apply", "ApprovalFormController#approve",
            "ApprovalFormController#reject", "ApprovalFormController#undo",
            "ApprovalFormController#urge", "ApprovalFormController#resubmit",
            "ApprovalFormController#transfer",
            "FileController#uploadApproval",
            // 任务中心 (2026-10-30) 四端点: 用户拍板「发起任务对任何在职账号开放」, 谁能动某条任务
            // 由当事人业务闸判 (initiator_id/assignee_id, admin 不免), 与审批解耦刀「指派即授权」同口径
            "TaskWriteController#dispatch", "TaskWriteController#edit",
            "TaskWriteController#complete", "TaskWriteController#retract",
            // 工作汇报 (V203) 两端点 + 附件专口: 全员填报 (2026-11-03 拍板), 端点只动会话人
            // 自己的行 (submit 永落会话人名下 / receiver-cfg 存自己的配置 / report 附件登录口),
            // 当事人业务闸是真闸, 与任务中心「指派即授权」同口径 (WorkReportWriteService 类注释)
            "WorkReportWriteController#submit", "WorkReportWriteController#saveReceiverCfg",
            "FileController#uploadReport",
            // 基地日报 (V219) 一口: 在册成员自填 + 任务负责人代改 (BaseAccessValidator.
            // requireDailyAuthor + checkDaily 在册/未结月校验是真闸), 与任务中心同口径
            "BaseTaskWriteController#daily",
            // 基地门户批量领取任务 (ADR 0031 / V490): 员工自助领取进行中任务,
            // 服务端经 BaseAccessScopeService.requireBaseAccess + ActorUtils.require() 强制 (zone=2, base_id) 隔离
            "BasePortalTaskController#batchClaim",
            // 客户结算保存 (2026-12-18): NO_GATE_PATHS 登记, 业务闸 requireBizViewer (biz_owners + admin)
            // 在 SettleCustomerWriteService 内判 (供应商会话/非商务 STL-0039), 不新增权限点
            "SettleCustomerController#customerSave",
            // 客户结算周期保存/调整归属月 (ticket 03/07): 同款业务闸 requireBizViewer 在 service, NO_GATE 双登记
            "SettleCustomerController#customerCycleSave", "SettleCustomerController#customerMoveMonth",
            // AI 个人密钥自助 (2026-12-21 AI 接入刀1): 全员自助, 闸在「只动会话人自己的行」
            // (list/create/revoke 一律以会话主体 userId 为界), NO_GATE 双登记
            "AiKeyController#create", "AiKeyController#revoke",
            // AI 基础查询/项目/需求 (2026-12-21 刀2-3 + ticket04): AI Bearer 链鉴权, 业务闸在
            // ReadGate/PointGate 收窄链 (需求预检 + Idempotency-Key 正式提交同 demand.use 点)
            "AiController#customersResolve", "AiController#employeesResolve", "AiController#projectsPreview",
            "AiController#projectsBatchCreate", "AiController#demandsPreview", "AiController#demandsSubmit",
            // AI 经营查询/敏感金额护栏 (operating-accounts t10) + 项目检索/商务退回 (settle-biz-batch-return):
            // 读口复用 OA ReadGate/PointGate 收窄链; 护栏不写库, NO_GATE 双登记
            "AiController#operatingConfirm", "AiController#projectsResolve", "AiController#settleReturnPreview",
            "AiAttendanceScheduleController#preview", "AiAttendanceScheduleController#importSchedule",
            "AiController#settleReturnBatch");
    /** ⑧ 写闸出口 (红线②): @Post/@Put/@Delete/@PatchMapping 必挂 @RequiresPoint, 豁免仅限上表。 */
    @Test
    void write_endpoints_must_carry_requires_point() {
        methods().that().areAnnotatedWith(PostMapping.class)
                .or().areAnnotatedWith(PutMapping.class)
                .or().areAnnotatedWith(DeleteMapping.class)
                .or().areAnnotatedWith(PatchMapping.class)
                .should(new ArchCondition<>("be annotated with @RequiresPoint (或 WRITE_ENDPOINT_ALLOWLIST 显式豁免)") {
                    @Override
                    public void check(JavaMethod method, ConditionEvents events) {
                        String key = method.getOwner().getSimpleName() + "#" + method.getName();
                        if (method.isAnnotatedWith(RequiresPoint.class) || WRITE_ENDPOINT_ALLOWLIST.contains(key)) {
                            events.add(SimpleConditionEvent.satisfied(method, key));
                        } else {
                            events.add(SimpleConditionEvent.violated(method,
                                    key + " 写端点缺 @RequiresPoint 且不在 ALLOWLIST"));
                        }
                    }
                })
                .because("写闸走 @RequiresPoint (WriteGateInterceptor); 新写端点漏点 = 匿名可写")
                .check(classes);
    }

    /** ⑨ 脱敏注解一致性 (PR4-4.2): @Masked 字段所在类必带 @JsonFilter("oaFieldAcl") +
     *  单键 @PolicyKey —— 缺 filter 则 HIDE 静默失效, 缺/多 @PolicyKey 则 filter 无判定规则。
     *  与 MaskingSerializerModifier 运行时 fail-fast、生成器两两互检三重防线。 */
    @Test
    void masked_fields_live_on_filtered_dto_with_single_policy_key() {
        fields().that().areAnnotatedWith(Masked.class)
                .should(new ArchCondition<>("declared on a class with @JsonFilter(oaFieldAcl) and single-key @PolicyKey") {
                    @Override
                    public void check(JavaField field, ConditionEvents events) {
                        JavaClass owner = field.getOwner();
                        PolicyKey key = owner.tryGetAnnotationOfType(PolicyKey.class).orElse(null);
                        boolean ok = owner.isAnnotatedWith(JsonFilter.class)
                                && key != null && key.keys().length == 1;
                        if (ok) {
                            events.add(SimpleConditionEvent.satisfied(field, owner.getName()));
                        } else {
                            events.add(SimpleConditionEvent.violated(field,
                                    owner.getName() + "." + field.getName()
                                            + " 带 @Masked 却缺 @JsonFilter(\"oaFieldAcl\") 或 @PolicyKey 非单键"));
                        }
                    }
                })
                .because("HIDE 靠 @JsonFilter+PropertyFilter 生效, 判定靠 fieldAcl[@PolicyKey] —— 缺一个就是静默失效 (改进文档⑧-2)")
                .allowEmptyShould(true)
                .check(classes);
    }

    /** ⑩ 三件套反向半环 (PR4-4.6): dto 包里带 @PolicyKey 的类必带 @JsonFilter。 */
    @Test
    void policy_keyed_dtos_carry_the_masking_filter() {
        classes().that().areAnnotatedWith(PolicyKey.class)
                .and().resideInAPackage("..dto..")
                .should().beAnnotatedWith(JsonFilter.class)
                .because("@PolicyKey 声明序列化判定读键, 缺 @JsonFilter 则脱敏整链不生效 (静默泄密)")
                .allowEmptyShould(true)
                .check(classes);
    }

    /** ⑪ 时间格式单点 (轮2 刀7): DateTimeFormatter.ofPattern 只许 OaTime 共享常量。 */
    @Test
    void formatter_patterns_only_in_oa_time() {
        // 正条件收集违规 (noClasses + 只写 violated 的自定义条件会被 ArchUnit 反转为恒过)
        classes().that().areNotAssignableTo(OaTime.class)
                .should(new ArchCondition<>("not call DateTimeFormatter.ofPattern directly") {
                    @Override
                    public void check(JavaClass clazz, ConditionEvents events) {
                        clazz.getCodeUnits().stream()
                                .flatMap(unit -> unit.getMethodCallsFromSelf().stream())
                                .filter(c -> c.getTargetOwner().isEquivalentTo(DateTimeFormatter.class))
                                .filter(c -> c.getTarget().getName().equals("ofPattern"))
                                .forEach(c -> events.add(SimpleConditionEvent.violated(clazz,
                                        clazz.getName() + " 散建 ofPattern (" + c.getTarget().getDescription()
                                                + ") —— 格式进 common.base.OaTime 再引用")));
                    }
                })
                .because("时间格式收 common.base.OaTime 单点, formatter 线程安全可共享 (轮2 刀7)")
                .check(classes);
    }
}
