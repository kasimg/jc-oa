package com.jc.oa.arch;

import com.jc.oa.ai.controller.AiController;
import com.jc.oa.ai.controller.AiKeyController;
import com.jc.oa.common.audit.OpLogController;
import com.jc.oa.common.code.NextCodeController;
import com.jc.oa.common.job.controller.JobAdminController;
import com.jc.oa.common.file.FileController;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.common.realtime.controller.EventsController;
import com.jc.oa.common.web.DirectoryController;
import com.jc.oa.common.web.PingController;
import com.jc.oa.fin.controller.AcctReadController;
import com.jc.oa.hros.personnel.controller.PersonnelEntryPortalController;
import com.jc.oa.msg.controller.MsgTemplateController;
import com.jc.oa.msg.controller.PushController;
import com.jc.oa.settle.controller.SettleBillDocController;
import com.jc.oa.settle.controller.SettleMobileReadController;
import com.jc.oa.supplier.controller.SupplierPortalController;
import com.jc.oa.system.auth.controller.AuthController;
import com.jc.oa.system.sysadmin.controller.SysadminController;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaParameterizedType;
import com.tngtech.archunit.core.domain.JavaType;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.GetMapping;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;

/**
 * 读端点双钉 (B1a 立, B9b 收官翻全量): 「读端点必须经 ReadGate」+「读端点响应 DTO 必须挂
 * @PolicyKey」—— 读闸单源的门禁面 (原「narrow 唯一出口」钉随聚合壳退役删除, 本双钉即读链
 * 唯一门禁); 新读端点不在 {@link #READ_ENDPOINT_EXEMPT} 即红, 豁免清单只减不增。
 */
class ReadEndpointArchTest {

    private final JavaClasses classes = ArchFixtures.mainClasses();

    /** 新读端点豁免 (逐条有据, 只减不增): 存量 GET 不经 ReadGate 的在役例外。 */
    private static final Set<String> READ_ENDPOINT_EXEMPT = Set.of(
            DirectoryController.class.getName(), // 全员通讯录同形下发定案: 无行裁无 fieldAcl 登记键 (DirectorySource javadoc)
            PingController.class.getName(),   // 契约探针, 无业务数据
            NextCodeController.class.getName(), // 编号发放单值, 非行集读键
            FileController.class.getName(),   // 附件流下载, 非行集读键
            OpLogController.class.getName(),  // 留痕分页查询 (管理面), 非行集读键
            JobAdminController.class.getName(), // 定时任务管理面 GET (jobs/job-runs), 非行集读键 (定时任务刀 2026-11-14)
            AuthController.class.getName(),   // 会话自省 me, 非行集读键
            SysadminController.class.getName(), // 管理面专用 GET (users/roles/me/entry/role-field-acl), 非行集读键
            MsgTemplateController.class.getName(), // 管理面专用 GET (消息模板列表), 非行集读键; 写端点自带 @RequiresPoint
            AcctReadController.class.getName(), // 真 REST 直读样板 (acct 会计科目只读面, 非行集读键)
            // 门户 (5175) 自助端点, 不吃收窄链; GET /draft (B6b 2026-11-07) 读本档草稿: 会话 sid 定档, 非行集读键
            SupplierPortalController.class.getName(),
            // 门户入职登记表匿名端点: 一次性 token 即凭证, 无会话无角色 (D-sup 同源先例)
            PersonnelEntryPortalController.class.getName(),
            PushController.class.getName(), // 移动端自助自省 (自己的设备绑定), 非行集读键 (app 刀 2026-10-24)
            SettleMobileReadController.class.getName(), // 移动端按人待办聚合 (自有行级过滤, 非行集读键, app 刀 2026-10-24)
            SettleBillDocController.class.getName(), // 结算单 Word 二进制流下载 (非行集读键, 归属闸在 service; 2026-11-25 结算单模板刀)
            EventsController.class.getName(), // 实时事件流 (SSE 长连), 非行集读键, 会话鉴权由 security 链 (实时事件刀 2026-11-15)
            AiController.class.getName(), // AI 链自有 Bearer 鉴权, 信封为 AiResult, 不进读键体系 (AI 接入刀1 2026-12-21)
            AiKeyController.class.getName()); // 会话人自己的行, 非行集读键 (AI 接入刀1 2026-12-21)

