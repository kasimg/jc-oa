package com.jc.oa.common.permission;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.permission.annotation.Masked;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.jc.oa.common.base.OaTexts;

/**
 * 收窄链看到的当前身份视图 (设计稿 §4.2 RoleView)。
 *
 * <p>字段全部来自实例层 (sys_role + 载体过渡键, 见 {@link RoleViewSource}); base/money/scope
 * 三属性不可由功能点配置改变, 与预置基线一致 (§7)。</p>
 *
 * @param roleKey 有效角色 role_key; 账号未挂角色时为空串
 * @param base 数据范围基线 code (business/pm/…/admin; 无角色回落 employee)
 * @param money 能否看金额 (脱敏层消费, 批 2 起生效)
 * @param scope all / mine / self
 * @param points 有效功能点集 (写闸消费, 批 3 起生效)
 * @param nickname 会话显示名 (mine 行谓词判显示名不判账号, 批 4 起生效; 解析失败为空串 = 恒不命中)
 * @param sid 会话账号关联的供应商档案编号 (S-00xx 形; 起 supplier self 白名单的行裁判据;
 * null = 解析不出本档 —— 主站员工无一命中, 门户 s00xx 会话与挂 supplier 角色的
 * 演示账号 (sup_contact.user_id 挂载) 都解析得出; 是不是供应商身份以 {@link #supplierSession()} 为准,
 * 供应商基线角色 sid 为空 = 身份链断, 不等于非供应商)
 * @param baselineStates 基线默认层快照 (FA3 刀 2, 设计稿 field-acl-registry §2.2/§2.3):
 * sys_field_data 基线行 (biz_object=sysadmin.field_acl_base.&lt;base&gt;) 内本基线的显式条目,
 * 键 = {@code <readKey>.<field>}, 值 = 显式三态; 随身份装配旁挂 (无进程级长缓存), 空表 =
 * 该基线无基线行、全部吃登记默认态
 * @param overrideStates 角色覆盖层快照 (FA4, 同 §2.2/§2.3): sys_field_data 覆盖行
 * (biz_object=sysadmin.field_acl_override.&lt;role_key&gt;) 内本角色的显式条目, 形状与基线行同;
 * 请求作用域装配不缓存 (定案「实时合并不缓存」), resolve 层 1 消费, 空表 = 该角色无覆盖行
 * @param reportDeptIds 当前角色有效工作汇报部门范围节点 id (父继承 ∪ 自选; 未持 act:report.dept 为空)
 */
public record RoleView(String roleKey, String base, boolean money, String scope, List<String> points,
        String nickname, String sid, Map<String, Masked.Mode> baselineStates,
        Map<String, Masked.Mode> overrideStates, List<String> reportDeptIds) {

    /** 前的九组件签名: 部门范围恒空 (既有测试构造点零改动) */
    public RoleView(String roleKey, String base, boolean money, String scope, List<String> points,
            String nickname, String sid, Map<String, Masked.Mode> baselineStates,
            Map<String, Masked.Mode> overrideStates) {
        this(roleKey, base, money, scope, points, nickname, sid, baselineStates, overrideStates,
                List.of());
    }

    /** 前的六组件签名: sid 恒 null、两层快照恒空 (既有测试构造点零改动) */
    public RoleView(String roleKey, String base, boolean money, String scope, List<String> points,
            String nickname) {
        this(roleKey, base, money, scope, points, nickname, null);
    }

    /** 前的七组件签名: 两层快照恒空 (FA3 刀 2 前构造点零改动; 空表判定语义 = 吃登记默认态) */
    public RoleView(String roleKey, String base, boolean money, String scope, List<String> points,
            String nickname, String sid) {
        this(roleKey, base, money, scope, points, nickname, sid, Map.of());
    }

    /** 前的八组件签名: 覆盖快照恒空 (FA3 刀 2 构造点零改动) */
    public RoleView(String roleKey, String base, boolean money, String scope, List<String> points,
            String nickname, String sid, Map<String, Masked.Mode> baselineStates) {
        this(roleKey, base, money, scope, points, nickname, sid, baselineStates, Map.of());
    }

    /**
     * 供应商会话判据单源 (2026-11-07 从严刀): 以角色为准 —— 挂供应商基线角色即供应商会话, 不论 sid 能否解析;
     * sid 解析得出的会话 (门户 NO_ROLE 无角色可判 / 联系人挂载账号) 同属供应商会话, 老判据只增不减。
     * 供应商会话的「本档」只认 sid: 角色是供应商但 sid 为空 (非 s00xx 形状且联系人挂载已解除 = 身份链断)
     * 即无本档, 读写闸一律 fail-closed (读整键不发 / 写按越权拒), 不落内部角色通路。
     */
    public boolean supplierSession() {
        return PermissionConstants.BASE_SUPPLIER.equals(base) || OaTexts.hasText(sid);
    }

    /**
     * 基线/覆盖行 data 原文 ({@code {"fields":{"<readKey>.<field>":"HIDE|MASK|VISIBLE"}}}) → 快照。
     * 行缺/空 = 空表; JSON 损坏或态值非法 = ISE 拒绝 (词表非法静默放行 = 全站敞开的软失败,
     * 装载戒律同款, check-standards 豁免登记件)。落位本件: sysadmin 出参禁 Map (ArchUnit ①),
     * 载体解析归判定域。
     */
    public static Map<String, Masked.Mode> fieldStatesOf(String data) {
        if (!OaTexts.hasText(data)) {
            return Map.of();
        }
        JsonNode fields;
        try {
            fields = OaJsonb.mapper().readTree(data).path(PermissionConstants.FIELD_ACL_FIELDS);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(PermissionTexts.fieldAclDataCorrupt(), e);
        }
        Map<String, Masked.Mode> out = new LinkedHashMap<>();
        fields.fields().forEachRemaining(e -> {
            try {
                out.put(e.getKey(), Masked.Mode.valueOf(e.getValue().asText()));
            } catch (IllegalArgumentException e2) {
                throw new IllegalStateException(PermissionTexts.fieldAclModeBad(e.getValue().asText()), e2);
            }
        });
        return Map.copyOf(out);
    }
}
