package com.jc.oa.common.permission;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import org.springframework.stereotype.Component;

/**
 * 读闸单源 (B1a bootstrap 退役基建): 未来各域 {@code GET /api/<readKey>} 独立读端点的统一过闸口
 * —— 聚合窄化链 ({@link BootstrapNarrower}) 的单键门面, 判定本体一字不挪
 * ({@code narrowOne} 即聚合循环体), 零漂移由 ReadGateParityTest 对拍 + 金片五档存真兜。
 *
 * <p>fieldAcl 序列化层 (HIDE/MASK) 不在此: filter 挂全局 Jackson ({@code JacksonConfig}),
 * 端点返回的 View 行带着 @JsonFilter 序列化时自动过闸, 与 bootstrap 无关。</p>
 */
@Component
public class ReadGate {

    /** 新读键 → fieldAcl 键 (数据域页签权限刀: projectTabs 壳的 hiddenColumns 沿用 projects 口径) */
    private static final Map<String, String> FIELD_ACL_KEYS = Map.of(BootstrapKeys.PROJECT_TABS, BootstrapKeys.PROJECTS);

    private final BootstrapNarrower narrower;
    private final ProjectRowsSource projectRows;

    public ReadGate(BootstrapNarrower narrower, ProjectRowsSource projectRows) {
        this.narrower = narrower;
        this.projectRows = projectRows;
    }

    /**
     * 单键过闸出壳: rows 过窄化链 (①readAcl ②denyBases ③④scope 行裁 + supplier self 白名单),
     * shell = 域端点响应壳 record 的构造引用 (B2+ 落法 {@code CustomersOut::new}, 壳 record 必挂
     * @PolicyKey 声明键归属 —— ArchUnit 钉)。hiddenColumns 与聚合 envelope columnAcl 同语义
     * (无隐藏列 = 空 Map, 键缺省)。
     *
     * @param readKey 读键 (= 现 policy 键, 不造新词); 未登记进 policy 的键窄化即整键不发
     * @param rows 本域 contributor 同源的未窄化行集 (B2+ 各域端点自己取)
     * @param role 当前身份; null = 身份解析失败 → rows 出壳恒 null (解析失败不能变成放行)
     * @return 壳 record: {@code shell.apply(rows, hiddenColumns)}; rows==null = 整键不发
     */
    public <T> T page(String readKey, Object rows, RoleView role,
            BiFunction<Object, Map<String, List<String>>, T> shell) {
        // ④ 连带判据与聚合 narrow 口径一致: 恒取全量 projects 行集算可见项目集 (懒判是 B2+ 的优化, 不抢)
        Set<String> visibleProjects = role == null ? Set.of()
                : ScopeRules.visibleProjectIds(projectRows.projectRows(), role.nickname(), role.base());
        Object narrowed = narrower.narrowOne(readKey, rows, role, visibleProjects);
        return shell.apply(narrowed, narrower.hiddenColumns(Set.of(fieldAclKeyOf(readKey)), role));
    }

    /** 当前身份在 readKey 下的整列隐藏字段名集 (与 page 壳 hiddenColumns 同源). */
    public Set<String> hiddenColumnSet(String readKey, RoleView role) {
        if (role == null) {
            return Set.of();
        }
        String aclKey = fieldAclKeyOf(readKey);
        List<String> hidden = narrower.hiddenColumns(Set.of(aclKey), role).get(aclKey);
        return hidden == null || hidden.isEmpty() ? Set.of() : Set.copyOf(hidden);
    }

    /** 壳 hiddenColumns 取 columnAcl 的键: 新读键映射到既有 fieldAcl 键, 其余原样 */
    private static String fieldAclKeyOf(String readKey) {
        return FIELD_ACL_KEYS.getOrDefault(readKey, readKey);
    }
}
