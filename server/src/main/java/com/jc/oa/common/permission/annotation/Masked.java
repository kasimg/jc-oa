package com.jc.oa.common.permission.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 字段级脱敏标记 (PR4-4.2, 改进文档⑧-2): 具名 DTO 的字段参与脱敏的三态声明 (FA3 刀 1 起)。
 *
 * <p><b>登记单源 = 本注解 (B1b 起, bootstrap退役计划 §七)</b>: 运行时判定只认 permission-policy.json
 * 的 {@code fieldAcl} 节 (policy-as-data 单一咽喉), 而那份 json 由生成器扫「类级 {@code @PolicyKey} +
 * 字段级 {@code @Masked}(含 category)」重生 —— 手写三 Map 退役, 注解即登记簿。
 * ArchUnit 钉「@Masked 字段的类必带 @PolicyKey + @JsonFilter(oaFieldAcl)」——
 * 注解与 policy 漂移即红, 不存在静默失效。</p>
 *
 * <p><b>三态语义</b> (设计稿 field-acl-registry §2.1): {@link Mode#HIDE} = 整字段从 JSON
 * 消失 (不是写 null, null 会翻转前端键存在性判断); {@link Mode#MASK} = 值降级字段在
 * (客户名换代号); {@link Mode#VISIBLE} = **显式登记可见** —— 与「未登记」是两回事:
 * VISIBLE 进登记簿、可被覆盖行改态、FA5 页面可配; 未登记字段不参与判定且不可配。</p>
 *
 * <p>HIDE 的实际排除由类级 {@code @JsonFilter("oaFieldAcl")} + {@link FieldAclPropertyFilter}
 * 完成 (serializer 只能写 null 凑不了 hide); MASK 的值降级由 {@link MaskingValueSerializer}
 * 完成; VISIBLE 不换装不滤键。判定统一走 {@code PermissionPolicy.resolve} (§2.2 唯一解析)。</p>
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.FIELD, ElementType.RECORD_COMPONENT})
public @interface Masked {

    Mode value();

    /**
     * 二级分类 (§七 Q-3, 全局常量单源 {@link com.jc.oa.common.permission.FieldAclCategoryConstants}):
     * 纯归堆/筛选不带权限语义, 入 policy json categories 列喂 FA5 配置面; 空 = 未分类。
     * SYSTEM 类是唯一例外: 登记默认折算 VISIBLE 且写侧锁定 (主键是渲染骨架, §七-5)。
     */
    String category() default "";

    /** HIDE 字段整条不发 (金额类); MASK 字段在但值降级 (客户名换代号); VISIBLE 显式登记可见 */
    enum Mode {
        HIDE, MASK, VISIBLE
    }
}
