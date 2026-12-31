package com.jc.oa.common.permission;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.permission.PermissionPolicy.ReadRule;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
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

    /** 已实现行谓词的 scope (构造期闸); ADR 0027 退役 mine，仅保留 all/serverFiltered */
    private static final Set<String> IMPLEMENTED_SCOPES =
            Set.of(PermissionPolicy.SCOPE_ALL, PermissionPolicy.SCOPE_SERVER_FILTERED);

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
     * @param visibleProjects 保留参数位兼容调用方 (ADR 0027 后内部行裁由各域按页签权限点完成)
     * @return 窄化后的行值; null = 整键不发 (不可读 / self 白名单外 / 供应商身份链断), role==null 同 null
     */
    public Object narrowOne(String key, Object rows, RoleView role, Set<String> visibleProjects) {
        if (role == null) {
            return null;
        }
        ReadRule rule = policy.readRule(key);
        if (rule == null || !policy.readable(key, role)) {
            return null;
        }
        if (role.supplierSession()) {
            // supplier self 白名单 (SRC Rbac.java:429-443): 行内归属逐键裁, 白名单外整键不发。
            // 角色是供应商但 sid 解析不出 = 身份链断、无本档 → 全键整键不发 (fail-closed)
            return OaTexts.hasText(role.sid()) ? ScopeRules.selfNarrowed(key, rows, role.sid()) : null;
        }
        return rows;
    }

    private static void assertScopesImplementable(PermissionPolicy policy) {
        List<String> gaps = new ArrayList<>();
        policy.readAcl().forEach((key, rule) -> {
            if (!IMPLEMENTED_SCOPES.contains(rule.scope())) {
                gaps.add(PermissionTexts.scopeLine(key, rule.scope()));
            }
        });
        if (!gaps.isEmpty()) {
            throw new IllegalStateException(PermissionTexts.scopePredicateMissing(gaps));
        }
    }
}
