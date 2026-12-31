package com.jc.oa.common.permission;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.permission.PermissionPolicy.ReadRule;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;

/**
 * 读链统一收窄 (设计稿 §4.1) —— 各域 {@code GET /api/<readKey>} 读端点经 {@link ReadGate}
 * 过本链 (原 bootstrap 聚合点的链本体, B9b 聚合壳退役后判定原样在役)。
 *
 * <pre>
 * ① readAcl 键级过滤 —— 未登记进 policy 的键一律不发 (SRC「未知表一律拒绝」的本仓等价物)
 * ② denyBases 整键拦 —— 名单之上再减一层
 * ③ scope all/mine/self —— 行范围谓词
 * ④ projectScopeKeys —— 按可见项目集连带收窄
 * ⑦ serverFiltered —— 该域 contributor 已自行过滤, 跳过 ③④
 * </pre>
 *
 * <p>⑤ (mask=money 递归删键) / ⑥ (mask=customer 代号替换) 两层随 FA2 末刀退役: bootstrap
 * 各域行已全部注解 View 直出, 字段级 hide/mask 由 Jackson 新链承载 ({@link FieldAclPropertyFilter}
 * / {@link MaskingValueSerializer}), Map 行的递归删键轨成死码删除; 旧 mask 词表里的
 * moneyKeys 节随消费点一并退役。moneyExempt 节保留结构层 (§2.4), 消费在
 * {@code PermissionPolicy.resolve} (§2.2 唯一解析, 判定本体 {@link FieldAclRules});
 * moneyKeepByBase/customerVisibleBases 两词表节已随 FA3 刀 2 退役, 语义由基线默认 seed 行
 * (V45, RoleView.baselineStates 旁挂) 吸收 (R7)。</p>
 *
 * <p>③④ 的生效条件 = 键级 scope=mine (policy 结构层声明「此键有行谓词」) 且角色 scope 非 all
 * (实例层): mine 与 self 角色同吃 {@link ScopeRules} 谓词 (self = 无角色会话回落档, 昵称空串恒不命中)。
 * supplier 身份 ({@link RoleView#supplierSession()}: 供应商基线角色或 sid 解析得出) 另走 self 白名单整段
 * (SRC Rbac.java:429-443): 白名单键行内归属裁、messages/DICT/workflows 原样、其余整键不发; sid 解析不出的
 * 供应商角色 (身份链断) 全键整键不发 —— 判据不是键级 scope=self 声明, policy 不出现 scope=self 的键
 * (结构层 self 仍不可声明, 构造期闸照拦)。</p>
 */
@Component
public class BootstrapNarrower {

    /** 未落地行谓词的 scope (构造期闸); mine 随批 4 进 {@link ScopeRules}, self 待裁决 */
    private static final Set<String> IMPLEMENTED_SCOPES =
            Set.of(PermissionPolicy.SCOPE_ALL, PermissionPolicy.SCOPE_MINE,
                    PermissionPolicy.SCOPE_SERVER_FILTERED);

    private final PermissionPolicy policy;

    public BootstrapNarrower(PermissionPolicy policy) {
        assertScopesImplementable(policy);
        this.policy = policy;
    }

    /**
     * 4.4 整列可见性: 当前身份下读键的隐藏列清单 (money 基线/豁免键经 resolve 判 VISIBLE =
     * 空表; 判定与 FieldAclPropertyFilter 删键同源, §2.2)。端点壳 hiddenColumns 单键切片,
     * 前端拿它做列头减法渲染。
     */
    public Map<String, List<String>> hiddenColumns(Set<String> keys, RoleView role) {
        Map<String, List<String>> out = new LinkedHashMap<>();
        for (String key : keys) {
            List<String> hidden = policy.hiddenColumns(key, role);
            if (!hidden.isEmpty()) {
                out.put(key, hidden);
            }
        }
        return out;
    }

    /**
     * 单键窄化 —— 读链唯一出口 ({@link ReadGate} 读端点闸的内核; 原 bootstrap 聚合循环体,
     * B9b 聚合壳退役后本方法即全链入口: 判定语义一字未动, 零漂移由 ReadGateParityTest
     * 对拍 + 金片五档存真兜)。
     *
     * @param visibleProjects ④ 连带判据 (全量 projects 行集 →
     *        {@link ScopeRules#visibleProjectIds}; 端点侧由 ReadGate 恒取全量装载)
     * @return 窄化后的行值; null = 整键不发 (不可读 / DROP 键 / self 白名单外 / 供应商身份链断), role==null 同 null
     */
    public Object narrowOne(String key, Object rows, RoleView role, Set<String> visibleProjects) {
        return narrowOne(key, rows, role, () -> visibleProjects);
    }

