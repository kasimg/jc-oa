package com.jc.oa.arch;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.jc.oa.common.audit.LogAction;
import com.jc.oa.msg.mapper.MsgTemplateMapper;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * 写法统一刀门禁 (2026-11-01, docs/归档/任务计划-server写法统一收敛-1101.md §三): 分页/留痕/
 * 下载/测试夹具四族单源钉 —— 与 DisciplineRulesTest 分档 (该类守 300 行上限)。
 */
class ConvergeRulesTest {

    private static JavaClasses allClasses() {
        return ArchFixtures.allClasses();
    }

    /** 主源口径 (DoNotIncludeTests): 夹具自建在 test 侧合法, 规则只管 src/main。 */
    private static JavaClasses mainClasses() {
        return ArchFixtures.mainClasses();
    }

    /** ③ 留痕配对枚举单源: common 外 *LogAction 枚举必须 implements common.audit.LogAction
     *  (code/text/format 样板收编六域四枚举, 防第七胞胎)。 */
    @Test
    void log_action_enums_implement_common_logaction() {
        classes().that(new DescribedPredicate<JavaClass>("common 外顶层 *LogAction 枚举") {
                    @Override
                    public boolean test(JavaClass c) {
                        return c.isEnum() && c.getEnclosingClass().isEmpty()
                                && c.getSimpleName().endsWith("LogAction")
                                && !c.getPackageName().startsWith("com.jc.oa" + ".common");
                    }
                })
                .should(new ArchCondition<>("implement common.audit.LogAction") {
                    @Override
                    public void check(JavaClass clazz, ConditionEvents events) {
                        if (clazz.isAssignableTo(LogAction.class)) {
                            events.add(SimpleConditionEvent.satisfied(clazz, clazz.getName()));
                        } else {
                            events.add(SimpleConditionEvent.violated(clazz,
                                    clazz.getName() + " 码+文案配对枚举须 implements common.audit.LogAction (format 样板单源)"));
                        }
                    }
                })
                .because("留痕配对枚举的 code/text/format 样板单源 LogAction (写法统一刀)")
                .allowEmptyShould(true)
                .check(mainClasses());
    }

    /** ④ 下载安全单源: ContentDisposition / URLDecoder 只许 common.file 使用
     *  (RelPathGuard 防逃逸三步 + DownloadSupport 响应组装, 收编四胞胎各自复制段)。 */
    @Test
    void download_and_urldecode_live_only_in_common_file() {
        noClasses().that(new DescribedPredicate<JavaClass>("com.jc.oa 主源类 (common.file 外)") {
                    @Override
                    public boolean test(JavaClass c) {
                        return c.getPackageName().startsWith("com.jc.oa")
                                && !c.getPackageName().startsWith("com.jc.oa" + ".common.file");
                    }
                })
                .should().dependOnClassesThat(new DescribedPredicate<JavaClass>(
                        "ContentDisposition 或 URLDecoder") {
                    @Override
                    public boolean test(JavaClass c) {
                        return c.getName().equals("org.springframework.http.ContentDisposition")
                                || c.getName().equals("java.net.URLDecoder");
                    }
                })
                .because("下载响应/URL 解码单源 common.file (RelPathGuard + DownloadSupport, 写法统一刀)")
                .allowEmptyShould(true)
                .check(mainClasses());
    }

    /** ⑤ 测试夹具单源: *TestSupport 禁自声明 post/get/patch/cookieHeader/sessionCookie/code
     *  —— 一律继承 OaIntegrationTest 基类 (T1-T5 收编 17 份 TestSupport, 防再分裂);
     *  显式会话形用 postAs 具名 (基类 post 是默认会话版)。 */
    @Test
    void test_support_http_fixtures_live_in_base() {
        methods().that().haveNameMatching("post|get|patch|cookieHeader|sessionCookie|code")
                .and(new DescribedPredicate<JavaMethod>("声明在 *TestSupport") {
                    @Override
                    public boolean test(JavaMethod m) {
                        return m.getOwner().getSimpleName().endsWith("TestSupport");
                    }
                })
                .should(new ArchCondition<>("not exist (夹具归 OaIntegrationTest 基类)") {
                    @Override
                    public void check(JavaMethod method, ConditionEvents events) {
                        events.add(SimpleConditionEvent.violated(method,
                                method.getFullName() + " *TestSupport 自建 HTTP/会话夹具 —— 继承 OaIntegrationTest 单源"));
                    }
                })
                .because("测试 HTTP/会话夹具单源 OaIntegrationTest, 显式会话形用 postAs (写法统一刀)")
                .allowEmptyShould(true)
                .check(allClasses());
    }

    /** ⑥ 模板读单源: MsgTemplateMapper 依赖白名单三类 (门面 MsgTemplateQuery 的
     *  require 硬断言/find 软查双形态 + 写侧 MsgTemplateWriteService + 校验 runner)
     *  —— msg_type 库层 UK, 取一查询不经门面私搓即拦 (写法统一二刀)。 */
    @Test
    void msg_template_mapper_access_confined() {
        noClasses().that(new DescribedPredicate<JavaClass>("com.jc.oa 主源类 (mapper 白名单外)") {
                    @Override
                    public boolean test(JavaClass c) {
                        return c.getPackageName().startsWith("com.jc.oa")
                                && !Set.of("com.jc.oa" + ".msg.mapper.MsgTemplateMapper",
                                        "com.jc.oa" + ".msg.service.MsgTemplateQuery",
                                        "com.jc.oa" + ".msg.service.MsgTemplateWriteService",
                                        "com.jc.oa" + ".msg.service.NotifyTemplateValidatorRunner")
                                        .contains(c.getName());
                    }
                })
                .should().dependOnClassesThat().areAssignableTo(MsgTemplateMapper.class)
                .because("sys_msg_template 读单源 MsgTemplateQuery 门面 (require/find 双形态), mapper 白名单三类 (写法统一二刀)")
                .allowEmptyShould(true)
                .check(mainClasses());
    }
}
