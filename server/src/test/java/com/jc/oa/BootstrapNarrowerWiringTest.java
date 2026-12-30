package com.jc.oa;

import com.jc.oa.common.permission.BootstrapNarrower;
import com.jc.oa.permission.NarrowForTests;
import com.jc.oa.common.permission.PermissionPolicy;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.system.auth.service.RoleViewService;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import java.util.LinkedHashMap;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 批 1 的「零行为变化」接线证明 (设计稿 §9 批 1), B9b 聚合退役翻面:
 * 真上下文里链跑通 + 真角色视图过链零漂移。原「contributor 键集 = policy 键集」格随聚合退役
 * 换代: 键集单源翻到 @PolicyKey 注解 (生成器扫注解, ReadEndpointArchTest 钉 B 保证 GET 壳必挂);
 * 聚合出口唯一格 (ArchUnit ⑦-2) 随宿主删除。
 *
 * <ol>
 *   <li>真实角色视图 (admin) 过链后逐键引用相等 —— 链不得改写任何行;</li>
 *   <li>无角色会话 = NO_ROLE 回落 employee 基线: customers/custMap 整键拦除。</li>
 * </ol>
 */
public class BootstrapNarrowerWiringTest extends OaIntegrationTest {

    @Autowired
    BootstrapNarrower narrower;

    @Autowired
    PermissionPolicy policy;

    @Autowired
    RoleViewService roleViews;

    @Test
    void adminViewPassesEveryKeyThroughUnchanged() {
        Map<String, Object> tables = tablesOf(policy);
        Map<String, Object> narrowed = NarrowForTests.narrow(narrower, tables, admin());
        assertThat(narrowed).hasSize(tables.size());
        tables.forEach((key, rows) -> assertThat(narrowed.get(key)).isSameAs(rows));
    }

    @Test
    void anonymousSessionSeesTheEmployeeView() {
        // 未挂角色的账号 (无会话 → OperatorHolder 空) 按 NO_ROLE = employee 基线判 (批 2 起):
        // customers/custMap 整键拦除, 其余键照 admin 发 (employee 无 mask 例外词表)
        RoleView view = roleViews.current();
        assertThat(view.roleKey()).isEmpty();
        assertThat(view.base()).isEqualTo("employee");
        Map<String, Object> tables = tablesOf(policy);
        Map<String, Object> anonymous = NarrowForTests.narrow(narrower, tables, view);
        assertThat(anonymous.keySet())
                .isEqualTo(NarrowForTests.narrow(narrower, tables, employee()).keySet());
        assertThat(anonymous).doesNotContainKeys("customers", "custMap");
    }

    /** 逐键样例行 (原聚合 merged() 的换代: 键集吃 policy.readAcl 单源, 行形状只影响透传断言) */
    private static Map<String, Object> tablesOf(PermissionPolicy policy) {
        Map<String, Object> tables = new LinkedHashMap<>();
        for (String key : policy.readAcl().keySet()) {
            tables.put(key, List.of(Map.of("id", key + "-1")));
        }
        return tables;
    }

    private static RoleView admin() {
        return new RoleView("admin", "admin", true, "all", List.of(), "管理员");
    }

    private static RoleView employee() {
        return new RoleView("employee", "employee", false, "mine", List.of(), "员工小王");
    }
}
