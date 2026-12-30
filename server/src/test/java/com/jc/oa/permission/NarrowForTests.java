package com.jc.oa.permission;

import com.jc.oa.common.permission.BootstrapNarrower;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.ScopeRules;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 聚合壳退役 (B9b) 后 {@code BootstrapNarrower.narrow} 的测试侧替身: narrowOne 逐键 + 可见项目集
 * 全量算 —— 组合循环与退役前的 narrow 一字不差 (narrow 本体即此循环, 判定内核零变化)。
 * 纯函数级窄化语义测试 (金矩阵/ScopeMatrix/收窄链层语义/self 白名单) 共用, 不在五个测试类各抄一份。
 */
public final class NarrowForTests {

    private NarrowForTests() {
    }

    /** 全量 tables 逐键过闸 (原 narrow 形状): null 角色空表, 整键不发不入 Map */
    public static Map<String, Object> narrow(BootstrapNarrower chain, Map<String, Object> tables, RoleView role) {
        Set<String> visibleProjects = role == null ? Set.of()
                : ScopeRules.visibleProjectIds(projectRows(tables), role.nickname(), role.base());
        Map<String, Object> out = new LinkedHashMap<>();
        tables.forEach((key, rows) -> {
            Object value = chain.narrowOne(key, rows, role, visibleProjects);
            if (value == null) {
                return;
            }
            out.put(key, value);
        });
        return out;
    }

    /** projects 全量行 (组合判据只透传列表, 与 narrow 口径一致) */
    private static List<?> projectRows(Map<String, Object> tables) {
        Object rows = tables.get(ScopeRules.PROJECTS_KEY);
        return rows instanceof List<?> list ? list : List.of();
    }
}
