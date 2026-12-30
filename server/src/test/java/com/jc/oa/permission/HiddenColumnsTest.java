package com.jc.oa.permission;

import com.jc.oa.common.permission.BootstrapNarrower;
import com.jc.oa.common.permission.PermissionPolicy;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.annotation.Masked;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** 4.4 整列可见性 hiddenColumns 抽钉 (bootstrap columnAcl 同源判定), 独立类避 BootstrapNarrowerTest 超 300 行 */
class HiddenColumnsTest {

    /** pm 基线默认快照 (V45 seed 同形: keep-ap 走基线层, 词表节已退) */
    private static final Map<String, Masked.Mode> PM_SEED = Map.of("projects.ap", Masked.Mode.VISIBLE);

    /** money 档基线快照 (V47 seed 同形: 金额键录 VISIBLE, R1 翻案后承接原短路层语义) */
    private static final Map<String, Masked.Mode> MONEY_SEED =
            Map.of("projects.ap", Masked.Mode.VISIBLE, "projects.ar", Masked.Mode.VISIBLE);

    @Test
    @DisplayName("hiddenColumns: 无基线出 HIDE 清单; pm 减 keep / money 档减金额键 (基线层); exempt 键/null 角色不出 (判定全走 resolve)")
    void hiddenColumnsPerRole() {
        BootstrapNarrower chain = chainAcl(
                "{\"projects\":" + rule() + ",\"settleBills\":" + rule() + "}",
                "[\"settleBills\"]",
                "{\"projects\":{\"hide\":[\"ap\",\"ar\"],\"mask\":[],\"visible\":[]}}");
        // employee 基线: hide 全列, 未登记 fieldAcl 的键不出现
        Map<String, List<String>> employee = chain.hiddenColumns(Set.of("projects", "settleBills"),
                role("employee", false, Map.of()));
        assertThat(employee).containsOnlyKeys("projects");
        assertThat(employee.get("projects")).containsExactly("ap", "ar");
        // pm 基线: ap 在基线默认行 (V45 seed) 里保留, 只剩 ar
        assertThat(chain.hiddenColumns(Set.of("projects"), role("pm", false, PM_SEED)).get("projects"))
                .containsExactly("ar");
        // money 档基线 (V47): ap/ar 都在基线行里, 清单全空 (短路已废, 可见性由基线承接)
        assertThat(chain.hiddenColumns(Set.of("projects"), role("business", true, MONEY_SEED))).isEmpty();
        // moneyExempt 键跳过 (值原样发, 无隐藏列可言)
        assertThat(chain.hiddenColumns(Set.of("settleBills"), role("employee", false, Map.of()))).isEmpty();
        // null 角色空表 (与 narrow 同款短路)
        assertThat(chain.hiddenColumns(Set.of("projects"), null)).isEmpty();
    }

    private static String rule() {
        return "{\"readRoles\":[\"*\"],\"denyBases\":[],\"scope\":\"all\"}";
    }

    /** 带 fieldAcl 段的 policy (4.4 抽钉专用) */
    private static BootstrapNarrower chainAcl(String readAcl, String exempt, String fieldAcl) {
        return new BootstrapNarrower(new PermissionPolicy("{\"readAcl\":" + readAcl + ",\"writeAcl\":{},"
                + "\"moneyExempt\":" + exempt + ","
                + "\"projectScopeKeys\":[],\"fieldAcl\":" + fieldAcl + "}"));
    }

    private static RoleView role(String base, boolean money, Map<String, Masked.Mode> baselineStates) {
        return new RoleView(base, base, money, "all", List.of(), base + "操作员", null, baselineStates);
    }
}