    /** 钉 A「新读端点必须经 ReadGate」: @GetMapping 方法 (豁免单外) 的 owner 类必须直调 ReadGate ——
     *  绕开 = readAcl/denyBases/scope 行裁整个跳过。 */
    @Test
    void new_read_endpoints_must_go_through_read_gate() {
        methods().that().areAnnotatedWith(GetMapping.class)
                .should(new ArchCondition<>("be declared in a class calling ReadGate (或 READ_ENDPOINT_EXEMPT 显式豁免)") {
                    @Override
                    public void check(JavaMethod method, ConditionEvents events) {
                        JavaClass owner = method.getOwner();
                        if (READ_ENDPOINT_EXEMPT.contains(owner.getName()) || callsReadGate(owner)) {
                            events.add(SimpleConditionEvent.satisfied(method, owner.getName()));
                        } else {
                            events.add(SimpleConditionEvent.violated(method,
                                    owner.getName() + "#" + method.getName() + " 读端点未经 ReadGate"));
                        }
                    }
                })
                .because("读闸单源: 新读端点必须经 ReadGate 过窄化链 (B1a 定案)")
                .check(classes);
    }

    /** 钉 A 判定: owner 类内是否有直指 ReadGate 的方法调用 (controller 注入 readGate 调 page)。 */
    private static boolean callsReadGate(JavaClass owner) {
        return owner.getMethodCallsFromSelf().stream()
                .anyMatch(c -> c.getTargetOwner().isEquivalentTo(ReadGate.class));
    }

    /** 钉 B「读端点响应 DTO 必须挂 @PolicyKey」: @GetMapping 方法 (豁免单外) 返回类型的泛型实参
     *  (响应壳 DTO, ApiResult&lt;壳&gt; 的壳) 必须挂 @PolicyKey 声明键归属 —— 与 contributor 的
     *  @PolicyKey 同一声明机制。 */
    @Test
    void new_read_endpoints_must_declare_policy_keys() {
        methods().that().areAnnotatedWith(GetMapping.class)
                .should(new ArchCondition<>("return a response DTO annotated with @PolicyKey (或 READ_ENDPOINT_EXEMPT)") {
                    @Override
                    public void check(JavaMethod method, ConditionEvents events) {
                        if (READ_ENDPOINT_EXEMPT.contains(method.getOwner().getName())) {
                            events.add(SimpleConditionEvent.satisfied(method, method.getOwner().getName()));
                            return;
                        }
                        JavaType shellType = lastTypeArgument(method.getReturnType());
                        boolean ok = shellType instanceof JavaClass shell
                                && shell.isAnnotatedWith(PolicyKey.class);
                        if (ok) {
                            events.add(SimpleConditionEvent.satisfied(method, method.getOwner().getName()));
                        } else {
                            events.add(SimpleConditionEvent.violated(method,
                                    method.getFullName() + " 响应壳未挂 @PolicyKey (键归属缺声明)"));
                        }
                    }
                })
                .because("读端点响应 DTO 必须挂 @PolicyKey 声明读键归属 (B1a 定案)")
                .allowEmptyShould(true)
                .check(classes);
    }

    /** 钉 B 判定: 泛型类型的最后一个实参 (ApiResult&lt;壳&gt; → 壳); 非泛型返回 null。 */
    private static JavaType lastTypeArgument(JavaType type) {
        if (!(type instanceof JavaParameterizedType parameterized)
                || parameterized.getActualTypeArguments().isEmpty()) {
            return null;
        }
        return parameterized.getActualTypeArguments()
                .get(parameterized.getActualTypeArguments().size() - 1);
    }
}
