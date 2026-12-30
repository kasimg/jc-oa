package com.jc.oa.common.permission;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.ser.PropertyWriter;
import com.fasterxml.jackson.databind.ser.impl.SimpleBeanPropertyFilter;
import com.jc.oa.common.permission.PermissionPolicy.ReadRule;
import com.jc.oa.common.permission.annotation.Masked;
import java.util.concurrent.ConcurrentHashMap;
import com.jc.oa.common.permission.annotation.PolicyKey;

/**
 * 字段级 HIDE 过滤器 (PR4-4.2, 改进文档⑧-2): 命中即**整字段不进 JSON**
 * (不写 null —— null 会翻转前端键存在性判断)。判定不在此: 一律改调
 * {@code PermissionPolicy.resolve} (FA3 刀 1 起 §2.2 全站唯一解析, 判定本体
 * {@link FieldAclRules}), 本类只负责把 HIDE 态落成「整字段不进 JSON」。
 *
 * <p>读键 = DTO 类级 {@code @PolicyKey} 反射 (缓存, 无注解 = 普通 DTO 不参与, 零改写);
 * 身份 = {@link RoleViewSource#current}。</p>
 *
 * <p>fail-fast 兜底: 类带 @Masked 字段却没 @PolicyKey/@JsonFilter 会被 ArchUnit 与
 * {@link MaskingSerializerModifier} 拦住 —— 这里对查不出规则的类静默放行, 只是不参与的正常态。</p>
 */
public class FieldAclPropertyFilter extends SimpleBeanPropertyFilter {

    private final PermissionPolicy policy;
    private final RoleViewSource roles;

    /** 类 → 读键 (无 @PolicyKey 缓存空串); 反射不进每字段回调 */
    private final ConcurrentHashMap<Class<?>, String> readKeys = new ConcurrentHashMap<>();

    public FieldAclPropertyFilter(PermissionPolicy policy, RoleViewSource roles) {
        this.policy = policy;
        this.roles = roles;
    }

    @Override
    public void serializeAsField(Object bean, JsonGenerator gen, SerializerProvider provider,
            PropertyWriter writer) throws Exception {
        if (!hide(bean, writer.getName())) {
            super.serializeAsField(bean, gen, provider, writer);
        }
    }

    /** true = 本字段整条不发 (resolve()==HIDE) */
    boolean hide(Object bean, String field) {
        String readKey = readKeyOf(bean.getClass());
        return !readKey.isEmpty()
                && policy.resolve(readKey, field, roles.current()) == Masked.Mode.HIDE;
    }

    private String readKeyOf(Class<?> type) {
        return readKeys.computeIfAbsent(type, t -> {
            PolicyKey key = t.getAnnotation(PolicyKey.class);
            if (key == null) {
                return EMPTY;
            }
            if (key.keys().length != 1) {
                throw new IllegalStateException(PermissionTexts.policyKeyMustBeSingle(t.getName()));
            }
            ReadRule rule = policy.readRule(key.keys()[0]);
            if (rule == null) {
                throw new IllegalStateException(PermissionTexts.readKeyUnregistered(t.getName(), key.keys()[0]));
            }
            return key.keys()[0];
        });
    }
}
