package com.jc.oa.common.permission;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.BeanProperty;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.ser.ContextualSerializer;
import com.jc.oa.common.permission.annotation.Masked;
import java.io.IOException;
import java.util.Map;

/**
 * 字段级 MASK 值降级 (PR4-4.2, 改进文档⑧-2): 客户名/简称换代号, **字段在值降级**
 * (代号替换语义, 含「别名表查不到原样放行」)。判定不在此: 一律改调
 * {@code PermissionPolicy.resolve} (FA3 刀 1 起 §2.2 全站唯一解析, 判定本体 {@link FieldAclRules}),
 * 本类只负责把 MASK 态落成值降级。
 *
 * <p>实例由 {@link MaskingSerializerModifier} 在属性构造期换上 —— 读键 (类级)、字段名 (属性级)、
 * 依赖那时全部定死, 实例无状态、判定全在 write 回调 (身份/别名回调时现查); serializer 不归
 * Spring 管, 依赖靠构造期传入, 不能字段注入。</p>
 */
public class MaskingValueSerializer extends JsonSerializer<Object> implements ContextualSerializer {

    private final PermissionPolicy policy;
    private final RoleViewSource roles;
    private final CustomerAliases aliases;
    private final String readKey;
    private final String field;

    public MaskingValueSerializer(PermissionPolicy policy, RoleViewSource roles,
            CustomerAliases aliases, String readKey, String field) {
        this.policy = policy;
        this.roles = roles;
        this.aliases = aliases;
        this.readKey = readKey;
        this.field = field;
    }

    @Override
    public void serialize(Object value, JsonGenerator gen, SerializerProvider provider) throws IOException {
        if (value != null && maskHit()) {
            Map<String, String> alias = aliases.current();
            String text = String.valueOf(value);
            gen.writeString(alias.getOrDefault(text, text));
            return;
        }
        provider.defaultSerializeValue(value, gen);
    }

    private boolean maskHit() {
        return policy.resolve(readKey, field, roles.current()) == Masked.Mode.MASK;
    }

    /** 换装在 modifier 的属性构造期一次完成, 不走注解 contextual 通道 */
    @Override
    public JsonSerializer<?> createContextual(SerializerProvider prov, BeanProperty property) {
        return this;
    }
}
