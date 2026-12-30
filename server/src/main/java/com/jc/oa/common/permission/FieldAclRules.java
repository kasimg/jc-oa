package com.jc.oa.common.permission;

import com.jc.oa.common.permission.PermissionPolicy.FieldAcl;
import com.jc.oa.common.permission.annotation.Masked;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 字段 ACL 判定件 (设计稿 field-acl-registry §2.2, FA3 刀 1): 全站唯一解析函数 {@code resolve}
 * 的本体, 判定数据 = policy 装载产物 + 身份旁挂的两层快照 ({@link RoleView#baselineStates} /
 * {@link RoleView#overrideStates}, 请求作用域装配, 本件零装载零查库)。判定三消费点
 * (hiddenColumns 反向枚举 / FieldAclPropertyFilter.hide / MaskingValueSerializer.maskHit)
 * 全部改调 {@code resolve} 同源, 判定式不再三处三写法。
 */
class FieldAclRules {

    private final Map<String, FieldAcl> fieldAcl;
    private final Set<String> moneyExempt;

    FieldAclRules(Map<String, FieldAcl> fieldAcl, Set<String> moneyExempt) {
        this.fieldAcl = fieldAcl;
        this.moneyExempt = moneyExempt;
    }

    /**
     * 全站唯一字段判定 (§2.2): HIDE=整字段不发 / MASK=值降级字段在 / VISIBLE=原值直出。
     * 层序 = 角色覆盖(FA4 起) > 基线默认(FA3 刀 2 起) > 登记默认态; 未登记字段不进判定 = VISIBLE。
     * (money 短路原第 0 层已废——走查反馈翻案 R1: 所有角色所有登记字段都可配, money 档默认可见
     * 由 V47 基线行承接, 判定链不再有不可配置层。)
     */
    Masked.Mode resolve(String readKey, String field, RoleView role) {
        return resolveTraced(readKey, field, role).state();
    }

    /**
     * 判定溯源 (FA4): 生效态 + 来源层标记 (读端点「生效态+来源层」供 FA5 界面直吃)。层序与
     * {@link #resolve} 单源同判。
     */
    PermissionPolicy.Decision resolveTraced(String readKey, String field, RoleView role) {
        Masked.Mode registered = registeredOf(readKey, field);
        // 未登记字段不进层栈 (登记簿之外不可配, §2.1); 豁免键的 HIDE 登记折算后登记默认态=VISIBLE,
        // 但字段仍「已登记」—— 覆盖行可配 (与「未登记」两回事), 故早退闸按登记簿在册判
        if (!isRegistered(readKey, field) || role == null) {
            return new PermissionPolicy.Decision(Masked.Mode.VISIBLE, PermissionConstants.FIELD_SRC_REGISTERED);
        }
        // 角色覆盖层 (FA4, §2.3): 行内显式条目命中即取其态 (行内无条目不继承, 无「部分继承」)
        PermissionPolicy.Decision overridden = tracedOf(role.overrideStates(), readKey, field,
                PermissionConstants.FIELD_SRC_OVERRIDE);
        if (overridden != null) {
            return overridden;
        }
        // 基线默认层 (FA3 刀 2, §2.3): 同「显式条目命中」判
        PermissionPolicy.Decision baselined = tracedOf(role.baselineStates(), readKey, field,
                PermissionConstants.FIELD_SRC_BASELINE);
        if (baselined != null) {
            return baselined;
        }
        return new PermissionPolicy.Decision(registered, PermissionConstants.FIELD_SRC_REGISTERED);
    }

    /** 4.4 整列可见性: 该读键在当前身份下被整列隐藏的字段清单 = resolve()==HIDE 的反向枚举
     * (MASK 是值替换列仍在, 不进本清单; 与 FieldAclPropertyFilter.hide 同源, §2.2)。
     */
    List<String> hiddenColumns(String key, RoleView role) {
        FieldAcl acl = fieldAcl.get(key);
        if (acl == null) {
            return List.of();
        }
        return acl.hide().stream().filter(f -> resolve(key, f, role) == Masked.Mode.HIDE).toList();
    }

    /** 登记默认态 (层 3): hide→HIDE / mask→MASK / 未登记→VISIBLE; 豁免键的 HIDE 登记不生效 (§2.4);
     *  SYSTEM 类登记折算 VISIBLE (§七-5: 主键是渲染骨架, 覆盖/基线层序不受影响) */
    private Masked.Mode registeredOf(String readKey, String field) {
        FieldAcl acl = fieldAcl.get(readKey);
        if (acl == null || !acl.hide().contains(field) && !acl.mask().contains(field)) {
            return Masked.Mode.VISIBLE;
        }
        if (acl.mask().contains(field)) {
            return Masked.Mode.MASK;
        }
        if (FieldAclCategoryConstants.SYSTEM.equals(acl.categories().get(field))) {
            return Masked.Mode.VISIBLE;
        }
        return moneyExempt.contains(readKey) ? Masked.Mode.VISIBLE : Masked.Mode.HIDE;
    }

    /** 登记簿成员判定 (hide/mask/visible 三栏任一在册 = 已登记; 与「登记默认态折算」两回事) */
    private boolean isRegistered(String readKey, String field) {
        FieldAcl acl = fieldAcl.get(readKey);
        return acl != null
                && (acl.hide().contains(field) || acl.mask().contains(field) || acl.visible().contains(field));
    }

    /** 旁挂快照查条目 (键 = {@code <readKey>.<field>}); 命中出 (态, 层标记), 未命中 null */
    private static PermissionPolicy.Decision tracedOf(Map<String, Masked.Mode> states,
            String readKey, String field, String source) {
        Masked.Mode mode = states.get(String.format(PermissionConstants.FIELD_STATE_KEY_TPL, readKey, field));
        return mode == null ? null : new PermissionPolicy.Decision(mode, source);
    }
}
