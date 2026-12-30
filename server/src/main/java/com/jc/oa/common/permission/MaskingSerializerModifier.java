package com.jc.oa.common.permission;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.fasterxml.jackson.databind.BeanDescription;
import com.fasterxml.jackson.databind.SerializationConfig;
import com.fasterxml.jackson.databind.ser.BeanPropertyWriter;
import com.fasterxml.jackson.databind.ser.BeanSerializerModifier;
import java.util.List;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.common.permission.annotation.Masked;

/**
 * 把 DTO 字段上的 {@code @Masked(MASK)} 换装 {@link MaskingValueSerializer} (PR4-4.2)。
 *
 * <p>HIDE 态不在这里换装 (排除是 {@link FieldAclPropertyFilter} 的本职, serializer 凑不了
 * hide), VISIBLE 态同样不换装 (显式登记可见, 原值直出); 但在本类做 **fail-fast 校验**:
 * 类带 @Masked 字段却没 @JsonFilter("oaFieldAcl") → HIDE 必然静默失效 (filter 根本不挂),
 * 首次序列化当场爆 —— 与 ArchUnit 规则双保险, 不存在 "忘了标 filter、数据照发" 的静默路径。
 * 读键缺失的校验在 filter 侧 (@PolicyKey)。</p>
 */
public class MaskingSerializerModifier extends BeanSerializerModifier {


    private final PermissionPolicy policy;
    private final RoleViewSource roles;
    private final CustomerAliases aliases;

    public MaskingSerializerModifier(PermissionPolicy policy, RoleViewSource roles,
            CustomerAliases aliases) {
        this.policy = policy;
        this.roles = roles;
        this.aliases = aliases;
    }

    @Override
    public List<BeanPropertyWriter> changeProperties(SerializationConfig config, BeanDescription beanDesc,
            List<BeanPropertyWriter> properties) {
        boolean hasMasked = properties.stream().anyMatch(p -> p.getAnnotation(Masked.class) != null);
        if (!hasMasked) {
            return properties;
        }
        // fail-fast 先于一切放行路径: 带 @Masked 字段却缺 @JsonFilter/@PolicyKey = HIDE 静默失效, 拒绝序列化
        if (beanDesc.getClassInfo().getAnnotation(JsonFilter.class) == null) {
            throw new IllegalStateException(PermissionTexts.filterMissing(beanDesc.getBeanClass().getName()));
        }
        String readKey = readKeyOf(beanDesc);
        for (BeanPropertyWriter property : properties) {
            Masked masked = property.getAnnotation(Masked.class);
            if (masked != null && masked.value() == Masked.Mode.MASK) {
                property.assignSerializer(
                        new MaskingValueSerializer(policy, roles, aliases, readKey, property.getName()));
            }
        }
        return properties;
    }

    /** @PolicyKey 缺失/多键/未登记读键都 fail-fast (走到这里类已带 @Masked, 必须有判定规则) */
    private String readKeyOf(BeanDescription beanDesc) {
        PolicyKey key = beanDesc.getClassInfo().getAnnotation(PolicyKey.class);
        if (key == null) {
            throw new IllegalStateException(PermissionTexts.policyKeyMissing(beanDesc.getBeanClass().getName()));
        }
        if (key.keys().length != 1) {
            throw new IllegalStateException(PermissionTexts.policyKeyMustBeSingle(beanDesc.getBeanClass().getName()));
        }
        String readKey = key.keys()[0];
        if (policy.readRule(readKey) == null) {
            throw new IllegalStateException(PermissionTexts.readKeyUnregistered(beanDesc.getBeanClass().getName(), readKey));
        }
        return readKey;
    }
}