    /**
     * 单键窄化懒算重载: 仅在目标读键属于 {@code projectScopeKeys} 且角色需按项目可见集裁行时才调用
     * {@code visibleProjectsSupplier}, 其余路径 (SCOPE_ALL / 无身份 / supplier / 主键 / DROP / all / serverFiltered)
     * 完全短路, 不触发全量项目装载。
     */
    public Object narrowOne(String key, Object rows, RoleView role, Supplier<Set<String>> visibleProjectsSupplier) {
        if (role == null) {
            return null;
        }
        ReadRule rule = policy.readRule(key);
        if (rule == null || !policy.readable(key, role)) {
            return null;
        }
        if (role.supplierSession()) {
            // supplier self 白名单 (SRC Rbac.java:429-443): 行内归属逐键裁, 白名单外整键不发。
            // 供应商会话判据以角色为准 (RoleView.supplierSession 单源, 2026-11-07 从严刀): 供应商基线角色,
            // 或 sid 解析得出 (门户激活会话 NO_ROLE 无角色可判, base 同落 employee, 靠 sid 认)。
            // 角色是供应商但 sid 解析不出 = 身份链断、无本档 → 全键整键不发 (fail-closed); 此前落内部视图,
            // scope=all 键整键原样下发
            return OaTexts.hasText(role.sid()) ? ScopeRules.selfNarrowed(key, rows, role.sid()) : null;
        }
        // serverFiltered 的键在 scopeNarrowed 内自然跳过 ③④ (该域已在自己域内做完)
        return scopeNarrowed(key, rows, rule, role, visibleProjectsSupplier);
    }

    /** ③④: mine 行谓词; 返回 null = 整键不发 (DROP 键)。serverFiltered 与 all 角色在调用侧跳过 */
    private Object scopeNarrowed(String key, Object value, ReadRule rule, RoleView role,
            Supplier<Set<String>> visibleProjectsSupplier) {
        if (!PermissionPolicy.SCOPE_MINE.equals(rule.scope())
                || PermissionPolicy.SCOPE_ALL.equals(role.scope())) {
            return value;
        }
        if (ScopeRules.MINE_DROP_KEYS.contains(key)) {
            return null;
        }
        if (ScopeRules.PROJECTS_KEY.equals(key)) {
            // FA2 面 4 起 projects 行为记录形直出: 四组名双轨取值 (Map 行照旧键查, 记录行走
            // RowProjectView 自报) —— 谓词判法零变化
            return ScopeRules.filterRowsAny(value, row -> ScopeRules.projectMineAny(row, role.nickname(), role.base()));
        }
        if (policy.projectScopeKeys().contains(key)) {
            Set<String> visibleProjects = visibleProjectsSupplier.get();
            // FA2 面 2 起 receivables/invoices 行为记录形直出: proj 双轨取值 (Map 行照旧键查;
            // 无 proj 自报的记录行恒不命中, 与旧 Map 链对无 proj 行同判 —— contracts 即此形)
            return ScopeRules.filterRowsAny(value, row -> ScopeRules.deriveInScopeAny(row, visibleProjects));
        }
        return value;
    }

    private static void assertScopesImplementable(PermissionPolicy policy) {
        List<String> gaps = new ArrayList<>();
        policy.readAcl().forEach((key, rule) -> {
            if (!IMPLEMENTED_SCOPES.contains(rule.scope())) {
                gaps.add(PermissionTexts.scopeLine(key, rule.scope()));
                return;
            }
            // mine 键还必须有落地谓词: 主键行裁 / DROP 名单 / projectScopeKeys 连带之一
            if (PermissionPolicy.SCOPE_MINE.equals(rule.scope())
                    && !ScopeRules.knows(key, policy.projectScopeKeys())) {
                gaps.add(PermissionTexts.scopeMineNoPredicate(key));
            }
        });
        if (!gaps.isEmpty()) {
            throw new IllegalStateException(PermissionTexts.scopePredicateMissing(gaps));
        }
    }
}
